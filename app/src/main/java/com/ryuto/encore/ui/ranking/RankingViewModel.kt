package com.ryuto.encore.ui.ranking

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ryuto.encore.data.db.PeriodSummary
import com.ryuto.encore.domain.PeriodCalendar
import com.ryuto.encore.domain.PeriodKind
import com.ryuto.encore.domain.PeriodSlot
import com.ryuto.encore.domain.RankedItem
import com.ryuto.encore.domain.RankingCategory
import com.ryuto.encore.domain.RankingMetric
import com.ryuto.encore.domain.StatsRepository
import com.ryuto.encore.domain.TimeRange
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate

data class RankingFilters(
    val category: RankingCategory = RankingCategory.TRACKS,
    val kind: PeriodKind = PeriodKind.MONTH,
    val slotStart: LocalDate? = null,
    val metric: RankingMetric = RankingMetric.PLAYS,
    val customRange: TimeRange? = null,
)

data class RankingPage(val items: List<RankedItem>, val summary: PeriodSummary)

data class RankingUiState(
    val filters: RankingFilters = RankingFilters(),
    val slots: List<PeriodSlot> = emptyList(),
    val selectedSlot: PeriodSlot? = null,
    val pages: Map<LocalDate?, RankingPage> = emptyMap(),
    val hasAnyData: Boolean = true,
) {
    val selectedIndex: Int get() = slots.indexOf(selectedSlot).coerceAtLeast(0)
}

@OptIn(FlowPreview::class)
class RankingViewModel(private val repository: StatsRepository) : ViewModel() {

    private val filters = MutableStateFlow(RankingFilters())
    private val _state = MutableStateFlow(RankingUiState())
    val state: StateFlow<RankingUiState> = _state.asStateFlow()

    private var pageContext: Any? = null

    init {
        viewModelScope.launch {
            combine(filters, repository.playCount.debounce(400)) { f, count -> f to count }
                .collectLatest { (f, count) ->
                    val context = listOf(f.category, f.metric, f.kind, f.customRange, count)
                    if (context != pageContext) {
                        pageContext = context
                        _state.update { it.copy(pages = emptyMap()) }
                    }
                    val bounds = repository.bounds()
                    val slots = if (bounds.firstTs != null && bounds.lastTs != null) {
                        PeriodCalendar.slots(f.kind, bounds.firstTs, bounds.lastTs)
                    } else {
                        emptyList()
                    }
                    val slot = slots.firstOrNull { it.start == f.slotStart } ?: slots.firstOrNull()
                    _state.update { it.copy(filters = f, slots = slots, selectedSlot = slot, hasAnyData = count > 0) }

                    if (f.kind == PeriodKind.ALL || f.kind == PeriodKind.CUSTOM) {
                        val range = if (f.kind == PeriodKind.ALL) TimeRange.ALL else f.customRange ?: TimeRange.ALL
                        load(null, f, range, if (f.kind == PeriodKind.ALL) null else range.previous())
                        return@collectLatest
                    }
                    val index = slots.indexOf(slot)
                    // 表示中 → 左右の順に読み込む（スワイプしたときに中身が出ているように）
                    listOf(index, index - 1, index + 1).mapNotNull { slots.getOrNull(it) }.forEach { target ->
                        load(target.start, f, target.range(), PeriodCalendar.previousSlot(target).range())
                    }
                }
        }
    }

    private suspend fun load(key: LocalDate?, f: RankingFilters, range: TimeRange, previous: TimeRange?) {
        if (_state.value.pages.containsKey(key)) return
        val items = repository.ranking(f.category, range, f.metric, previous = previous)
        val summary = repository.summary(range)
        _state.update { it.copy(pages = it.pages + (key to RankingPage(items, summary))) }
    }

    fun selectCategory(category: RankingCategory) = filters.update { it.copy(category = category) }

    fun selectKind(kind: PeriodKind) = filters.update { it.copy(kind = kind, slotStart = null) }

    fun selectSlot(slot: PeriodSlot) = filters.update { it.copy(slotStart = slot.start) }

    fun selectMetric(metric: RankingMetric) = filters.update { it.copy(metric = metric) }

    fun setCustomRange(range: TimeRange) = filters.update { it.copy(kind = PeriodKind.CUSTOM, customRange = range) }
}
