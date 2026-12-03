package com.ryuto.encore.domain

import android.net.Uri
import com.ryuto.encore.i18n.tr
import com.ryuto.encore.data.importer.ImportProgress
import com.ryuto.encore.data.importer.ImportResult
import com.ryuto.encore.data.importer.NoHistoryFilesException
import com.ryuto.encore.data.importer.StreamingHistoryImporter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface ImportState {
    data object Idle : ImportState
    data class Running(val progress: ImportProgress?) : ImportState
    data class Done(val result: ImportResult) : ImportState
    data class Failed(val message: String) : ImportState
}

/** 画面遷移しても取り込みが止まらないよう、アプリスコープで実行して状態を公開する。 */
class ImportManager(
    private val importer: StreamingHistoryImporter,
    private val scope: CoroutineScope,
) {
    private val _state = MutableStateFlow<ImportState>(ImportState.Idle)
    val state: StateFlow<ImportState> = _state.asStateFlow()

    private var job: Job? = null
    private val lock = Any()

    fun importFolder(treeUri: Uri) = start { importer.importFromTree(treeUri, it) }

    fun importZip(zipUri: Uri) = start { importer.importFromZip(zipUri, it) }

    suspend fun clearFingerprints() = importer.clearFingerprints()

    fun reset() {
        if (_state.value !is ImportState.Running) _state.value = ImportState.Idle
    }

    private fun start(block: suspend ((ImportProgress) -> Unit) -> ImportResult) {
        synchronized(lock) {
            if (job?.isActive == true) return
            _state.value = ImportState.Running(null)
            job = launchImport(block)
        }
    }

    private fun launchImport(block: suspend ((ImportProgress) -> Unit) -> ImportResult): Job {
        return scope.launch(Dispatchers.IO) {
            _state.value = try {
                ImportState.Done(block { _state.value = ImportState.Running(it) })
            } catch (e: CancellationException) {
                _state.value = ImportState.Idle
                throw e
            } catch (e: NoHistoryFilesException) {
                ImportState.Failed(e.message ?: tr("履歴ファイルが見つかりませんでした", "Couldn't find any history files"))
            } catch (e: Exception) {
                ImportState.Failed(tr("読み込みに失敗しました: ${e.message ?: e::class.simpleName}", "Import failed: ${e.message ?: e::class.simpleName}"))
            }
        }
    }
}
