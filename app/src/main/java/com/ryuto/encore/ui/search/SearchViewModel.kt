package com.ryuto.encore.ui.search

import com.ryuto.encore.i18n.tr
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ryuto.encore.data.db.RankRow
import com.ryuto.encore.data.network.NetworkConsent
import com.ryuto.encore.data.network.NetworkKind
import com.ryuto.encore.data.network.NetworkPolicy
import com.ryuto.encore.data.spotify.CatalogResults
import com.ryuto.encore.data.spotify.SpotifyCatalog
import com.ryuto.encore.domain.search.RecentSearch
import com.ryuto.encore.domain.search.SearchRepository
import com.ryuto.encore.domain.search.SearchResults
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class SearchFilter(private val ja: String, private val en: String) {
    ALL("すべて", "All"),
    TRACKS("曲", "Songs"),
    ARTISTS("アーティスト", "Artists"),
    ALBUMS("アルバム", "Albums"),
    SHOWS("ポッドキャスト", "Podcasts");

    val label: String get() = tr(ja, en)
}

@OptIn(FlowPreview::class)
class SearchViewModel(
    private val repository: SearchRepository,
    playCount: Flow<Int>,
    private val catalog: SpotifyCatalog,
    private val network: NetworkPolicy,
    private val consent: NetworkConsent,
) : ViewModel() {

    var query by mutableStateOf("")
        private set
    var filter by mutableStateOf(SearchFilter.ALL)
        private set
    var results by mutableStateOf<SearchResults?>(null)
        private set
    var loading by mutableStateOf(false)
        private set
    var topArtists by mutableStateOf<List<RankRow>?>(null)
        private set

    var catalogResults by mutableStateOf<CatalogResults?>(null)
        private set

    var catalogOnRequest by mutableStateOf(false)
        private set

    val recent: StateFlow<List<RecentSearch>> =
        repository.recent.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    init {
        viewModelScope.launch {
            snapshotFlow { query.trim() }
                .distinctUntilChanged()
                .debounce { if (it.isEmpty()) 0L else DEBOUNCE_MS }
                .collectLatest { text ->
                    catalogResults = null
                    catalogOnRequest = false
                    if (text.isEmpty()) {
                        results = null
                        loading = false
                        filter = SearchFilter.ALL
                    } else {
                        loading = true
                        results = repository.search(text)
                        loading = false
                        delay(CATALOG_DELAY_MS)
                        if (catalog.ready()) {
                            when (network.current()) {
                                NetworkKind.UNMETERED -> loadCatalog(text)
                                NetworkKind.METERED -> catalogOnRequest = true
                                NetworkKind.OFFLINE -> Unit
                            }
                        }
                    }
                }
        }
        viewModelScope.launch {
            playCount.debounce(1_000).distinctUntilChanged().collectLatest {
                topArtists = repository.topArtists()
            }
        }
    }

    fun searchCatalogOnMobile() {
        val text = query.trim()
        if (text.isEmpty()) return
        viewModelScope.launch {
            if (!consent.ensureAllowed(tr("Spotify のカタログ検索", "searching the Spotify catalog"))) return@launch
            if (query.trim() != text) return@launch
            catalogOnRequest = false
            loadCatalog(text)
        }
    }

    private suspend fun loadCatalog(text: String) {
        val found = catalog.searchCatalog(text, CATALOG_LIMIT)
        val unheard = try {
            repository.unheard(found)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            found
        }
        if (query.trim() == text) catalogResults = unheard
    }

    fun updateQuery(text: String) {
        query = text
    }

    fun selectFilter(value: SearchFilter) {
        filter = value
    }

    fun submit() {
        val text = query.trim()
        if (text.isNotEmpty()) viewModelScope.launch { repository.addRecent(RecentSearch.query(text)) }
    }

    fun remember(item: RecentSearch) {
        viewModelScope.launch { repository.addRecent(item) }
    }

    fun removeRecent(item: RecentSearch) {
        viewModelScope.launch { repository.removeRecent(item) }
    }

    fun clearRecent() {
        viewModelScope.launch { repository.clearRecent() }
    }

    private companion object {
        const val DEBOUNCE_MS = 200L
        const val CATALOG_DELAY_MS = 350L
        const val CATALOG_LIMIT = 8
    }
}
