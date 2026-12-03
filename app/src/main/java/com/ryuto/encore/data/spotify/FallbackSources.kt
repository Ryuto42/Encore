package com.ryuto.encore.data.spotify

import com.ryuto.encore.data.db.MetaSource
import com.ryuto.encore.i18n.tr
import com.ryuto.encore.data.network.httpsUrlOrNull
import com.ryuto.encore.data.network.stringWithLimit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.text.Normalizer

data class FallbackArt(val imageUrl: String, val title: String?, val source: String)

data class FallbackArtist(val id: String, val name: String, val imageUrl: String)

class FallbackBlockedException(val source: String) : Exception(tr("$source の利用上限に達しました", "Rate limit reached for $source"))

/**
 * Spotify Web API が制限中のときに使う代替の取得元。
 * 精度の比較（自分の再生履歴60曲）: oEmbed は曲 ID 指定なので 60/60 で正しいジャケット、
 * iTunes 検索はアルバム一致 48/60、Deezer 検索は 33/60。アーティスト画像は Deezer の名前完全一致で 35/40。
 */
class FallbackSources(private val http: OkHttpClient, private val json: Json) {

    /** Spotify oEmbed。Web API のクォータとは別。サムネイルは 300px なので 640px の版に差し替える。 */
    suspend fun oembed(trackId: String): FallbackArt? {
        if (!isSpotifyId(trackId)) return null
        val url = "https://open.spotify.com/oembed".toHttpUrl().newBuilder()
            .addQueryParameter("url", "https://open.spotify.com/track/$trackId")
            .build()
        val body = fetch(url, "Spotify oEmbed") ?: return null
        val thumb = httpsUrlOrNull(body.string("thumbnail_url")) ?: return null
        return FallbackArt(thumb.replace(SPOTIFY_300, SPOTIFY_640), body.string("title"), MetaSource.OEMBED)
    }

    /** iTunes Search。曲名とアーティスト名が一致した候補だけ採用する（誤ったジャケットを出さないため）。 */
    suspend fun itunes(track: String, artist: String): FallbackArt? {
        val url = "https://itunes.apple.com/search".toHttpUrl().newBuilder()
            .addQueryParameter("term", "$artist $track")
            .addQueryParameter("entity", "song")
            .addQueryParameter("country", "JP")
            .addQueryParameter("limit", "5")
            .build()
        val results = fetch(url, "iTunes")?.get("results") as? JsonArray ?: return null
        val hit = results.mapNotNull { it as? JsonObject }.firstOrNull {
            sameName(it.string("trackName"), track) && sameName(it.string("artistName"), artist)
        } ?: return null
        val art = httpsUrlOrNull(hit.string("artworkUrl100")) ?: return null
        return FallbackArt(art.replace("100x100bb", "600x600bb"), hit.string("trackName"), MetaSource.ITUNES)
    }

    /**
     * Spotify の曲の埋め込みページに書かれているアーティスト ID を読み取る（Web API のクォータとは別）。
     * 公開ページからの読み取りなので、ページの作りが変わると取れなくなることがある。
     */
    suspend fun spotifyArtistIdFromEmbed(trackId: String, artistName: String): String? {
        if (!isSpotifyId(trackId)) return null
        val url = "https://open.spotify.com/embed/track".toHttpUrl().newBuilder().addPathSegment(trackId).build()
        val html = fetchText(url, tr("Spotify 埋め込み", "Spotify embed")) ?: return null
        // 共演曲では複数のアーティストが並ぶので、名前が一致する人を選ぶ（無ければ主アーティスト＝先頭）
        val artists = SPOTIFY_ARTIST_ENTRY.findAll(html).map { it.groupValues[1] to it.groupValues[2] }.distinct().toList()
        return artists.firstOrNull { normalize(it.first) == normalize(artistName) }?.second
            ?: artists.firstOrNull()?.second
            ?: SPOTIFY_ARTIST_URI.find(html)?.groupValues?.get(1)
    }

    /** Spotify oEmbed でアーティスト写真。サムネイルは 320px なので 640px の版に差し替える。 */
    suspend fun spotifyArtistOEmbed(artistId: String): FallbackArtist? {
        if (!isSpotifyId(artistId)) return null
        val url = "https://open.spotify.com/oembed".toHttpUrl().newBuilder()
            .addQueryParameter("url", "https://open.spotify.com/artist/$artistId")
            .build()
        val body = fetch(url, "Spotify oEmbed") ?: return null
        val thumb = httpsUrlOrNull(body.string("thumbnail_url")) ?: return null
        return FallbackArtist(artistId, body.string("title").orEmpty(), thumb.replace(SPOTIFY_ARTIST_320, SPOTIFY_ARTIST_640))
    }

    suspend fun deezerArtist(name: String): FallbackArtist? {
        val url = "https://api.deezer.com/search/artist".toHttpUrl().newBuilder()
            .addQueryParameter("q", name)
            .addQueryParameter("limit", "5")
            .build()
        val body = fetch(url, "Deezer") ?: return null
        (body["error"] as? JsonObject)?.let { error ->
            if ((error["code"] as? JsonPrimitive)?.intOrNull == DEEZER_QUOTA) throw FallbackBlockedException("Deezer")
            return null
        }
        val best = (body["data"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
            .filter { normalize(it.string("name")) == normalize(name) }
            .maxByOrNull { (it["nb_fan"] as? JsonPrimitive)?.intOrNull ?: 0 } ?: return null
        val picture = httpsUrlOrNull(best.string("picture_xl"))?.takeUnless { it.contains("/artist//") } ?: return null
        val id = best.string("id")?.takeIf { it.length <= 32 && it.all(Char::isLetterOrDigit) } ?: return null
        return FallbackArtist(id, name, picture)
    }

    private suspend fun fetchText(url: HttpUrl, source: String): String? = withContext(Dispatchers.IO) {
        val request = Request.Builder().url(url).header("User-Agent", BROWSER_USER_AGENT).build()
        http.newCall(request).execute().use { response ->
            when {
                response.isSuccessful -> response.body.stringWithLimit()
                response.code == 429 || response.code == 403 -> throw FallbackBlockedException(source)
                else -> null
            }
        }
    }

    private suspend fun fetch(url: HttpUrl, source: String): JsonObject? = withContext(Dispatchers.IO) {
        val request = Request.Builder().url(url).header("User-Agent", USER_AGENT).build()
        http.newCall(request).execute().use { response ->
            when {
                response.isSuccessful -> try {
                    json.parseToJsonElement(response.body.stringWithLimit()) as? JsonObject
                } catch (_: SerializationException) {
                    null
                }
                response.code == 429 || response.code == 403 -> throw FallbackBlockedException(source)
                else -> null
            }
        }
    }

    private fun JsonObject.string(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull

    private fun JsonArray?.orEmpty(): List<JsonElement> = this ?: emptyList()

    companion object {
        const val DEEZER_ARTIST_PREFIX = "deezer:"
        const val NO_IMAGE_ARTIST_PREFIX = "none:"

        private val SPOTIFY_ARTIST_URI = Regex("""spotify:artist:([A-Za-z0-9]{22})""")
        private val SPOTIFY_ARTIST_ENTRY = Regex("""\{"name":"((?:[^"\\]|\\.)*)","uri":"spotify:artist:([A-Za-z0-9]{22})"\}""")
        private const val SPOTIFY_ARTIST_320 = "ab67616100005174"
        private const val SPOTIFY_ARTIST_640 = "ab6761610000e5eb"
        private const val BROWSER_USER_AGENT = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/128.0 Mobile Safari/537.36"
        private const val SPOTIFY_300 = "ab67616d00001e02"
        private const val SPOTIFY_640 = "ab67616d0000b273"
        private const val DEEZER_QUOTA = 4
        private const val USER_AGENT = "Encore/0.1 (Android)"

        fun normalize(value: String?): String {
            val s = Normalizer.normalize(value.orEmpty(), Normalizer.Form.NFKC).lowercase()
                .replace(Regex("""[(\[（【].*?[)\]）】]"""), "")
                .replace(Regex("""\s[-–—]\s.*$"""), "")
                .replace(Regex("""(feat\.|ft\.).*$"""), "")
            return s.replace(Regex("""[\s\p{P}\p{S}_]+"""), "")
        }

        fun sameName(a: String?, b: String?): Boolean {
            val x = normalize(a)
            val y = normalize(b)
            return x.isNotEmpty() && y.isNotEmpty() && (x == y || x.contains(y) || y.contains(x))
        }
    }
}
