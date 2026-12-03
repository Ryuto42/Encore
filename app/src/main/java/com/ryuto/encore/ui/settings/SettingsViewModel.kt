package com.ryuto.encore.ui.settings

import android.net.Uri
import com.ryuto.encore.i18n.tr
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ryuto.encore.AppContainer
import com.ryuto.encore.data.backup.BackupException
import com.ryuto.encore.data.db.MetaProgress
import com.ryuto.encore.data.spotify.MetadataWorkState
import com.ryuto.encore.domain.ImportManager
import com.ryuto.encore.domain.ImportState
import com.ryuto.encore.domain.StatsRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.sample
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class DataInfo(val count: Int, val firstTs: Long?, val lastTs: Long?)

data class SpotifyUiState(
    val clientId: String? = null,
    val clientSecretSet: Boolean = false,
    val tracks: MetaProgress? = null,
    val artists: MetaProgress? = null,
    val work: MetadataWorkState = MetadataWorkState.Idle,
    val apiBlockedUntil: Long? = null,
)

data class CredentialNotice(val message: String, val error: Boolean)

@OptIn(FlowPreview::class)
class SettingsViewModel(container: AppContainer) : ViewModel() {
    private val importManager: ImportManager = container.importManager
    private val statsRepository: StatsRepository = container.statsRepository
    private val store = container.spotifyStore
    private val auth = container.spotifyAuth
    private val sync = container.spotifySync
    private val consent = container.networkConsent
    private val backupManager = container.backupManager

    val importState: StateFlow<ImportState> = importManager.state

    val dataInfo: StateFlow<DataInfo?> = statsRepository.playCount
        .sample(500)
        .map { count ->
            val bounds = statsRepository.bounds()
            DataInfo(count, bounds.firstTs, bounds.lastTs)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val spotify: StateFlow<SpotifyUiState> = run {
        val metaDao = container.database.metadataDao()
        // 復号した Secret は真偽値にしてすぐ捨てる
        val secretSet = store.hasClientSecret.distinctUntilChanged()
        val account = combine(store.clientId, secretSet, ::Pair)
        val progress = combine(
            metaDao.observeTrackProgress().sample(1_000),
            metaDao.observeArtistProgress().sample(1_000),
            ::Pair,
        )
        combine(account, progress, sync.metadataState, store.apiBlockedUntil) { (id, hasSecret), p, work, blockedUntil ->
            SpotifyUiState(
                apiBlockedUntil = blockedUntil?.takeIf { it > System.currentTimeMillis() },
                clientId = id,
                clientSecretSet = hasSecret,
                tracks = p.first,
                artists = p.second,
                work = work,
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SpotifyUiState())
    }

    private val _deleting = MutableStateFlow(false)
    val deleting: StateFlow<Boolean> = _deleting.asStateFlow()

    private val _verifying = MutableStateFlow(false)
    val verifying: StateFlow<Boolean> = _verifying.asStateFlow()

    private val _credentialNotice = MutableStateFlow<CredentialNotice?>(null)
    val credentialNotice: StateFlow<CredentialNotice?> = _credentialNotice.asStateFlow()

    fun importFolder(uri: Uri) {
        if (!_deleting.value) importManager.importFolder(uri)
    }

    fun importZip(uri: Uri) {
        if (!_deleting.value) importManager.importZip(uri)
    }

    fun dismissResult() = importManager.reset()

    fun deleteAll() {
        if (_deleting.value || importState.value is ImportState.Running || _backupState.value.busy) return
        _deleting.value = true
        viewModelScope.launch {
            try {
                statsRepository.deleteAll()
                importManager.clearFingerprints()
            } finally {
                _deleting.value = false
            }
        }
    }

    val lastBackupAt: StateFlow<Long?> = backupManager.lastBackupAt
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val includeClientId: StateFlow<Boolean> = backupManager.includeClientId
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    private val _backupState = MutableStateFlow<BackupUiState>(BackupUiState.Idle)
    val backupState: StateFlow<BackupUiState> = _backupState.asStateFlow()

    fun setIncludeClientId(value: Boolean) {
        viewModelScope.launch { backupManager.setIncludeClientId(value) }
    }

    fun backup(uri: Uri) = runBackup(BackupUiState.Working(tr("バックアップを作成中…", "Creating backup…"))) {
        BackupUiState.BackupDone(backupManager.backup(uri, backupManager.includeClientId.first()))
    }

    fun inspectRestore(uri: Uri) = runBackup(BackupUiState.Working(tr("バックアップを確認中…", "Checking backup…"))) {
        BackupUiState.RestoreReady(backupManager.inspect(uri))
    }

    fun confirmRestore() {
        val ready = _backupState.value as? BackupUiState.RestoreReady ?: return
        _backupState.value = BackupUiState.Idle
        runBackup(BackupUiState.Working(tr("復元中…", "Restoring…"))) {
            backupManager.apply(ready.candidate)
            BackupUiState.Restored
        }
    }

    fun cancelRestore() {
        (_backupState.value as? BackupUiState.RestoreReady)?.let { backupManager.discard(it.candidate) }
        _backupState.value = BackupUiState.Idle
    }

    fun dismissBackup() {
        if (_backupState.value is BackupUiState.BackupDone || _backupState.value is BackupUiState.Failed) {
            _backupState.value = BackupUiState.Idle
        }
    }

    private fun runBackup(working: BackupUiState.Working, block: suspend () -> BackupUiState) {
        val current = _backupState.value
        if (current.busy || current is BackupUiState.RestoreReady || _deleting.value || importState.value is ImportState.Running) return
        _backupState.value = working
        viewModelScope.launch {
            _backupState.value = try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: BackupException) {
                BackupUiState.Failed(e.message ?: tr("失敗しました", "Failed"))
            } catch (e: Exception) {
                BackupUiState.Failed(tr("失敗しました: ${e.message ?: e::class.simpleName}", "Failed: ${e.message ?: e::class.simpleName}"))
            }
        }
    }

    fun saveClientId(value: String) = saveCredential { store.setClientId(value.trim()) }

    fun saveClientSecret(value: String) = saveCredential { store.setClientSecret(value.trim()) }

    fun dismissCredentialNotice() {
        _credentialNotice.value = null
    }

    private fun saveCredential(save: suspend () -> Unit) {
        if (_verifying.value) return
        _verifying.value = true
        _credentialNotice.value = null
        viewModelScope.launch {
            try {
                save()
                _credentialNotice.value = verifyCredentials()
            } finally {
                _verifying.value = false
            }
        }
    }

    private suspend fun verifyCredentials(): CredentialNotice? {
        if (store.clientId().isNullOrBlank() || store.clientSecret().isNullOrBlank()) return null
        if (!consent.ensureAllowed(tr("Client ID・Client Secret の確認", "verifying the Client ID and Client Secret"))) {
            return CredentialNotice(tr("保存しました（通信しなかったため、まだ確認していません）", "Saved (not verified yet because no connection was made)"), error = false)
        }
        return try {
            auth.verifyClientCredentials()
            CredentialNotice(tr("Spotify で確認しました。画像の取得を始められます。", "Verified with Spotify. You can start fetching images."), error = false)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            CredentialNotice(e.message ?: tr("確認に失敗しました", "Verification failed"), error = true)
        }
    }
}
