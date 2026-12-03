package com.ryuto.encore.domain.search

import android.content.Context
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.ryuto.encore.data.db.RankRow
import com.ryuto.encore.data.db.SearchDao
import com.ryuto.encore.data.spotify.CatalogResults
import com.ryuto.encore.domain.StatsRepository.Companion.MIN_PLAY_MS
import com.ryuto.encore.domain.detail.DetailTarget
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

data class SearchResults(
    val query: String,
    val tracks: List<RankRow>,
    val artists: List<RankRow>,
    val albums: List<RankRow>,
    val shows: List<RankRow>,
) {
    val isEmpty: Boolean get() = tracks.isEmpty() && artists.isEmpty() && albums.isEmpty() && shows.isEmpty()
}

@Serializable
data class RecentSearch(
    val kind: String,
    val key: String,
    val title: String,
    val subtitle: String? = null,
    val imageUrl: String? = null,
    val extra: String? = null,
) {
    val target: DetailTarget?
        get() = when (kind) {
            KIND_TRACK -> DetailTarget.Track(key)
            KIND_ARTIST -> DetailTarget.Artist(key)
            KIND_ALBUM -> DetailTarget.Album(extra ?: "", key)
            KIND_SHOW -> DetailTarget.Show(key)
            else -> null
        }

    companion object {
        const val KIND_QUERY = "query"
        const val KIND_TRACK = "track"
        const val KIND_ARTIST = "artist"
        const val KIND_ALBUM = "album"
        const val KIND_SHOW = "show"

        fun query(text: String) = RecentSearch(KIND_QUERY, text, text)

        fun of(target: DetailTarget, title: String, subtitle: String?, imageUrl: String?) = when (target) {
            is DetailTarget.Track -> RecentSearch(KIND_TRACK, target.uri, title, subtitle, imageUrl)
            is DetailTarget.Artist -> RecentSearch(KIND_ARTIST, target.name, title, subtitle, imageUrl)
            is DetailTarget.Album -> RecentSearch(KIND_ALBUM, target.album, title, subtitle, imageUrl, extra = target.artist)
            is DetailTarget.Show -> RecentSearch(KIND_SHOW, target.name, title, subtitle, imageUrl)
        }
    }
}

private val Context.recentSearchStore by preferencesDataStore(
    name = "recent_searches",
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
)

class SearchRepository(context: Context, private val dao: SearchDao) {

    private val store = context.applicationContext.recentSearchStore
    private val recentKey = stringPreferencesKey("items")
    private val json = Json { ignoreUnknownKeys = true }

    val recent: Flow<List<RecentSearch>> = store.data.map { prefs -> decode(prefs[recentKey]) }

    suspend fun search(text: String, limit: Int = 100): SearchResults = coroutineScope {
        val exact = text.trim()
        val pattern = "%" + exact.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%"
        val tracks = async { dao.searchTracks(pattern, exact, limit, MIN_PLAY_MS) }
        val artists = async { dao.searchArtists(pattern, exact, limit, MIN_PLAY_MS) }
        val albums = async { dao.searchAlbums(pattern, exact, limit, MIN_PLAY_MS) }
        val shows = async { dao.searchShows(pattern, exact, limit, MIN_PLAY_MS) }
        SearchResults(exact, tracks.await(), artists.await(), albums.await(), shows.await())
    }

    suspend fun topArtists(limit: Int = 12): List<RankRow> = dao.topArtists(limit, MIN_PLAY_MS)

    suspend fun unheard(results: CatalogResults): CatalogResults = coroutineScope {
        if (results.isEmpty) return@coroutineScope results
        val trackUris = async { dao.knownTrackUris(results.tracks.map { it.uri }).toSet() }
        val artistNames = async { dao.knownArtistNames(results.artists.map { it.name }).toSet() }
        val artistIds = async { dao.knownArtistIds(results.artists.map { it.id }).toSet() }
        val albumIds = async { dao.knownAlbumIds(results.albums.map { it.id }).toSet() }
        val albumKeys = async {
            val albums = results.albums.filter { it.artistName != null }
            if (albums.isEmpty()) emptySet()
            else dao.knownAlbumKeys(albums.map { it.artistName!! }.distinct(), albums.map { it.name }.distinct()).toSet()
        }
        results.copy(
            tracks = results.tracks.filterNot { it.uri in trackUris.await() },
            artists = results.artists.filterNot { it.name in artistNames.await() || it.id in artistIds.await() },
            albums = results.albums.filterNot {
                it.id in albumIds.await() || "${it.artistName}\u0001${it.name}" in albumKeys.await()
            },
        )
    }

    suspend fun addRecent(item: RecentSearch) = store.edit { prefs ->
        val current = decode(prefs[recentKey])
        val next = (listOf(item) + current.filterNot { it.kind == item.kind && it.key == item.key && it.extra == item.extra })
            .take(MAX_RECENT)
        prefs[recentKey] = json.encodeToString(next)
    }

    suspend fun removeRecent(item: RecentSearch) = store.edit { prefs ->
        prefs[recentKey] = json.encodeToString(decode(prefs[recentKey]).filterNot { it == item })
    }

    suspend fun clearRecent() = store.edit { it.remove(recentKey) }

    private fun decode(raw: String?): List<RecentSearch> =
        raw?.let { runCatching { json.decodeFromString<List<RecentSearch>>(it) }.getOrNull() }.orEmpty()

    private companion object {
        const val MAX_RECENT = 10
    }
}
