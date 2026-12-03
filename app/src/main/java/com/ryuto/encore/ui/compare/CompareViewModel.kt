package com.ryuto.encore.ui.compare

import com.ryuto.encore.domain.DataTime
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ryuto.encore.domain.TimeRange
import com.ryuto.encore.domain.compare.CompareCategory
import com.ryuto.encore.domain.compare.ComparePreset
import com.ryuto.encore.domain.compare.CompareRepository
import com.ryuto.encore.domain.compare.CompareResult
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class CompareUiState(
    val preset: ComparePreset = ComparePreset.MONTH,
    val rangeA: TimeRange,
    val rangeB: TimeRange,
    val category: CompareCategory = CompareCategory.ARTISTS,
    val result: CompareResult? = null,
    val loading: Boolean = true,
) {
    val labelA: String get() = preset.labelA
    val labelB: String get() = preset.labelB
}

@OptIn(FlowPreview::class)
class CompareViewModel(private val repository: CompareRepository, playCount: Flow<Int>) : ViewModel() {
    private val _state = MutableStateFlow(
        ComparePreset.MONTH.periods(DataTime.zonedNow())!!.let { (a, b) -> CompareUiState(rangeA = a, rangeB = b) },
    )
    val state: StateFlow<CompareUiState> = _state.asStateFlow()

    private var job: Job? = null

    init {
        // 履歴の最後の日を読み終えたら、その日を基準に期間を決め直す
        viewModelScope.launch {
            DataTime.instant()
            selectPreset(_state.value.preset)
        }
        load()
        viewModelScope.launch { playCount.drop(1).debounce(800).collect { load() } }
    }

    fun selectPreset(preset: ComparePreset) {
        val periods = preset.periods(DataTime.zonedNow())
        _state.update {
            if (periods == null) it.copy(preset = preset) else it.copy(preset = preset, rangeA = periods.first, rangeB = periods.second)
        }
        load()
    }

    fun setRangeA(range: TimeRange) {
        _state.update { it.copy(preset = ComparePreset.CUSTOM, rangeA = range) }
        load()
    }

    fun setRangeB(range: TimeRange) {
        _state.update { it.copy(preset = ComparePreset.CUSTOM, rangeB = range) }
        load()
    }

    fun selectCategory(category: CompareCategory) = _state.update { it.copy(category = category) }

    private fun load() {
        job?.cancel()
        _state.update { it.copy(loading = true) }
        val s = _state.value
        job = viewModelScope.launch {
            val result = repository.compare(s.rangeA, s.rangeB)
            _state.update { it.copy(result = result, loading = false) }
        }
    }
}
