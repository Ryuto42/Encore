package com.ryuto.encore.ui.recap

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ryuto.encore.domain.recap.Recap
import com.ryuto.encore.domain.recap.RecapRepository
import com.ryuto.encore.domain.recap.RecapYear
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface Loadable<out T> {
    data object Loading : Loadable<Nothing>
    data class Ready<T>(val value: T) : Loadable<T>
    data object Failed : Loadable<Nothing>
}

class RecapHubViewModel(repository: RecapRepository) : ViewModel() {
    private val _years = MutableStateFlow<Loadable<List<RecapYear>>>(Loadable.Loading)
    val years: StateFlow<Loadable<List<RecapYear>>> = _years.asStateFlow()

    init {
        viewModelScope.launch { _years.value = load { repository.years() } }
    }
}

class RecapViewModel(repository: RecapRepository, year: Int, month: Int?) : ViewModel() {
    private val _recap = MutableStateFlow<Loadable<Recap>>(Loadable.Loading)
    val recap: StateFlow<Loadable<Recap>> = _recap.asStateFlow()

    init {
        viewModelScope.launch { _recap.value = load { repository.recap(year, month) } }
    }
}

private suspend fun <T> load(block: suspend () -> T): Loadable<T> = try {
    Loadable.Ready(block())
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    Log.w("Recap", "リキャップの集計に失敗しました", e)
    Loadable.Failed
}
