package com.ryuto.encore.ui.calendar

import com.ryuto.encore.domain.DataTime
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ryuto.encore.domain.calendar.CalendarMetric
import com.ryuto.encore.domain.calendar.CalendarRepository
import com.ryuto.encore.domain.calendar.CalendarYear
import com.ryuto.encore.domain.calendar.DayDetail
import com.ryuto.encore.domain.calendar.YearStats
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate

data class CalendarUiState(
    val years: List<Int> = emptyList(),
    val year: Int = DataTime.today().year,
    val metric: CalendarMetric = CalendarMetric.TIME,
    val data: CalendarYear? = null,
    val stats: YearStats? = null,
    val loading: Boolean = true,
    val selectedDay: LocalDate? = null,
    val dayDetail: DayDetail? = null,
)

@OptIn(FlowPreview::class)
class CalendarViewModel(private val repository: CalendarRepository, playCount: Flow<Int>) : ViewModel() {
    private val _state = MutableStateFlow(CalendarUiState())
    val state: StateFlow<CalendarUiState> = _state.asStateFlow()

    private var yearJob: Job? = null
    private var dayJob: Job? = null

    init {
        viewModelScope.launch {
            playCount.debounce(500).collect {
                val years = repository.years()
                val current = _state.value.year
                val year = if (current in years || years.isEmpty()) current else years.last()
                _state.update { it.copy(years = years, year = year) }
                loadYear(year)
            }
        }
    }

    fun selectYear(year: Int) {
        if (year == _state.value.year) return
        _state.update { it.copy(year = year) }
        loadYear(year)
    }

    fun selectMetric(metric: CalendarMetric) {
        _state.update { s -> s.copy(metric = metric, stats = s.data?.let { CalendarRepository.stats(it, metric) }) }
    }

    fun selectDay(day: LocalDate?) {
        dayJob?.cancel()
        _state.update { it.copy(selectedDay = day, dayDetail = null) }
        if (day == null) return
        dayJob = viewModelScope.launch {
            val detail = repository.day(day)
            _state.update { if (it.selectedDay == day) it.copy(dayDetail = detail) else it }
        }
    }

    private fun loadYear(year: Int) {
        yearJob?.cancel()
        _state.update { it.copy(loading = true) }
        yearJob = viewModelScope.launch {
            val data = repository.year(year)
            _state.update {
                it.copy(data = data, stats = CalendarRepository.stats(data, it.metric), loading = false)
            }
        }
    }
}
