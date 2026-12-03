package com.ryuto.encore.ai

import android.util.Log
import com.google.mlkit.genai.common.DownloadStatus
import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.common.GenAiException
import com.google.mlkit.genai.prompt.Generation
import com.google.mlkit.genai.prompt.GenerativeModel
import com.google.mlkit.genai.prompt.SystemInstruction
import com.google.mlkit.genai.prompt.TextPart
import com.google.mlkit.genai.prompt.generateContentRequest
import com.ryuto.encore.data.network.NetworkKind
import com.ryuto.encore.data.network.NetworkPolicy
import com.ryuto.encore.domain.insight.InsightType
import com.ryuto.encore.domain.insight.StoredFacts
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

sealed interface AiState {
    data object Checking : AiState
    data object Unavailable : AiState
    data class Downloading(val downloaded: Long, val total: Long) : AiState

    data object WaitingForWifi : AiState
    data object Ready : AiState
}

class GeminiNanoWriter(private val scope: CoroutineScope, private val network: NetworkPolicy) : CardWriter {

    private val _state = MutableStateFlow<AiState>(AiState.Checking)
    val state: StateFlow<AiState> = _state.asStateFlow()

    private var model: GenerativeModel? = null
    private var systemPromptSupported = false
    private var prepareJob: Job? = null
    private var wifiWaitJob: Job? = null
    private val inference = Mutex()

    @Volatile
    private var cooldownUntil = 0L

    fun prepare(allowMetered: Boolean = false) {
        if (prepareJob?.isActive == true || _state.value == AiState.Ready) return
        prepareJob = scope.launch {
            val m = model ?: runCatching { Generation.getClient() }.getOrNull()?.also { model = it }
            if (m == null) {
                _state.value = AiState.Unavailable
                return@launch
            }
            val status = try {
                m.checkStatus()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "checkStatus failed", e)
                FeatureStatus.UNAVAILABLE
            }
            when (status) {
                FeatureStatus.AVAILABLE -> becomeReady(m)
                FeatureStatus.DOWNLOADING -> download(m)
                FeatureStatus.DOWNLOADABLE ->
                    if (allowMetered || network.isUnmetered()) download(m) else waitForWifi()
                else -> _state.value = AiState.Unavailable
            }
        }
    }

    fun downloadNow() = prepare(allowMetered = true)

    private fun waitForWifi() {
        _state.value = AiState.WaitingForWifi
        if (wifiWaitJob?.isActive == true) return
        wifiWaitJob = scope.launch {
            network.kind.first { it == NetworkKind.UNMETERED }
            prepareJob?.join()
            if (_state.value == AiState.WaitingForWifi) prepare()
        }
    }

    private suspend fun download(m: GenerativeModel) {
        var total = 0L
        _state.value = AiState.Downloading(0, 0)
        try {
            m.download().collect { status ->
                when (status) {
                    is DownloadStatus.DownloadStarted -> {
                        total = status.bytesToDownload
                        _state.value = AiState.Downloading(0, total)
                    }
                    is DownloadStatus.DownloadProgress -> _state.value = AiState.Downloading(status.totalBytesDownloaded, total)
                    DownloadStatus.DownloadCompleted -> becomeReady(m)
                    is DownloadStatus.DownloadFailed -> {
                        Log.w(TAG, "download failed", status.e)
                        _state.value = AiState.Unavailable
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "download failed", e)
            _state.value = AiState.Unavailable
        }
    }

    private suspend fun becomeReady(m: GenerativeModel) {
        systemPromptSupported = try {
            m.isSystemPromptAvailable()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        }
        try {
            m.warmup()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // 温めに失敗しても推論はできる
        }
        _state.value = AiState.Ready
    }

    val coolingDown: Boolean get() = System.currentTimeMillis() < cooldownUntil

    override suspend fun write(facts: StoredFacts): CardText? {
        val m = model
        if (m == null || _state.value != AiState.Ready || System.currentTimeMillis() < cooldownUntil) return null
        return inference.withLock {
            // 1回目が検証に通らなければ温度を下げてもう一度だけ試す
            for (temperature in listOf(0.7f, 0.3f)) {
                val text = withTimeoutOrNull(TIMEOUT_MS) { generate(m, facts, temperature) } ?: continue
                if (FactChecker.verify(text, facts)) return@withLock text
            }
            null
        }
    }

    private suspend fun generate(m: GenerativeModel, facts: StoredFacts, temperature: Float): CardText? {
        val prompt = buildPrompt(facts)
        val system = if (facts.isEnglish) SYSTEM_EN else SYSTEM
        val request = if (systemPromptSupported) {
            generateContentRequest(SystemInstruction(system), TextPart(prompt)) { configure(temperature) }
        } else {
            generateContentRequest(TextPart("$system\n\n$prompt")) { configure(temperature) }
        }
        return try {
            val raw = m.generateContent(request).candidates.firstOrNull()?.text ?: return null
            parse(raw)
        } catch (e: CancellationException) {
            throw e
        } catch (e: GenAiException) {
            Log.w(TAG, "generate failed: ${e.errorCode}")
            when (e.errorCode) {
                GenAiException.ErrorCode.PER_APP_BATTERY_USE_QUOTA_EXCEEDED,
                GenAiException.ErrorCode.BUSY,
                -> cooldownUntil = System.currentTimeMillis() + COOLDOWN_MS
                // アプリがバックグラウンドにいると推論できない。前面に戻ったら再試行する
                GenAiException.ErrorCode.BACKGROUND_USE_BLOCKED -> cooldownUntil = System.currentTimeMillis() + BACKGROUND_RETRY_MS
                GenAiException.ErrorCode.NOT_AVAILABLE,
                GenAiException.ErrorCode.NOT_SUPPORTED,
                GenAiException.ErrorCode.AICORE_INCOMPATIBLE,
                GenAiException.ErrorCode.NEEDS_SYSTEM_UPDATE,
                -> _state.value = AiState.Unavailable
            }
            null
        } catch (e: Exception) {
            Log.w(TAG, "generate failed: ${e::class.simpleName}")
            null
        }
    }

    private fun com.google.mlkit.genai.prompt.GenerateContentRequest.Builder.configure(t: Float) {
        temperature = t
        topK = 16
        candidateCount = 1
        maxOutputTokens = 200
    }

    private fun buildPrompt(facts: StoredFacts): String {
        if (facts.isEnglish) return buildEnglishPrompt(facts)
        val label = InsightType.of(facts.type)?.label ?: "音楽の思い出"
        val json = buildJsonObject { facts.sheet.forEach { (k, v) -> put(k, v) } }.toString()
        val must = facts.required.joinToString("、") { "「$it」" }
        return """
            カードの種類：$label
            事実(JSON)：$json

            次の2行だけを出力してください。
            タイトル：（${TITLE_HINT}文字以内）
            本文：（${BODY_HINT}文字以内）

            ルール：
            - 数字・曲名・アーティスト名・日付は、事実JSONの値を一字一句そのまま使う
            - 事実JSONにない数字や出来事を書かない
            - 次の語句を必ずそのまま含める：$must
            - 親しみやすく、少しエモーショナルな日本語にする。絵文字とハッシュタグは使わない
        """.trimIndent()
    }

    private fun buildEnglishPrompt(facts: StoredFacts): String {
        val label = InsightType.of(facts.type)?.labelEn ?: "A music memory"
        val json = buildJsonObject { facts.sheet.forEach { (k, v) -> put(englishKey(k), v) } }.toString()
        val must = facts.required.joinToString(", ") { "\"$it\"" }
        return """
            Card type: $label
            Facts (JSON): $json

            Output exactly these two lines and nothing else.
            Title: (up to $TITLE_HINT_EN characters)
            Body: (up to $BODY_HINT_EN characters)

            Rules:
            - Copy numbers, song titles, artist names and dates exactly as they appear in the facts JSON
            - Do not mention any number or event that is not in the facts JSON
            - You must include these phrases exactly as written: $must
            - Write in warm, slightly emotional English. No emojis or hashtags
        """.trimIndent()
    }

    private fun englishKey(key: String): String {
        ENGLISH_KEYS[key]?.let { return it }
        AGO_KEY.matchEntire(key)?.let { m ->
            val n = m.groupValues[1].toInt()
            return "Song played on this day $n ${if (n == 1) "year" else "years"} ago"
        }
        return key
    }

    private fun parse(raw: String): CardText? {
        val lines = raw.lines().map { it.trim().trim('*', '#', ' ', '　') }.filter { it.isNotEmpty() }
        val titleIndex = lines.indexOfFirst { it.startsWith("タイトル") || it.startsWith("title", ignoreCase = true) }
        val bodyIndex = lines.indexOfFirst { it.startsWith("本文") || it.startsWith("body", ignoreCase = true) }
        if (titleIndex < 0 || bodyIndex < 0) return null
        val title = clean(lines[titleIndex].afterLabel())
        val body = clean((listOf(lines[bodyIndex].afterLabel()) + lines.drop(bodyIndex + 1)).joinToString(if (isLatin(raw)) " " else ""))
        return CardText(title, body, ai = true)
    }

    private fun isLatin(s: String) = s.none { it in '\u3040'..'\u9fff' }

    private fun String.afterLabel(): String {
        val i = indexOfFirst { it == '：' || it == ':' }
        return if (i >= 0) substring(i + 1) else ""
    }

    private fun clean(s: String): String {
        var t = s.trim().trim('"', '“', '”')
        if (t.startsWith("「") && t.endsWith("」") && t.count { it == '「' } == 1) t = t.substring(1, t.length - 1)
        return t.trim()
    }

    companion object {
        private const val TAG = "GeminiNanoWriter"
        private const val TIMEOUT_MS = 20_000L
        private const val COOLDOWN_MS = 10 * 60_000L
        private const val BACKGROUND_RETRY_MS = 5_000L
        private const val TITLE_HINT = 20
        private const val BODY_HINT = 80
        private const val TITLE_HINT_EN = 45
        private const val BODY_HINT_EN = 180
        private const val SYSTEM =
            "あなたは音楽ストリーミングの記録をふり返るアプリのコピーライターです。" +
                "与えられた事実だけを使って、カードに載せる短い日本語の文面を書きます。"
        private const val SYSTEM_EN =
            "You are a copywriter for an app that looks back on a person's music streaming history. " +
                "Using only the facts provided, you write short English copy for a card."
        private val AGO_KEY = Regex("""(\d+)年前の今日に聴いた曲""")
        private val ENGLISH_KEYS = mapOf(
            "1位" to "#1 song", "1位の回数" to "#1 song play count", "2位" to "#2 song", "3位" to "#3 song",
            "いちばん使った端末" to "Most used device", "いちばん多かった年" to "Year with the most", "いちばん聴いた年" to "Most played year",
            "いちばん聴いた曲" to "Most played song", "いちばん聴いた月" to "Most played month", "いちばん高かった年" to "Highest year",
            "これまでの再生回数" to "Total plays", "そのアーティスト" to "Its artist", "その国での再生回数" to "Plays in that country",
            "その年の再生回数" to "Plays that year", "その年の割合" to "Rate that year", "その年の回数" to "Plays that year",
            "その年の数" to "Count that year", "その日いちばん聴いた曲" to "Most played song that day", "その日の再生回数" to "Plays that day",
            "その曲の回数" to "Plays of that song", "その曲の深夜の回数" to "Late-night plays of that song", "その月の再生回数" to "Plays that month",
            "その月の回数" to "Plays that month", "その端末での再生回数" to "Plays on that device", "その間よく聴いた曲" to "Most played song during it",
            "アーティスト" to "Artist", "スキップ回数" to "Skips", "スキップ率" to "Skip rate", "ランキング" to "Rank", "今日" to "Today",
            "全期間の月数" to "Total months", "再び聴いた日" to "Date played again", "再会後の再生回数" to "Plays since returning",
            "再生しようとした回数" to "Times started", "再生回数" to "Plays", "出会ったアーティストの合計" to "Total artists discovered",
            "出会った日" to "Date first played", "初めて聴いた日" to "Date first played", "合計時間" to "Total time", "国" to "Country",
            "季節" to "Season", "年" to "Year", "年数" to "Years", "日付" to "Date", "日数" to "Days", "日時" to "Date and time",
            "映画" to "Movies", "時刻" to "Time", "曲名" to "Song", "曲数" to "Songs", "最初に聴いた日" to "Date first played",
            "最初に聴いた曲" to "First song played", "最初の年" to "First year", "最初の年の割合" to "First year rate",
            "最初の端末" to "First device", "最後に聴いた日" to "Date last played", "最新の年" to "Latest year",
            "最新の年の割合" to "Latest year rate", "最新の年の数" to "Latest year count", "最新の端末" to "Latest device", "月" to "Month",
            "期間" to "Period", "東京↔新大阪の新幹線" to "Tokyo–Osaka bullet train trips", "深夜によく聴く曲" to "Top late-night song",
            "深夜の再生回数" to "Late-night plays", "深夜（0時〜5時）の割合" to "Share of plays from midnight to 5 AM", "端末の数" to "Devices",
            "節目" to "Milestone", "累計時間" to "Total listening time", "終了" to "End", "終了日" to "End date", "経過年数" to "Years ago",
            "続いた時間" to "Duration", "聴いた月の数" to "Months listened", "見つかった年数" to "Years found", "記念日" to "Anniversary",
            "連続日数" to "Streak length", "開始" to "Start", "開始日" to "Start date", "離れていた期間" to "Time apart",
        )
    }
}
