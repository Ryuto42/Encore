package com.ryuto.encore.ui.components

import androidx.compose.animation.AnimatedVisibility
import com.ryuto.encore.i18n.tr
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.SignalCellularAlt
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ryuto.encore.LocalAppContainer
import com.ryuto.encore.ui.theme.EncoreColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/** 通信の確認ダイアログと、モバイル通信・オフライン時の控えめなバナー。アプリ全体で1つだけ置く。 */
@Composable
fun NetworkConsentHost() {
    val container = LocalAppContainer.current
    val consent = container.networkConsent
    val gate = container.imageGate
    val scope = rememberCoroutineScope()

    val request by consent.request.collectAsStateWithLifecycle()
    request?.let { r ->
        AlertDialog(
            onDismissRequest = { consent.answer(false) },
            containerColor = EncoreColors.SurfaceHigh,
            title = { Text(tr("モバイル通信を使いますか？", "Use mobile data?"), color = EncoreColors.TextPrimary) },
            text = {
                Text(
                    tr("${r.purpose}のためにモバイルデータ通信を使います。Wi‑Fi に接続していません。", "Mobile data will be used for ${r.purpose}. You're not connected to Wi‑Fi."),
                    color = EncoreColors.TextSecondary,
                )
            },
            confirmButton = {
                TextButton(onClick = { consent.answer(true) }) { Text(tr("使う", "Use"), color = EncoreColors.Green) }
            },
            dismissButton = {
                TextButton(onClick = { consent.answer(false) }) { Text(tr("キャンセル", "Cancel"), color = EncoreColors.Green) }
            },
        )
    }

    var notice by remember { mutableStateOf<String?>(null) }
    var noticeVisible by remember { mutableStateOf(false) }
    LaunchedEffect(consent) {
        consent.notices.collectLatest {
            notice = it
            noticeVisible = true
            delay(NOTICE_MS)
            noticeVisible = false
        }
    }
    val imageBanner by gate.bannerVisible.collectAsStateWithLifecycle()
    LaunchedEffect(imageBanner) {
        if (imageBanner) {
            delay(IMAGE_BANNER_MS)
            gate.dismissBanner()
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .navigationBarsPadding()
            .padding(start = 16.dp, end = 16.dp, bottom = TabBarHeight + 8.dp),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            BannerVisibility(imageBanner) {
                Banner(
                    icon = Icons.Rounded.SignalCellularAlt,
                    text = tr("Wi‑Fi に接続していないため画像を読み込んでいません", "Images aren't loading because you're not on Wi‑Fi"),
                    actionLabel = tr("読み込む", "Load"),
                    onAction = {
                        gate.dismissBanner()
                        scope.launch { if (consent.ensureAllowed(tr("画像の読み込み", "loading images"))) gate.allowForSession() }
                    },
                    onClose = gate::dismissBanner,
                )
            }
            BannerVisibility(noticeVisible) {
                Banner(icon = Icons.Rounded.WifiOff, text = notice.orEmpty(), onClose = { noticeVisible = false })
            }
        }
    }
}

/** 画像を読み込み直す必要があるときに変わる番号。AsyncImage の key に使う。 */
@Composable
fun rememberImageEpoch(): Int {
    val epoch by LocalAppContainer.current.imageGate.epoch.collectAsState()
    return epoch
}

@Composable
private fun BannerVisibility(visible: Boolean, content: @Composable () -> Unit) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn() + slideInVertically { it / 2 },
        exit = fadeOut() + slideOutVertically { it / 2 },
    ) { content() }
}

@Composable
private fun Banner(
    icon: ImageVector,
    text: String,
    onClose: () -> Unit,
    actionLabel: String? = null,
    onAction: () -> Unit = {},
) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(EncoreColors.SurfaceHighest, RoundedCornerShape(14.dp))
            .padding(start = 14.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = EncoreColors.TextSecondary, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(10.dp))
        Text(
            text,
            style = MaterialTheme.typography.bodySmall,
            color = EncoreColors.TextPrimary,
            modifier = Modifier.weight(1f).padding(vertical = 8.dp),
        )
        if (actionLabel != null) {
            TextButton(onClick = onAction) { Text(actionLabel, color = EncoreColors.Green) }
        }
        IconButton(onClick = onClose, modifier = Modifier.size(36.dp)) {
            Icon(Icons.Rounded.Close, contentDescription = tr("閉じる", "Close"), tint = EncoreColors.TextTertiary, modifier = Modifier.size(18.dp))
        }
    }
}

private const val NOTICE_MS = 3_000L
private const val IMAGE_BANNER_MS = 10_000L
