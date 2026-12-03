package com.ryuto.encore.ui.settings

import androidx.browser.customtabs.CustomTabsIntent
import com.ryuto.encore.i18n.tr
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import com.ryuto.encore.data.spotify.MetadataWorkState
import com.ryuto.encore.data.spotify.SpotifyConfig
import com.ryuto.encore.ui.theme.EncoreColors

private val CredentialPattern = Regex("^[0-9a-fA-F]{32}$")

private val SETUP_GUIDE get() = tr(
    "1. Spotify for Developers の Dashboard でアプリを作成します（アプリのオーナーには Spotify Premium が必要です）。\n\n" +
        "2. 使う API で「Web API」を選びます。Redirect URIs は必須項目ですが、このアプリでは使わないので http://127.0.0.1:8888/callback などで構いません。\n\n" +
        "3. Basic Information の Client ID と Client Secret を貼り付けます。Spotify へのログインは不要です。\n\n" +
        "Client Secret はこの端末の中だけに暗号化して保存され、バックアップにも含まれません。通信は Wi‑Fi のときだけ自動で行い、モバイル通信では毎回確認します。",
    "1. Create an app in the Spotify for Developers Dashboard (the app owner needs Spotify Premium).\n\n" +
        "2. Select \"Web API\" for the API you plan to use. Redirect URIs are required but not used by this app, so something like http://127.0.0.1:8888/callback is fine.\n\n" +
        "3. Paste the Client ID and Client Secret from Basic Information. You don't need to log in to Spotify.\n\n" +
        "Your Client Secret is encrypted and stored only on this device, and is not included in backups. Requests run automatically only on Wi‑Fi; on mobile data you're asked every time.",
)

private val METADATA_NOTE get() = tr(
    "曲のジャケットとアーティスト写真を、Wi‑Fi につながっているときにバックグラウンドで取得します。よく聴いたものと最近よく聴いているものから順に取り、止まっても続きから再開します。\n\n" +
        "アーティスト写真は Spotify API を優先し、制限中は Spotify の公開ページから公式の写真を取ります。それでも取れないときは Deezer の写真でつなぎ、制限が解けたら Spotify の写真に差し替えます。\n\n" +
        "曲のジャケットは Spotify oEmbed と iTunes から取ります。各詳細画面の更新ボタンでは Spotify API から取り直します。",
    "Album art and artist photos are fetched in the background while you're on Wi‑Fi, starting with your most-played and recently played items, and resuming where they left off if interrupted.\n\n" +
        "Artist photos prefer the Spotify API; while it's rate-limited, official photos are taken from Spotify's public pages. If those fail, a Deezer photo is used as a stopgap and replaced with the Spotify photo once the limit lifts.\n\n" +
        "Album art comes from Spotify oEmbed and iTunes. The refresh button on each detail screen re-fetches from the Spotify API.",
)

internal fun LazyListScope.spotifySection(
    state: SpotifyUiState,
    verifying: Boolean,
    notice: CredentialNotice?,
    onSaveClientId: (String) -> Unit,
    onSaveClientSecret: (String) -> Unit,
    onOpenMetadataStatus: () -> Unit,
) {
    item(key = "api_header") { SectionHeader("Spotify API", info = SETUP_GUIDE) }
    item(key = "api_setup_group") {
        val context = LocalContext.current
        var editing by rememberSaveable { mutableStateOf<Credential?>(null) }
        SettingsGroup {
            SettingsRow(
                title = "Client ID",
                value = when {
                    verifying -> tr("確認中…", "Verifying…")
                    state.clientId.isNullOrBlank() -> tr("未設定", "Not set")
                    else -> maskClientId(state.clientId)
                },
                icon = Icons.Rounded.Key,
                iconTint = EncoreColors.Green,
                enabled = !verifying,
                onClick = { editing = Credential.ID },
            )
            SettingsRow(
                title = "Client Secret",
                value = when {
                    verifying -> tr("確認中…", "Verifying…")
                    state.clientSecretSet -> tr("登録済み", "Saved")
                    else -> tr("未設定", "Not set")
                },
                icon = Icons.Rounded.Lock,
                iconTint = EncoreColors.Green,
                enabled = !verifying,
                onClick = { editing = Credential.SECRET },
            )
            SettingsRow(
                title = tr("Developer Dashboard を開く", "Open Developer Dashboard"),
                icon = Icons.AutoMirrored.Rounded.OpenInNew,
                divider = false,
                onClick = { CustomTabsIntent.Builder().build().launchUrl(context, SpotifyConfig.DASHBOARD_URL.toUri()) },
            )
        }
        notice?.let {
            Text(
                text = it.message,
                style = MaterialTheme.typography.bodySmall,
                color = if (it.error) EncoreColors.Down else EncoreColors.Green,
                modifier = Modifier.fillMaxWidth().padding(start = 32.dp, end = 32.dp, top = 8.dp),
            )
        }
        editing?.let { credential ->
            CredentialDialog(
                credential = credential,
                initial = if (credential == Credential.ID) state.clientId.orEmpty() else "",
                canDelete = credential == Credential.SECRET && state.clientSecretSet,
                onDismiss = { editing = null },
                onSave = { value ->
                    editing = null
                    if (credential == Credential.ID) onSaveClientId(value) else onSaveClientSecret(value)
                },
            )
        }
    }

    item(key = "meta_header") { SectionHeader(tr("メタデータ", "Metadata"), info = METADATA_NOTE) }
    item(key = "meta_group") {
        SettingsGroup {
            SettingsRow(
                title = tr("画像の取得状況", "Image fetch status"),
                value = metadataSummary(state),
                valueColor = if (state.apiBlockedUntil != null) EncoreColors.Down else EncoreColors.TextSecondary,
                divider = false,
                onClick = onOpenMetadataStatus,
            )
        }
    }
}

private enum class Credential(val title: String, val guide: String) {
    ID("Client ID", tr("Developer Dashboard のアプリ設定（Basic Information）に表示される Client ID を貼り付けてください。", "Paste the Client ID shown in your app settings (Basic Information) on the Developer Dashboard.")),
    SECRET(
        "Client Secret",
        tr("Basic Information の「View client secret」で表示される値を貼り付けてください。この端末の中だけに暗号化して保存され、保存後は表示されません。", "Paste the value shown by \"View client secret\" in Basic Information. It is encrypted and stored only on this device, and is not shown again after saving."),
    ),
}

@Composable
private fun CredentialDialog(
    credential: Credential,
    initial: String,
    canDelete: Boolean,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    val secret = credential == Credential.SECRET
    var text by rememberSaveable { mutableStateOf(initial) }
    var revealed by rememberSaveable { mutableStateOf(false) }
    val trimmed = text.trim()
    val looksInvalid = trimmed.isNotEmpty() && !CredentialPattern.matches(trimmed)
    val canSave = trimmed.isNotEmpty() && !looksInvalid
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = EncoreColors.SurfaceHigh,
        title = { Text(credential.title, color = EncoreColors.TextPrimary) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    credential.guide,
                    style = MaterialTheme.typography.bodyMedium,
                    color = EncoreColors.TextSecondary,
                )
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    singleLine = true,
                    isError = looksInvalid,
                    placeholder = if (secret && canDelete) {
                        { Text(tr("登録済み（新しい値で上書き）", "Saved (overwrite with a new value)"), maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    } else {
                        null
                    },
                    supportingText = if (looksInvalid) {
                        { Text(tr("${credential.title} は 0〜9・a〜f の32文字です", "${credential.title} must be 32 characters (0–9, a–f)")) }
                    } else {
                        null
                    },
                    visualTransformation = if (secret && !revealed) PasswordVisualTransformation() else VisualTransformation.None,
                    trailingIcon = if (secret) {
                        {
                            IconButton(onClick = { revealed = !revealed }) {
                                Icon(
                                    if (revealed) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                    contentDescription = if (revealed) tr("入力内容を隠す", "Hide input") else tr("入力内容を表示", "Show input"),
                                    tint = EncoreColors.TextSecondary,
                                )
                            }
                        }
                    } else {
                        null
                    },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = if (secret) KeyboardType.Password else KeyboardType.Ascii,
                        autoCorrectEnabled = false,
                        imeAction = ImeAction.Done,
                    ),
                    keyboardActions = KeyboardActions(onDone = { if (canSave) onSave(trimmed) }),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = EncoreColors.Green,
                        cursorColor = EncoreColors.Green,
                        focusedTextColor = EncoreColors.TextPrimary,
                        unfocusedTextColor = EncoreColors.TextPrimary,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(trimmed) }, enabled = canSave) {
                Text(tr("保存", "Save"), color = if (canSave) EncoreColors.Green else EncoreColors.TextTertiary)
            }
        },
        dismissButton = {
            if (canDelete) {
                TextButton(onClick = { onSave("") }) { Text(tr("削除", "Delete"), color = EncoreColors.Down) }
            }
            TextButton(onClick = onDismiss) { Text(tr("キャンセル", "Cancel"), color = EncoreColors.Green) }
        },
    )
}

private fun maskClientId(id: String): String = if (id.length <= 10) id else "${id.take(4)}…${id.takeLast(4)}"

private fun metadataSummary(state: SpotifyUiState): String {
    val tracks = state.tracks
    val artists = state.artists
    val total = (tracks?.total ?: 0) + (artists?.total ?: 0)
    val done = (tracks?.done ?: 0) + (artists?.done ?: 0)
    val percent = if (total > 0) "${(done * 100L / total).coerceAtMost(100)}%" else "—"
    return when {
        state.apiBlockedUntil != null -> tr("Spotify 制限中・$percent", "Spotify limited · $percent")
        state.work is MetadataWorkState.Running -> tr("取得中・$percent", "Fetching · $percent")
        else -> percent
    }
}
