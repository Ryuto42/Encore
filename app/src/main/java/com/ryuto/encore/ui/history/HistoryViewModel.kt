package com.ryuto.encore.ui.history

import com.ryuto.encore.i18n.tr
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ryuto.encore.AppContainer
import com.ryuto.encore.ai.AiState
import com.ryuto.encore.domain.insight.CardImages
import com.ryuto.encore.domain.insight.InsightCard
import com.ryuto.encore.domain.insight.InsightEngine
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class HistoryTab(private val ja: String, private val en: String) {
    FEED("フィード", "Feed"), SAVED("保存済み", "Saved");

    val label: String get() = tr(ja, en)
}

data class Notice(val message: String, val undoCardId: String? = null, val stamp: Long = System.nanoTime())

@OptIn(ExperimentalCoroutinesApi::class)
class HistoryViewModel(container: AppContainer) : ViewModel() {
    private val repository = container.insightRepository
    private val engine = container.insightEngine

    private val _tab = MutableStateFlow(HistoryTab.FEED)
    val tab: StateFlow<HistoryTab> = _tab.asStateFlow()

    val cards: StateFlow<List<InsightCard>?> = _tab
        .flatMapLatest { if (it == HistoryTab.FEED) repository.feed else repository.saved }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val images: StateFlow<CardImages> = repository.images(cards.filterNotNull())
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CardImages())

    val playCount: StateFlow<Int?> = container.statsRepository.playCount
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val aiState: StateFlow<AiState> = engine.aiState

    private val gemini = container.geminiNano
    private val consent = container.networkConsent

    fun downloadAiModel() {
        viewModelScope.launch {
            if (consent.ensureAllowed(tr("Gemini Nano のモデルのダウンロード", "downloading the Gemini Nano model"))) gemini.downloadNow()
        }
    }
    val generating: StateFlow<Boolean> = engine.generating

    private val _refreshing = MutableStateFlow(false)
    val refreshing: StateFlow<Boolean> = _refreshing.asStateFlow()

    private val _notice = MutableStateFlow<Notice?>(null)
    val notice: StateFlow<Notice?> = _notice.asStateFlow()

    /** 一度表示したカード。スクロールで戻ってきたときに登場アニメーションを繰り返さないため。 */
    val revealed: MutableSet<String> = mutableSetOf()

    init {
        engine.requestAiUpgrade()
    }

    fun select(tab: HistoryTab) {
        _tab.value = tab
    }

    fun refresh() {
        if (_refreshing.value) return
        viewModelScope.launch {
            _refreshing.value = true
            try {
                val created = engine.refresh(InsightEngine.BATCH)
                if (created == 0) _notice.value = Notice(tr("いまは新しいカードがありません", "No new cards right now"))
            } finally {
                _refreshing.value = false
            }
        }
    }

    fun togglePin(card: InsightCard) = viewModelScope.launch {
        repository.setPinned(card.id, !card.entity.pinned)
        _notice.value = Notice(if (card.entity.pinned) tr("ピン留めを解除しました", "Unpinned") else tr("ピン留めしました", "Pinned"))
    }

    fun toggleSave(card: InsightCard) = viewModelScope.launch {
        repository.setSaved(card.id, !card.entity.saved)
        _notice.value = Notice(if (card.entity.saved) tr("保存を解除しました", "Removed from Saved") else tr("保存しました", "Saved"))
    }

    fun dismiss(card: InsightCard) = viewModelScope.launch {
        repository.dismiss(card.id)
        _notice.value = Notice(tr("カードを非表示にしました", "Card hidden"), undoCardId = card.id)
    }

    fun undo(notice: Notice) {
        val id = notice.undoCardId ?: return
        _notice.value = null
        viewModelScope.launch { repository.undismiss(id) }
    }

    fun clearNotice(notice: Notice) {
        if (_notice.value == notice) _notice.value = null
    }
}
