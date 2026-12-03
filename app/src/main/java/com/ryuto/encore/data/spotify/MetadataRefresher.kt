package com.ryuto.encore.data.spotify

import com.ryuto.encore.data.db.ArtistMetaEntity
import com.ryuto.encore.i18n.tr
import com.ryuto.encore.data.db.MetaSource
import com.ryuto.encore.data.db.MetaStatus
import com.ryuto.encore.data.db.MetadataDao
import com.ryuto.encore.data.db.TrackMetaEntity
import java.io.IOException

sealed interface RefreshResult {
    data class Updated(val source: String) : RefreshResult
    data class Failed(val message: String) : RefreshResult
}

class MetadataRefresher(
    private val store: SpotifyStore,
    private val api: SpotifyApi,
    private val fallback: FallbackSources,
    private val dao: MetadataDao,
) {
    suspend fun refreshTrack(uri: String): RefreshResult {
        val id = spotifyIdOf(uri, "track") ?: return RefreshResult.Failed(tr("この曲は Spotify の ID が無いため更新できません", "This track can't be updated because it has no Spotify ID"))
        val existing = dao.track(uri)
        if (spotifyAvailable()) {
            try {
                val dto = api.track(id)
                if (dto != null) {
                    val artist = dto.artists.firstOrNull()
                    dao.upsertTrack(
                        TrackMetaEntity(
                            trackUri = uri,
                            name = dto.name,
                            durationMs = dto.durationMs,
                            albumId = dto.album?.id,
                            albumName = dto.album?.name,
                            albumImageUrl = dto.album?.images?.largestUrl() ?: existing?.albumImageUrl,
                            releaseDate = dto.album?.releaseDate,
                            artistId = artist?.id,
                            artistIdsCsv = dto.artists.mapNotNull { it.id }.joinToString(",").ifEmpty { null },
                            artistName = artist?.name,
                            explicit = dto.explicit,
                            popularity = null,
                            fetchedAt = System.currentTimeMillis(),
                            status = MetaStatus.OK,
                            source = MetaSource.SPOTIFY,
                        ),
                    )
                    return RefreshResult.Updated(MetaSource.SPOTIFY)
                }
            } catch (e: SpotifyRateLimitException) {
                markBlocked(e)
            } catch (_: SpotifyNotConnectedException) {
                return RefreshResult.Failed(NOT_CONNECTED_MESSAGE)
            } catch (_: IOException) {
            }
        }
        val info = dao.localTrackInfo(uri)
        val art = tryOrNull { fallback.oembed(id) }
            ?: info.track?.let { track -> info.artist?.let { artist -> tryOrNull { fallback.itunes(track, artist) } } }
            ?: return RefreshResult.Failed(tr("画像が見つかりませんでした", "Couldn't find an image"))
        val now = System.currentTimeMillis()
        dao.upsertTrack(
            (existing ?: TrackMetaEntity(
                trackUri = uri, name = info.track, durationMs = null, albumId = null, albumName = info.album,
                albumImageUrl = null, releaseDate = null, artistId = null, artistIdsCsv = null, artistName = info.artist,
                explicit = null, popularity = null, fetchedAt = now, status = MetaStatus.FALLBACK,
            )).copy(albumImageUrl = art.imageUrl, fetchedAt = now, source = art.source),
        )
        return RefreshResult.Updated(art.source)
    }

    suspend fun refreshArtist(name: String): RefreshResult {
        if (spotifyAvailable()) {
            try {
                if (spotifyArtist(name)) return RefreshResult.Updated(MetaSource.SPOTIFY)
            } catch (e: SpotifyRateLimitException) {
                markBlocked(e)
            } catch (_: SpotifyNotConnectedException) {
                return RefreshResult.Failed(NOT_CONNECTED_MESSAGE)
            } catch (_: IOException) {
            }
        }
        try {
            if (spotifyArtistViaEmbed(name)) return RefreshResult.Updated(MetaSource.SPOTIFY_EMBED)
        } catch (_: FallbackBlockedException) {
        } catch (_: IOException) {
        }
        val found = try {
            fallback.deezerArtist(name)
        } catch (_: FallbackBlockedException) {
            return RefreshResult.Failed(tr("Spotify も Deezer も制限中です。しばらくしてからお試しください", "Both Spotify and Deezer are rate-limited. Please try again later."))
        } catch (_: IOException) {
            null
        } ?: return RefreshResult.Failed(tr("アーティスト写真が見つかりませんでした", "Couldn't find an artist photo"))
        dao.deleteImagelessArtist(name)
        dao.upsertArtist(deezerArtist(name, found))
        return RefreshResult.Updated(MetaSource.DEEZER)
    }

    /**
     * Web API を使わずに Spotify のアーティスト写真を取る（よく聴く曲の埋め込みページ → アーティスト ID → oEmbed）。
     * 取れたら true。ID が読めない・写真が無いときは false。止められたら FallbackBlockedException。
     */
    suspend fun spotifyArtistViaEmbed(name: String): Boolean {
        val trackId = dao.representativeArtistTrack(name)?.let { spotifyIdOf(it, "track") } ?: return false
        val artistId = fallback.spotifyArtistIdFromEmbed(trackId, name) ?: return false
        val found = fallback.spotifyArtistOEmbed(artistId) ?: return false
        saveSpotifyArtist(name, artistId, found.imageUrl, genresCsv = null, source = MetaSource.SPOTIFY_EMBED)
        dao.fillArtistId(name, artistId)
        return true
    }

    /**
     * Spotify のアーティスト写真を取って保存する（ID が分かればそれで、無ければ名前の完全一致で検索）。
     * 写真が取れたら true。見つからなければ「確認済み」の印を残して false。制限中は SpotifyRateLimitException。
     */
    suspend fun spotifyArtist(name: String): Boolean {
        val knownId = dao.spotifyArtistId(name)
        val dto = if (knownId != null) {
            api.artist(knownId)
        } else {
            api.search(name, types = "artist", limit = 10).artists?.items.orEmpty().filterNotNull()
                .firstOrNull { FallbackSources.normalize(it.name) == FallbackSources.normalize(name) }
        }
        val image = dto?.images?.largestUrl()
        if (dto == null || image == null) {
            dao.upsertArtist(notOnSpotify(name))
            return false
        }
        saveSpotifyArtist(name, dto.id, image, dto.genres.takeIf { it.isNotEmpty() }?.joinToString(","), MetaSource.SPOTIFY)
        return true
    }

    /**
     * Spotify のアーティスト写真を、インポートした履歴の名前で保存する。
     * 別名や共演で同じ ID がすでに別の名前に使われていたら、上書きせず「ID|名前」の鍵で保存する
     * （上書きすると相手が未取得に戻り、取り直しを繰り返して制限にかかるため）。
     */
    private suspend fun saveSpotifyArtist(name: String, artistId: String, imageUrl: String?, genresCsv: String?, source: String) {
        val existing = dao.artistById(artistId)
        val key = if (existing == null || existing.name == name) artistId else "$artistId|$name"
        dao.upsertArtist(
            ArtistMetaEntity(
                artistId = key,
                name = name,
                imageUrl = imageUrl,
                genresCsv = genresCsv,
                followers = null,
                popularity = null,
                fetchedAt = System.currentTimeMillis(),
                source = source,
            ),
        )
        dao.deleteNonSpotifyArtists(name)
    }

    suspend fun refreshAlbum(artist: String, album: String): RefreshResult {
        val uri = dao.representativeAlbumTrack(artist, album) ?: return RefreshResult.Failed(tr("このアルバムの曲が見つかりません", "Couldn't find a track for this album"))
        val result = refreshTrack(uri)
        dao.track(uri)?.albumImageUrl?.let { dao.setAlbumImage(artist, album, it) }
        return result
    }

    private suspend fun spotifyAvailable() = System.currentTimeMillis() >= store.apiBlockedUntil()

    private suspend fun markBlocked(e: SpotifyRateLimitException) {
        store.setApiBlockedUntil(System.currentTimeMillis() + e.retryAfterSec.coerceIn(MIN_BLOCK_SEC, MAX_BLOCK_SEC) * 1000)
    }

    private suspend fun <T> tryOrNull(block: suspend () -> T?): T? = try {
        block()
    } catch (_: FallbackBlockedException) {
        null
    } catch (_: IOException) {
        null
    }

    companion object {
        const val NOT_ON_SPOTIFY_PREFIX = "nf:"
        const val MIN_BLOCK_SEC = 60L
        const val MAX_BLOCK_SEC = 24 * 60 * 60L
        private val NOT_CONNECTED_MESSAGE get() = tr("設定で Spotify の Client ID と Client Secret を登録してください", "Add your Spotify Client ID and Client Secret in Settings")

        fun notOnSpotify(name: String) = ArtistMetaEntity(
            artistId = NOT_ON_SPOTIFY_PREFIX + name, name = name, imageUrl = null, genresCsv = null,
            followers = null, popularity = null, fetchedAt = System.currentTimeMillis(), source = MetaSource.NOT_ON_SPOTIFY,
        )

        fun deezerArtist(name: String, found: FallbackArtist?) = ArtistMetaEntity(
            // 表記ゆれで同じ Deezer の ID に当たっても互いに上書きしないよう、名前も鍵に含める
            artistId = found?.let { FallbackSources.DEEZER_ARTIST_PREFIX + it.id + "|" + name } ?: (FallbackSources.NO_IMAGE_ARTIST_PREFIX + name),
            name = name,
            imageUrl = found?.imageUrl,
            genresCsv = null,
            followers = null,
            popularity = null,
            fetchedAt = System.currentTimeMillis(),
            source = if (found != null) MetaSource.DEEZER else MetaSource.NONE,
        )
    }
}
