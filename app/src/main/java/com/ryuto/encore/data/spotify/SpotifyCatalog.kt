package com.ryuto.encore.data.spotify

import kotlinx.coroutines.CancellationException

data class CatalogTrack(
    val id: String,
    val uri: String,
    val name: String,
    val artistName: String?,
    val albumName: String?,
    val imageUrl: String?,
    val durationMs: Long,
)

data class CatalogArtist(val id: String, val uri: String, val name: String, val imageUrl: String?)

data class CatalogAlbum(
    val id: String,
    val uri: String,
    val name: String,
    val artistName: String?,
    val imageUrl: String?,
    val releaseDate: String?,
)

enum class CatalogStatus { OK, NOT_CONNECTED, RATE_LIMITED, ERROR }

data class CatalogResults(
    val tracks: List<CatalogTrack> = emptyList(),
    val artists: List<CatalogArtist> = emptyList(),
    val albums: List<CatalogAlbum> = emptyList(),
    val status: CatalogStatus = CatalogStatus.OK,
) {
    val isEmpty: Boolean get() = tracks.isEmpty() && artists.isEmpty() && albums.isEmpty()
}

class SpotifyCatalog(private val api: SpotifyApi, private val store: SpotifyStore) {

    suspend fun ready(): Boolean = store.catalogReady()

    /** limit は種類ごとの件数（API の上限により 1〜10）。 */
    suspend fun searchCatalog(query: String, limit: Int = 10): CatalogResults {
        if (query.isBlank()) return CatalogResults()
        if (!store.catalogReady()) return CatalogResults(status = CatalogStatus.NOT_CONNECTED)
        return try {
            api.search(query.trim(), limit = limit.coerceIn(1, 10)).toResults()
        } catch (e: CancellationException) {
            throw e
        } catch (_: SpotifyNotConnectedException) {
            CatalogResults(status = CatalogStatus.NOT_CONNECTED)
        } catch (_: SpotifyRateLimitException) {
            CatalogResults(status = CatalogStatus.RATE_LIMITED)
        } catch (_: Exception) {
            CatalogResults(status = CatalogStatus.ERROR)
        }
    }

    private fun SearchDto.toResults() = CatalogResults(
        tracks = tracks?.items.orEmpty().filterNotNull().mapNotNull { t ->
            CatalogTrack(
                id = t.id ?: return@mapNotNull null,
                uri = t.uri,
                name = t.name,
                artistName = t.artists.firstOrNull()?.name,
                albumName = t.album?.name,
                imageUrl = t.album?.images?.largestUrl(),
                durationMs = t.durationMs,
            )
        },
        artists = artists?.items.orEmpty().filterNotNull().map { a ->
            CatalogArtist(a.id, a.uri ?: "spotify:artist:${a.id}", a.name, a.images.largestUrl())
        },
        albums = albums?.items.orEmpty().filterNotNull().mapNotNull { a ->
            val id = a.id ?: return@mapNotNull null
            CatalogAlbum(id, a.uri ?: "spotify:album:$id", a.name, a.artists.firstOrNull()?.name, a.images.largestUrl(), a.releaseDate)
        },
    )
}
