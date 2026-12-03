package com.ryuto.encore.ui.settings

import androidx.compose.animation.AnimatedVisibility
import com.ryuto.encore.i18n.Lang
import com.ryuto.encore.i18n.plural
import com.ryuto.encore.i18n.tr
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.ryuto.encore.data.backup.BackupManager
import com.ryuto.encore.data.backup.BackupManifest
import com.ryuto.encore.data.backup.RestoreCandidate
import com.ryuto.encore.ui.components.formatNumber
import com.ryuto.encore.ui.components.formatShortDate
import com.ryuto.encore.ui.theme.EncoreColors
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

sealed interface BackupUiState {
    data object Idle : BackupUiState
    data class Working(val message: String) : BackupUiState
    data class BackupDone(val manifest: BackupManifest) : BackupUiState
    data class RestoreReady(val candidate: RestoreCandidate) : BackupUiState
    data object Restored : BackupUiState
    data class Failed(val message: String) : BackupUiState
}

val BackupUiState.busy: Boolean get() = this is BackupUiState.Working || this == BackupUiState.Restored

private val backupTimeFormatter = DateTimeFormatter.ofPattern(tr("yyyy年M月d日 H:mm", "MMM d, yyyy H:mm"), Lang.locale)

private fun formatBackupTime(epochMs: Long): String =
    Instant.ofEpochMilli(epochMs).atZone(ZoneId.systemDefault()).format(backupTimeFormatter)

internal fun LazyListScope.backupSection(
    state: BackupUiState,
    lastBackupAt: Long?,
    includeClientId: Boolean,
    enabled: Boolean,
    onBackup: () -> Unit,
    onRestore: () -> Unit,
    onIncludeClientId: (Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    val busy = state.busy
    item(key = "backup_header") { SectionHeader(tr("バックアップ", "Backup"), info = BACKUP_INFO) }
    item(key = "backup_group") {
        SettingsGroup {
            SettingsRow(
                title = tr("バックアップを作成", "Create backup"),
                icon = Icons.Rounded.Backup,
                iconTint = EncoreColors.Green,
                enabled = enabled && !busy,
                onClick = onBackup,
            )
            SettingsSwitchRow(
                title = tr("Spotify の Client ID を含める", "Include Spotify Client ID"),
                icon = Icons.Rounded.Key,
                checked = includeClientId,
                enabled = !busy,
                onCheckedChange = onIncludeClientId,
            )
            SettingsRow(
                title = tr("バックアップから復元", "Restore from backup"),
                icon = Icons.Rounded.Restore,
                iconTint = EncoreColors.Green,
                enabled = enabled && !busy,
                onClick = onRestore,
            )
            SettingsRow(
                title = tr("最終バックアップ", "Last backup"),
                value = lastBackupAt?.let(::formatBackupTime) ?: tr("なし", "None"),
                divider = false,
            )
        }
    }
    item(key = "backup_card") {
        val visible = state is BackupUiState.Working || state is BackupUiState.BackupDone || state is BackupUiState.Failed
        var shown by remember { mutableStateOf(state) }
        if (visible) shown = state
        AnimatedVisibility(
            visible = visible,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut(),
        ) {
            BackupCard(shown, onDismiss, Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp))
        }
    }
}

@Composable
internal fun SettingsSwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    divider: Boolean = true,
) {
    Column(Modifier.fillMaxWidth().alpha(if (enabled) 1f else 0.4f)) {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 52.dp)
                .toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onCheckedChange)
                .padding(horizontal = 16.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) {
                Icon(icon, contentDescription = null, tint = EncoreColors.TextSecondary, modifier = Modifier.size(24.dp))
                Spacer(Modifier.width(16.dp))
            }
            Text(
                title,
                style = MaterialTheme.typography.bodyLarge,
                color = EncoreColors.TextPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Switch(
                checked = checked,
                onCheckedChange = null,
                enabled = enabled,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Color.White,
                    checkedTrackColor = EncoreColors.Green,
                    uncheckedThumbColor = Color.White,
                    uncheckedTrackColor = EncoreColors.SurfaceHighest,
                    uncheckedBorderColor = Color.Transparent,
                ),
            )
        }
        if (divider) {
            Box(
                Modifier
                    .padding(start = if (icon != null) 56.dp else 16.dp)
                    .fillMaxWidth()
                    .height(0.5.dp)
                    .background(EncoreColors.Hairline),
            )
        }
    }
}

@Composable
private fun BackupCard(state: BackupUiState, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(EncoreColors.Surface)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        when (state) {
            is BackupUiState.Working -> {
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                    color = EncoreColors.Green,
                    trackColor = EncoreColors.SurfaceHighest,
                    strokeCap = StrokeCap.Round,
                )
                Text(state.message, style = MaterialTheme.typography.bodyMedium, color = EncoreColors.TextPrimary)
            }
            is BackupUiState.BackupDone -> CardResult(
                icon = Icons.Rounded.CheckCircle,
                tint = EncoreColors.Green,
                message = tr("バックアップを作成しました（再生記録 ${formatNumber(state.manifest.counts.plays)}件）", "Backup created (${formatNumber(state.manifest.counts.plays)} ${plural(state.manifest.counts.plays, "play", "plays")})"),
                onDismiss = onDismiss,
            )
            is BackupUiState.Failed -> CardResult(Icons.Rounded.Error, EncoreColors.Down, state.message, onDismiss)
            else -> Unit
        }
    }
}

@Composable
private fun CardResult(icon: ImageVector, tint: Color, message: String, onDismiss: () -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(24.dp))
        Text(message, style = MaterialTheme.typography.bodyMedium, color = EncoreColors.TextPrimary, modifier = Modifier.weight(1f))
    }
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
        TextButton(onClick = onDismiss) { Text(tr("閉じる", "Close"), color = EncoreColors.Green) }
    }
}

@Composable
internal fun BackupDialogs(state: BackupUiState, onConfirmRestore: () -> Unit, onCancelRestore: () -> Unit) {
    val context = LocalContext.current
    when (state) {
        is BackupUiState.RestoreReady -> {
            val m = state.candidate.manifest
            val period = if (m.playsFrom != null && m.playsTo != null) {
                tr("（${formatShortDate(m.playsFrom)} – ${formatShortDate(m.playsTo)}）", " (${formatShortDate(m.playsFrom)} – ${formatShortDate(m.playsTo)})")
            } else {
                ""
            }
            AlertDialog(
                onDismissRequest = onCancelRestore,
                containerColor = EncoreColors.SurfaceHigh,
                icon = { Icon(Icons.Rounded.Restore, contentDescription = null, tint = EncoreColors.Green) },
                title = { Text(tr("このバックアップから復元しますか？", "Restore from this backup?"), color = EncoreColors.TextPrimary) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        DialogLine(tr("作成日時", "Created"), formatBackupTime(m.createdAtMs))
                        DialogLine(tr("再生記録", "Plays"), tr("${formatNumber(m.counts.plays)}件$period", "${formatNumber(m.counts.plays)}$period"))
                        DialogLine(tr("アプリ", "App"), m.appVersionName ?: "—")
                        if (m.spotifyClientId != null) DialogLine("Client ID", tr("含まれています", "Included"))
                        Spacer(Modifier.height(4.dp))
                        Text(
                            tr("現在のデータはすべて置き換えられ、アプリが再起動します。置き換え前のデータは端末内に退避されます。", "All current data will be replaced and the app will restart. The previous data is set aside on your device."),
                            style = MaterialTheme.typography.bodyMedium,
                            color = EncoreColors.TextSecondary,
                        )
                    }
                },
                confirmButton = { TextButton(onClick = onConfirmRestore) { Text(tr("復元", "Restore"), color = EncoreColors.Down) } },
                dismissButton = { TextButton(onClick = onCancelRestore) { Text(tr("キャンセル", "Cancel"), color = EncoreColors.Green) } },
            )
        }
        BackupUiState.Restored -> AlertDialog(
            onDismissRequest = {},
            properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false),
            containerColor = EncoreColors.SurfaceHigh,
            icon = { Icon(Icons.Rounded.RestartAlt, contentDescription = null, tint = EncoreColors.Green) },
            title = { Text(tr("復元しました", "Restore complete"), color = EncoreColors.TextPrimary) },
            text = {
                Text(
                    tr("アプリを再起動して、復元したデータを読み込みます。自動で再起動しない場合は、アプリを一度終了してから開き直してください。", "The app will restart to load the restored data. If it doesn't restart automatically, close the app and reopen it."),
                    color = EncoreColors.TextSecondary,
                )
            },
            confirmButton = {
                TextButton(onClick = { BackupManager.restartApp(context) }) { Text(tr("再起動", "Restart"), color = EncoreColors.Green) }
            },
        )
        else -> Unit
    }
}

@Composable
private fun DialogLine(label: String, value: String) {
    Row {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = EncoreColors.TextTertiary, modifier = Modifier.widthIn(min = 76.dp).padding(end = 8.dp))
        Text(value, style = MaterialTheme.typography.bodyMedium, color = EncoreColors.TextPrimary, modifier = Modifier.weight(1f))
    }
}

private val BACKUP_INFO get() =
    tr(
        "再生履歴・Spotify から取得した曲情報・カードを ZIP に保存します。Client Secret とアクセストークンは含まれません。\n\n" +
            "復元すると現在のデータは置き換えられ、アプリが再起動します。",
        "Saves your listening history, track info from Spotify, and cards to a ZIP. Your Client Secret and access tokens are not included.\n\n" +
            "Restoring replaces your current data and restarts the app.",
    )
