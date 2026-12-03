package com.ryuto.encore.data.spotify

import com.ryuto.encore.data.network.stringWithLimit
import com.ryuto.encore.i18n.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException

class SpotifyNotConnectedException : IOException(tr("Spotify の Client ID と Client Secret が設定されていません", "Spotify Client ID and Client Secret are not set"))

/** 429。quotaExceeded は Development Mode のアカウント単位クォータ超過（長く待つ必要がある）。 */
class SpotifyRateLimitException(val retryAfterSec: Long, val quotaExceeded: Boolean) :
    IOException(tr("Spotify API の利用上限に達しました（${retryAfterSec}秒後に再試行）", "Spotify API rate limit reached (retry in ${retryAfterSec}s)"))

class SpotifyHttpException(val code: Int, message: String?) : IOException(tr("Spotify API エラー ($code): ${message ?: ""}", "Spotify API error ($code): ${message ?: ""}"))

private val SPOTIFY_ID = Regex("""[A-Za-z0-9]{22}""")

/** Spotify の ID（base62・22 文字）として正しいか。インポートした履歴の値をそのまま URL に入れないために使う。 */
fun isSpotifyId(id: String): Boolean = SPOTIFY_ID.matches(id)

fun spotifyIdOf(uri: String, type: String): String? =
    uri.removePrefix("spotify:$type:").takeIf { uri.startsWith("spotify:$type:") && isSpotifyId(it) }

/**
 * Development Mode（2026年2月以降）で使えるエンドポイントだけを使う。
 * 複数 ID の一括取得（GET /tracks?ids= 等）は廃止済みなので 1 件ずつ取得する。
 */
class SpotifyApi(
    private val auth: SpotifyAuth,
    private val http: OkHttpClient,
    private val json: Json,
) {
    suspend fun track(id: String): TrackDto? =
        if (!isSpotifyId(id)) null else get(url("tracks", id), TrackDto.serializer(), notFound = setOf(400, 404))

    suspend fun artist(id: String): ArtistDto? =
        if (!isSpotifyId(id)) null else get(url("artists", id), ArtistDto.serializer(), notFound = setOf(400, 404))

    /** limit の上限は 10（2026年2月の変更）。 */
    suspend fun search(query: String, types: String = "track,artist,album", limit: Int = 10, offset: Int = 0): SearchDto {
        val url = url("search").newBuilder()
            .addQueryParameter("q", query.take(MAX_QUERY_LENGTH))
            .addQueryParameter("type", types)
            .addQueryParameter("limit", limit.coerceIn(1, 10).toString())
            .addQueryParameter("offset", offset.coerceIn(0, 1000).toString())
            .build()
        return get(url, SearchDto.serializer()) ?: SearchDto()
    }

    private suspend fun <T> get(url: HttpUrl, serializer: KSerializer<T>, notFound: Set<Int> = setOf(404)): T? {
        val body = call(url, notFound) ?: return null
        return try {
            json.decodeFromString(serializer, body)
        } catch (_: SerializationException) {
            throw IOException(tr("Spotify の応答を読み取れませんでした", "Couldn't read Spotify's response"))
        } catch (_: IllegalArgumentException) {
            throw IOException(tr("Spotify の応答を読み取れませんでした", "Couldn't read Spotify's response"))
        }
    }

    private suspend fun call(url: HttpUrl, notFound: Set<Int>): String? = withContext(Dispatchers.IO) {
        var token = auth.accessToken() ?: throw SpotifyNotConnectedException()
        var refreshed = false
        var shortWaits = 0
        while (true) {
            val request = Request.Builder().url(url).header("Authorization", "Bearer $token").get().build()
            var waitSec = 0L
            http.newCall(request).execute().use { response ->
                when {
                    response.isSuccessful -> return@withContext response.body.stringWithLimit()
                    response.code in notFound -> return@withContext null
                    response.code == 401 && !refreshed -> {
                        refreshed = true
                        token = auth.refreshNow() ?: throw SpotifyNotConnectedException()
                    }
                    response.code == 429 -> {
                        val retryAfter = (response.header("Retry-After")?.toLongOrNull() ?: DEFAULT_RETRY_SEC).coerceAtLeast(1)
                        val quota = errorOf(response)?.reason == "QUOTA_EXCEEDED"
                        if (quota || retryAfter > MAX_INLINE_WAIT_SEC || shortWaits >= 3) {
                            throw SpotifyRateLimitException(retryAfter, quota)
                        }
                        shortWaits++
                        waitSec = retryAfter
                    }
                    else -> throw SpotifyHttpException(response.code, errorOf(response)?.message?.take(200))
                }
            }
            if (waitSec > 0) delay(waitSec * 1000 + 250)
        }
        @Suppress("UNREACHABLE_CODE")
        null
    }

    private fun errorOf(response: okhttp3.Response): ErrorDto? = runCatching {
        json.decodeFromString(ErrorBodyDto.serializer(), response.body.stringWithLimit(MAX_ERROR_BYTES)).error
    }.getOrNull()

    private fun url(vararg segments: String): HttpUrl =
        SpotifyConfig.API_BASE.toHttpUrl().newBuilder().apply { segments.forEach(::addPathSegment) }.build()

    private companion object {
        const val DEFAULT_RETRY_SEC = 5L
        const val MAX_INLINE_WAIT_SEC = 60L
        const val MAX_QUERY_LENGTH = 200
        const val MAX_ERROR_BYTES = 64L * 1024
    }
}
