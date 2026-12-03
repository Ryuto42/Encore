package com.ryuto.encore.ui.settings

import androidx.compose.foundation.verticalScroll
import com.ryuto.encore.i18n.plural
import com.ryuto.encore.i18n.tr
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.IconButton
import androidx.compose.material.icons.outlined.Info
import androidx.core.net.toUri
import androidx.browser.customtabs.CustomTabsIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ryuto.encore.LocalAppContainer
import com.ryuto.encore.data.backup.BackupManager
import com.ryuto.encore.data.importer.ImportPhase
import com.ryuto.encore.domain.ImportState
import com.ryuto.encore.ui.components.LargeTitleList
import com.ryuto.encore.ui.components.formatNumber
import com.ryuto.encore.ui.components.formatShortDate
import com.ryuto.encore.ui.components.maxWidthFraction
import com.ryuto.encore.ui.components.pressable
import com.ryuto.encore.ui.theme.EncoreColors

private val ZipMimeTypes = arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream")

@Composable
fun SettingsScreen(onBack: () -> Unit, onOpenMetadataStatus: () -> Unit = {}) {
    val container = LocalAppContainer.current
    val viewModel = viewModel { SettingsViewModel(container) }
    val importState by viewModel.importState.collectAsStateWithLifecycle()
    val dataInfo by viewModel.dataInfo.collectAsStateWithLifecycle()
    val spotify by viewModel.spotify.collectAsStateWithLifecycle()
    val backupState by viewModel.backupState.collectAsStateWithLifecycle()
    val lastBackupAt by viewModel.lastBackupAt.collectAsStateWithLifecycle()
    val includeClientId by viewModel.includeClientId.collectAsStateWithLifecycle()
    val deleting by viewModel.deleting.collectAsStateWithLifecycle()
    val verifying by viewModel.verifying.collectAsStateWithLifecycle()
    val credentialNotice by viewModel.credentialNotice.collectAsStateWithLifecycle()
    val importing = importState is ImportState.Running
    val busy = importing || backupState.busy || deleting

    val folderLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) viewModel.importFolder(uri)
    }
    val zipLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.importZip(uri)
    }
    val backupLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) viewModel.backup(uri)
    }
    val restoreLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.inspectRestore(uri)
    }

    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    var lastVisibleState by remember { mutableStateOf(importState) }
    if (importState !is ImportState.Idle) lastVisibleState = importState

    val context = LocalContext.current
    val versionName = remember {
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "—"
    }

    LargeTitleList(title = tr("設定", "Settings"), onBack = onBack, bottomPadding = 0.dp) {
        item(key = "history_header") { SectionHeader(tr("再生履歴", "Listening history"), info = HISTORY_INFO) }
        item(key = "history_group") {
            SettingsGroup {
                SettingsRow(
                    title = tr("Spotify で履歴を申請する", "Request history from Spotify"),
                    icon = Icons.AutoMirrored.Rounded.OpenInNew,
                    iconTint = EncoreColors.Green,
                    onClick = { CustomTabsIntent.Builder().build().launchUrl(context, PRIVACY_URL.toUri()) },
                )
                SettingsRow(
                    title = tr("フォルダから読み込む", "Import from folder"),
                    icon = Icons.Rounded.FolderOpen,
                    iconTint = EncoreColors.Green,
                    enabled = !busy,
                    onClick = { folderLauncher.launch(null) },
                )
                SettingsRow(
                    title = tr("ZIP から読み込む", "Import from ZIP"),
                    icon = Icons.Rounded.FolderZip,
                    iconTint = EncoreColors.Green,
                    enabled = !busy,
                    divider = false,
                    onClick = { zipLauncher.launch(ZipMimeTypes) },
                )
            }
        }

        item(key = "import_card") {
            AnimatedVisibility(
                visible = importState !is ImportState.Idle,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut(),
            ) {
                ImportCard(
                    state = lastVisibleState,
                    onDismiss = viewModel::dismissResult,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp),
                )
            }
        }

        item(key = "data_header") { SectionHeader(tr("保存データ", "Stored data")) }
        item(key = "data_group") {
            val info = dataInfo
            val period = if (info?.firstTs != null && info.lastTs != null) {
                "${formatShortDate(info.firstTs)} – ${formatShortDate(info.lastTs)}"
            } else {
                "—"
            }
            SettingsGroup {
                SettingsRow(title = tr("再生記録", "Plays"), value = info?.let { formatNumber(it.count) + tr("件", " plays") } ?: "—")
                SettingsRow(title = tr("期間", "Period"), value = period)
                SettingsRow(
                    title = if (deleting) tr("削除中…", "Deleting…") else tr("すべてのデータを削除", "Delete all data"),
                    titleColor = EncoreColors.Down,
                    enabled = !busy,
                    divider = false,
                    onClick = { confirmDelete = true },
                )
            }
        }

        backupSection(
            state = backupState,
            lastBackupAt = lastBackupAt,
            includeClientId = includeClientId,
            enabled = !importing && !deleting,
            onBackup = { backupLauncher.launch(BackupManager.fileName()) },
            onRestore = { restoreLauncher.launch(ZipMimeTypes) },
            onIncludeClientId = viewModel::setIncludeClientId,
            onDismiss = viewModel::dismissBackup,
        )

        spotifySection(
            state = spotify,
            verifying = verifying,
            notice = credentialNotice,
            onSaveClientId = viewModel::saveClientId,
            onSaveClientSecret = viewModel::saveClientSecret,
            onOpenMetadataStatus = onOpenMetadataStatus,
        )

        item(key = "info_header") { SectionHeader(tr("情報", "About"), info = ABOUT_INFO) }
        item(key = "info_group") {
            SettingsGroup {
                SettingsRow(title = tr("バージョン", "Version"), value = versionName)
                SettingsRow(title = tr("制作者", "Created by"), value = "Ryuto42")
                SettingsRow(
                    title = tr("ソースコード", "Source code"),
                    value = "GitHub",
                    onClick = { CustomTabsIntent.Builder().build().launchUrl(context, SOURCE_URL.toUri()) },
                )
                SettingsRow(title = tr("ライセンス", "License"), value = "MIT License", divider = false)
            }
        }
    }

    BackupDialogs(
        state = backupState,
        onConfirmRestore = viewModel::confirmRestore,
        onCancelRestore = viewModel::cancelRestore,
    )

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            containerColor = EncoreColors.SurfaceHigh,
            icon = { Icon(Icons.Rounded.Delete, contentDescription = null, tint = EncoreColors.Down) },
            title = { Text(tr("すべてのデータを削除しますか？", "Delete all data?"), color = EncoreColors.TextPrimary) },
            text = {
                Text(
                    tr("読み込んだ再生履歴とヒストリーのカードがすべて削除されます。この操作は取り消せません（元のファイルや Spotify の設定は残ります）。", "All imported listening history and History cards will be deleted. This can't be undone (your original files and Spotify settings are kept)."),
                    color = EncoreColors.TextSecondary,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    viewModel.deleteAll()
                }) { Text(tr("削除", "Delete"), color = EncoreColors.Down) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text(tr("キャンセル", "Cancel"), color = EncoreColors.Green) }
            },
        )
    }
}

@Composable
internal fun SectionHeader(text: String, info: String? = null) {
    var showInfo by rememberSaveable { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 30.dp)
            .padding(start = 32.dp, end = 20.dp, top = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            color = EncoreColors.TextTertiary,
            modifier = Modifier.weight(1f).padding(vertical = 6.dp),
        )
        if (info != null) {
            IconButton(onClick = { showInfo = true }, modifier = Modifier.size(36.dp)) {
                Icon(
                    Icons.Outlined.Info,
                    contentDescription = tr("${text}の説明", "About $text"),
                    tint = EncoreColors.TextSecondary,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
    if (info != null && showInfo) {
        AlertDialog(
            onDismissRequest = { showInfo = false },
            containerColor = EncoreColors.SurfaceHigh,
            title = { Text(text, color = EncoreColors.TextPrimary) },
            text = {
                Text(
                    info,
                    color = EncoreColors.TextSecondary,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                )
            },
            confirmButton = {
                TextButton(onClick = { showInfo = false }) { Text(tr("閉じる", "Close"), color = EncoreColors.Green) }
            },
        )
    }
}

@Composable
internal fun SettingsGroup(content: @Composable () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(EncoreColors.Surface),
    ) { content() }
}

@Composable
internal fun SettingsRow(
    title: String,
    modifier: Modifier = Modifier,
    value: String? = null,
    valueColor: Color = EncoreColors.TextSecondary,
    icon: ImageVector? = null,
    iconTint: Color = EncoreColors.TextSecondary,
    titleColor: Color = EncoreColors.TextPrimary,
    enabled: Boolean = true,
    divider: Boolean = true,
    onClick: (() -> Unit)? = null,
) {
    val inset = if (icon != null) 56.dp else 16.dp
    Column(modifier.fillMaxWidth().alpha(if (enabled) 1f else 0.4f)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 52.dp)
                .then(if (onClick != null) Modifier.pressable(onClick = onClick, enabled = enabled, role = Role.Button) else Modifier)
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) {
                Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(24.dp))
                Spacer(Modifier.width(16.dp))
            }
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = titleColor,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (value != null) {
                Spacer(Modifier.width(12.dp))
                Text(
                    text = value,
                    style = MaterialTheme.typography.bodyLarge,
                    color = valueColor,
                    textAlign = TextAlign.End,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.maxWidthFraction(0.6f),
                )
            }
        }
        if (divider) {
            Box(
                Modifier
                    .padding(start = inset)
                    .fillMaxWidth()
                    .height(0.5.dp)
                    .background(EncoreColors.Hairline),
            )
        }
    }
}

@Composable
private fun ImportCard(state: ImportState, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(EncoreColors.Surface)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        when (state) {
            is ImportState.Running -> {
                val progress = state.progress
                val barModifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp))
                if (progress == null) {
                    LinearProgressIndicator(
                        modifier = barModifier,
                        color = EncoreColors.Green,
                        trackColor = EncoreColors.SurfaceHighest,
                        strokeCap = StrokeCap.Round,
                    )
                } else {
                    LinearProgressIndicator(
                        progress = { progress.fraction },
                        modifier = barModifier,
                        color = EncoreColors.Green,
                        trackColor = EncoreColors.SurfaceHighest,
                        strokeCap = StrokeCap.Round,
                        gapSize = 0.dp,
                        drawStopIndicator = {},
                    )
                }
                val label = if (progress?.phase == ImportPhase.CHECKING) tr("ファイルを確認中…", "Checking files…") else tr("読み込み中…", "Importing…")
                Text(
                    text = listOfNotNull(label, progress?.currentFile).joinToString(" "),
                    style = MaterialTheme.typography.bodyMedium,
                    color = EncoreColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (progress != null && progress.phase == ImportPhase.IMPORTING) {
                    val skipped = if (progress.filesSkipped > 0) tr(" · ${progress.filesSkipped}ファイルをスキップ", " · ${progress.filesSkipped} ${plural(progress.filesSkipped, "file", "files")} skipped") else ""
                    Text(
                        text = tr("${formatNumber(progress.rowsRead)}件 読み込み / ${formatNumber(progress.rowsInserted)}件 追加$skipped", "${formatNumber(progress.rowsRead)} read / ${formatNumber(progress.rowsInserted)} added$skipped"),
                        style = MaterialTheme.typography.bodySmall,
                        color = EncoreColors.TextSecondary,
                    )
                }
            }

            is ImportState.Done -> {
                val result = state.result
                val message = if (result.rowsInserted == 0 && result.filesSkipped == result.files) {
                    tr("新しい再生はありませんでした（${result.files}ファイルはすべて取り込み済みのためスキップ）", "No new plays. All ${result.files} ${plural(result.files, "file was", "files were")} skipped because ${plural(result.files, "it was", "they were")} already imported.")
                } else {
                    tr("新規 ${formatNumber(result.rowsInserted)}件を追加" +
                        "（既存 ${formatNumber(result.rowsExisting)}件・スキップしたファイル ${result.filesSkipped}個）",
                        "Added ${formatNumber(result.rowsInserted)} new ${plural(result.rowsInserted, "play", "plays")} " +
                        "(${formatNumber(result.rowsExisting)} existing, ${result.filesSkipped} ${plural(result.filesSkipped, "file", "files")} skipped)")
                }
                val from = result.insertedFrom
                val to = result.insertedTo
                ResultRow(
                    icon = Icons.Rounded.CheckCircle,
                    tint = EncoreColors.Green,
                    message = message,
                    detail = if (from != null && to != null) tr("追加された期間：${formatShortDate(from)} 〜 ${formatShortDate(to)}", "Added range: ${formatShortDate(from)} – ${formatShortDate(to)}") else null,
                    onDismiss = onDismiss,
                )
            }

            is ImportState.Failed -> ResultRow(
                icon = Icons.Rounded.Error,
                tint = EncoreColors.Down,
                message = state.message,
                onDismiss = onDismiss,
            )

            ImportState.Idle -> Unit
        }
    }
}

@Composable
private fun ResultRow(icon: ImageVector, tint: Color, message: String, onDismiss: () -> Unit, detail: String? = null) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(24.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = EncoreColors.TextPrimary,
            )
            if (detail != null) {
                Text(detail, style = MaterialTheme.typography.bodySmall, color = EncoreColors.TextSecondary)
            }
        }
    }
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
        TextButton(onClick = onDismiss) { Text(tr("閉じる", "Close"), color = EncoreColors.Green) }
    }
}

private const val PRIVACY_URL = "https://www.spotify.com/jp/account/privacy/"
private const val SOURCE_URL = "https://github.com/Ryuto42/Encore"

private val HISTORY_INFO get() =
    tr(
        "Spotify のプライバシー設定で「拡張ストリーミング履歴」を申請すると、数日〜数週間で ZIP がメールで届きます。\n\n" +
            "その ZIP か、展開したフォルダ（Streaming_History_*.json を含むもの）を選んでください。\n\n" +
            "新しいエクスポートを読み込むと、前回と同じファイルは読み飛ばし、増えた再生だけを追加します。",
        "Request \"Extended streaming history\" in your Spotify privacy settings and a ZIP arrives by email within a few days to a few weeks.\n\n" +
            "Choose that ZIP or the extracted folder (the one containing Streaming_History_*.json).\n\n" +
            "When you import a newer export, files you've already imported are skipped and only new plays are added.",
    )

private val ABOUT_INFO get() =
    tr(
        "Encore は Spotify の公式アプリではなく、Spotify AB とは関係ありません。Spotify は Spotify AB の商標です。\n\n" +
            "再生履歴やカードはこの端末の中だけに保存され、開発者のサーバーには送られません。",
        "Encore is not an official Spotify app and is not affiliated with Spotify AB. Spotify is a trademark of Spotify AB.\n\n" +
            "Your listening history and cards are stored only on this device and are never sent to the developer's servers.",
    )
