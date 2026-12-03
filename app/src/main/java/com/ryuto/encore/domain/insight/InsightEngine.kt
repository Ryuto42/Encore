package com.ryuto.encore.domain.insight

import com.ryuto.encore.domain.DataTime
import com.ryuto.encore.domain.RawQueries
import android.util.Log
import com.ryuto.encore.ai.AiState
import com.ryuto.encore.ai.FallbackCardWriter
import com.ryuto.encore.data.db.InsightCardEntity
import com.ryuto.encore.data.db.InsightDao
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.random.Random

class InsightEngine(
    private val queries: RawQueries,
    private val dao: InsightDao,
    private val writer: FallbackCardWriter,
    private val scope: CoroutineScope,
    private val generators: List<InsightGenerator> = AllGenerators,
) {
    private val refreshLock = Mutex()
    private val aiLock = Mutex()
    private val aiTried = mutableSetOf<String>()

    private val _generating = MutableStateFlow(false)
    val generating: StateFlow<Boolean> = _generating.asStateFlow()

    val aiState: StateFlow<AiState> get() = writer.gemini.state

    @OptIn(FlowPreview::class)
    fun start(playCount: Flow<Int>) {
        writer.gemini.prepare()
        scope.launch {
            playCount.debounce(1_500).distinctUntilChanged().filter { it > 0 }.collect {
                logFailure("refresh") { refresh(if (dao.visibleCount() == 0) INITIAL_BATCH else BATCH) }
            }
        }
        scope.launch {
            writer.gemini.state.filter { it == AiState.Ready }.collect { logFailure("upgrade") { upgradeWithAi(UPGRADE_BATCH) } }
        }
    }

    suspend fun refresh(maxNew: Int = BATCH, fromBackground: Boolean = false): Int = refreshLock.withLock {
        _generating.value = true
        try {
            val created = withContext(Dispatchers.IO) { generate(maxNew) }
            if (created > 0 && !fromBackground) scope.launch { logFailure("upgrade") { upgradeWithAi(created + 1) } }
            created
        } finally {
            _generating.value = false
        }
    }

    private suspend fun generate(maxNew: Int): Int {
        val existing = dao.allIds().toHashSet()
        val ctx = InsightContext(queries, InsightClock(now = DataTime.instant()), existing)
        val size = generators.size
        val ordered = generators.filter { it.daily } + generators.withIndex()
            .filter { (_, g) -> !g.daily && g.fixedKey?.let { !ctx.exists(g.type, it) } != false }
            .sortedByDescending { (i, _) -> (size - i) * 2 + Random.nextInt(0, 60) }
            .map { it.value }

        val picked = mutableListOf<InsightFact>()
        for (g in ordered) {
            if (picked.size >= maxNew && !g.daily) break
            val facts = try {
                g.generate(ctx)
            } catch (e: Exception) {
                Log.w(TAG, "generator ${g.type} failed", e)
                emptyList()
            }
            facts.filter { f -> f.id !in existing && picked.none { it.id == f.id } }
                .maxByOrNull { it.priority }
                ?.let { picked += it }
        }
        if (picked.isEmpty()) return 0

        picked.sortByDescending { it.priority }
        val now = System.currentTimeMillis()
        val cards = picked.mapIndexed { i, f ->
            val stored = f.stored()
            val text = writer.write(stored, allowAi = false)
            InsightCardEntity(
                id = f.id,
                type = f.type.id,
                factsJson = InsightJson.encodeToString(StoredFacts.serializer(), stored),
                title = text.title,
                body = text.body,
                createdAt = now - i,
                aiGenerated = false,
            )
        }
        dao.insertAll(cards)
        return cards.size
    }

    suspend fun upgradeWithAi(limit: Int = UPGRADE_BATCH) = aiLock.withLock {
        if (writer.gemini.state.value != AiState.Ready) return@withLock
        withContext(Dispatchers.IO) {
            val targets = dao.withoutAiText(limit + aiTried.size).filter { it.id !in aiTried }.take(limit)
            for (card in targets) {
                if (writer.gemini.state.value != AiState.Ready) break
                if (writer.gemini.coolingDown) break
                aiTried += card.id
                val facts = decodeFacts(card.factsJson) ?: continue
                val text = writer.writeWithAiOnly(facts)
                if (text == null) {
                    // 端末側の都合（バックグラウンド・混雑）で書けなかったものは次の機会にもう一度
                    if (writer.gemini.coolingDown) aiTried -= card.id
                    continue
                }
                dao.updateAiText(card.id, text.title, text.body)
            }
        }
    }

    fun requestAiUpgrade() {
        writer.gemini.prepare()
        scope.launch { logFailure("upgrade") { upgradeWithAi(UPGRADE_BATCH) } }
    }

    /** アプリ全体のスコープで動くので、1 回の失敗で収集が止まったりアプリが落ちたりしないようにする。 */
    private suspend fun logFailure(what: String, block: suspend () -> Unit) {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "$what failed", e)
        }
    }

    companion object {
        private const val TAG = "InsightEngine"
        const val INITIAL_BATCH = 6
        const val BATCH = 3
        const val UPGRADE_BATCH = 4
    }
}
