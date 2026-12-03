package com.ryuto.encore

import android.app.Application
import android.content.Context
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.room.Room
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import com.ryuto.encore.ai.FallbackCardWriter
import com.ryuto.encore.ai.GeminiNanoWriter
import com.ryuto.encore.data.backup.BackupManager
import com.ryuto.encore.data.db.EncoreDatabase
import com.ryuto.encore.data.importer.StreamingHistoryImporter
import com.ryuto.encore.data.network.ImageNetworkGate
import com.ryuto.encore.data.network.NetworkConsent
import com.ryuto.encore.data.network.NetworkPolicy
import com.ryuto.encore.data.network.encoreHttpClient
import com.ryuto.encore.data.spotify.FallbackSources
import com.ryuto.encore.data.spotify.MetadataRefresher
import com.ryuto.encore.data.spotify.SpotifyApi
import com.ryuto.encore.data.spotify.SpotifyAuth
import com.ryuto.encore.data.spotify.SpotifyCatalog
import com.ryuto.encore.data.spotify.SpotifyStore
import com.ryuto.encore.data.spotify.SpotifySync
import com.ryuto.encore.domain.DataTime
import com.ryuto.encore.domain.ImportManager
import com.ryuto.encore.domain.RawQueries
import com.ryuto.encore.domain.StatsRepository
import com.ryuto.encore.domain.calendar.CalendarRepository
import com.ryuto.encore.domain.compare.CompareRepository
import com.ryuto.encore.domain.detail.DetailRepository
import com.ryuto.encore.domain.home.HomeRepository
import com.ryuto.encore.domain.insight.InsightEngine
import com.ryuto.encore.domain.insight.InsightRepository
import com.ryuto.encore.domain.insight.InsightWorker
import com.ryuto.encore.domain.recap.RecapRepository
import com.ryuto.encore.domain.search.SearchRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json

class EncoreApp : Application(), SingletonImageLoader.Factory {
    val container: AppContainer by lazy { AppContainer(this) }

    override fun newImageLoader(context: PlatformContext): ImageLoader {
        val gate = container.imageGate
        val http = container.http
        return ImageLoader.Builder(context)
            .components {
                add(OkHttpNetworkFetcherFactory(callFactory = { http.newBuilder().addInterceptor(gate.interceptor).build() }))
            }
            .build()
    }
}

class AppContainer(context: Context) {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val networkPolicy = NetworkPolicy(context)
    val networkConsent = NetworkConsent(networkPolicy)
    val imageGate = ImageNetworkGate(networkPolicy, appScope)

    val database = Room.databaseBuilder(context, EncoreDatabase::class.java, EncoreDatabase.NAME)
        .addMigrations(*EncoreDatabase.MIGRATIONS)
        .build()
    private val playDao = database.playDao()
    private val queries = RawQueries(database)

    val statsRepository = StatsRepository(playDao, database)
    val importManager = ImportManager(StreamingHistoryImporter(context, playDao), appScope)

    val searchRepository = SearchRepository(context, database.searchDao())
    val detailRepository = DetailRepository(database.searchDao())
    val recapRepository = RecapRepository(queries)

    internal val http = encoreHttpClient()
    private val spotifyJson = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
        coerceInputValues = true
    }
    val spotifyStore = SpotifyStore(context)
    val spotifyAuth = SpotifyAuth(spotifyStore, http, spotifyJson)
    val fallbackSources = FallbackSources(http, spotifyJson)
    val spotifyApi = SpotifyApi(spotifyAuth, http, spotifyJson)
    val metadataRefresher = MetadataRefresher(spotifyStore, spotifyApi, fallbackSources, database.metadataDao())
    val spotifyCatalog = SpotifyCatalog(spotifyApi, spotifyStore)
    val spotifySync = SpotifySync(context, spotifyStore, importManager.state, appScope)

    val geminiNano = GeminiNanoWriter(appScope, networkPolicy)
    val insightRepository = InsightRepository(database.insightDao())
    val insightEngine = InsightEngine(queries, database.insightDao(), FallbackCardWriter(geminiNano), appScope)
    val homeRepository = HomeRepository(queries)

    val calendarRepository = CalendarRepository(queries)
    val compareRepository = CompareRepository(queries, playDao)
    val backupManager = BackupManager(context, database, spotifyStore) {
        importManager.clearFingerprints()
    }

    init {
        appScope.launch { playDao.observeLastTs().collect { DataTime.update(it) } }
        insightEngine.start(statsRepository.playCount)
        InsightWorker.schedule(context)
    }
}

val LocalAppContainer = staticCompositionLocalOf<AppContainer> { error("AppContainer が未提供です") }
