package com.ryuto.encore.ui.history

import com.ryuto.encore.i18n.tr
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.core.RepeatMode
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.automirrored.rounded.Notes
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ryuto.encore.LocalAppContainer
import com.ryuto.encore.ai.AiState
import com.ryuto.encore.domain.detail.DetailTarget
import com.ryuto.encore.ui.components.AccountButton
import com.ryuto.encore.ui.components.EmptyState
import com.ryuto.encore.ui.components.LargeTitleList
import com.ryuto.encore.ui.components.SegmentedControl
import com.ryuto.encore.ui.components.TabBarHeight
import com.ryuto.encore.ui.components.pressable
import com.ryuto.encore.ui.components.reveal
import com.ryuto.encore.ui.theme.EncoreColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen(
    onOpenSettings: () -> Unit,
    onOpenDetail: (DetailTarget, String?) -> Unit = { _, _ -> },
) {
    val container = LocalAppContainer.current
    val vm: HistoryViewModel = viewModel { HistoryViewModel(container) }
    val tab by vm.tab.collectAsStateWithLifecycle()
    val cards by vm.cards.collectAsStateWithLifecycle()
    val images by vm.images.collectAsStateWithLifecycle()
    val playCount by vm.playCount.collectAsStateWithLifecycle()
    val aiState by vm.aiState.collectAsStateWithLifecycle()
    val generating by vm.generating.collectAsStateWithLifecycle()
    val refreshing by vm.refreshing.collectAsStateWithLifecycle()
    val notice by vm.notice.collectAsStateWithLifecycle()

    val listState = rememberLazyListState()
    // 小さなタイトルバーが出ている間はチップを短くして、中央のタイトルと重ならないようにする
    val titleThreshold = with(LocalDensity.current) { 36.dp.toPx() }
    val titleCollapsed by remember {
        derivedStateOf { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > titleThreshold }
    }
    val scope = rememberCoroutineScope()
    val pullState = rememberPullToRefreshState()
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    var sheetCardId by rememberSaveable { mutableStateOf<String?>(null) }
    // 横向きやタブレットでは小さいカードを並べる数を増やす
    val gridColumns = with(LocalDensity.current) { (LocalWindowInfo.current.containerSize.width.toDp() / 180.dp).toInt() }.coerceIn(2, 4)
    val placement = remember { spring<IntOffset>(dampingRatio = 0.78f, stiffness = Spring.StiffnessMediumLow, visibilityThreshold = IntOffset.VisibilityThreshold) }

    Box(Modifier.fillMaxSize()) {
        PullToRefreshBox(
            isRefreshing = refreshing,
            onRefresh = vm::refresh,
            state = pullState,
            modifier = Modifier.fillMaxSize(),
            indicator = {
                PullToRefreshDefaults.Indicator(
                    state = pullState,
                    isRefreshing = refreshing,
                    containerColor = EncoreColors.SurfaceHigh,
                    color = EncoreColors.Green,
                    modifier = Modifier.align(Alignment.TopCenter).padding(top = statusTop + 44.dp),
                )
            },
        ) {
            LargeTitleList(
                title = tr("ヒストリー", "History"),
                state = listState,
                actions = {
                    EngineChip(aiState, showLabel = !titleCollapsed, onDownload = vm::downloadAiModel)
                    AccountButton(onOpenSettings)
                },
            ) {
                item(key = "segment") {
                    SegmentedControl(
                        items = HistoryTab.entries.map { it.label },
                        selectedIndex = tab.ordinal,
                        onSelect = { vm.select(HistoryTab.entries[it]) },
                        modifier = Modifier.padding(horizontal = 16.dp).padding(bottom = 8.dp),
                    )
                }
                item(key = "status") {
                    AnimatedVisibility(
                        visible = (generating || refreshing) && !cards.isNullOrEmpty(),
                        enter = fadeIn() + expandVertically(),
                        exit = fadeOut() + shrinkVertically(),
                    ) {
                        GeneratingRow()
                    }
                }

                val list = cards
                when {
                    list == null -> items(3, key = { "skeleton$it" }) { SkeletonCard(it) }
                    list.isEmpty() && tab == HistoryTab.SAVED -> item(key = "empty-saved") {
                        EmptyState(
                            icon = Icons.Rounded.BookmarkBorder,
                            title = tr("保存したカードはありません", "No saved cards yet"),
                            message = tr("カードを左へスワイプするか、長押し・「…」のメニューから保存すると、ここにまとまります。", "Swipe a card left, or save it from the long-press or “…” menu, and it'll show up here."),
                        )
                    }
                    list.isEmpty() && playCount == 0 -> item(key = "empty-data") {
                        EmptyState(
                            icon = Icons.Rounded.LibraryMusic,
                            title = tr("履歴がまだありません", "No history yet"),
                            message = tr("Spotify の拡張ストリーミング履歴を読み込むと、あなたの音楽の歴史がカードになって届きます。", "Import your Spotify Extended Streaming History and your music story will turn into cards."),
                            actionLabel = tr("履歴を読み込む", "Import History"),
                            onAction = onOpenSettings,
                        )
                    }
                    list.isEmpty() && (generating || refreshing || playCount == null) -> {
                        item(key = "generating-first") { GeneratingRow() }
                        items(2, key = { "skeleton$it" }) { SkeletonCard(it) }
                    }
                    list.isEmpty() -> item(key = "empty-feed") {
                        EmptyState(
                            icon = Icons.Rounded.History,
                            title = tr("カードはまだありません", "No cards yet"),
                            message = tr("これまでの再生履歴から、記念日や記録をカードにします。", "We'll turn your listening history into cards about anniversaries, records, and more."),
                            actionLabel = tr("カードを作る", "Create Cards"),
                            onAction = vm::refresh,
                        )
                    }
                    tab == HistoryTab.SAVED -> items(list.chunked(gridColumns), key = { row -> "saved-row:" + row.first().id }) { row ->
                        Row(
                            Modifier
                                .animateItem(fadeInSpec = null, placementSpec = placement)
                                .padding(horizontal = 16.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            row.forEach { card ->
                                SavedMiniCard(
                                    card = card,
                                    images = images,
                                    onClick = { sheetCardId = card.id },
                                    modifier = Modifier.weight(1f).reveal(vm.revealed, "mini:" + card.id),
                                )
                            }
                            repeat(gridColumns - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                    else -> itemsIndexed(list, key = { _, card -> card.id }, contentType = { _, card -> card.type.layout }) { index, card ->
                        val pin = {
                            vm.togglePin(card)
                            if (!card.entity.pinned) scope.launch { listState.animateScrollToItem(0) }
                        }
                        SwipeActionsBox(
                            pinned = card.entity.pinned,
                            saved = card.entity.saved,
                            onSwipeRight = { pin() },
                            onSwipeLeft = { vm.toggleSave(card) },
                            modifier = Modifier
                                .animateItem(fadeInSpec = null, placementSpec = placement)
                                .reveal(vm.revealed, card.id, delayMillis = if (index < 8) index * 70 else 0)
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                        ) {
                            InsightCardView(
                                card = card,
                                images = images,
                                onOpenDetail = onOpenDetail,
                                actions = CardActions(
                                    onPin = { pin() },
                                    onSave = { vm.toggleSave(card) },
                                    onDismiss = { vm.dismiss(card) },
                                ),
                            )
                        }
                    }
                }
            }
        }

        cards?.firstOrNull { it.id == sheetCardId }?.let { card ->
            CardDetailSheet(
                card = card,
                images = images,
                actions = CardActions(
                    onPin = { vm.togglePin(card) },
                    onSave = {
                        vm.toggleSave(card)
                        sheetCardId = null
                    },
                    onDismiss = {
                        vm.dismiss(card)
                        sheetCardId = null
                    },
                ),
                onOpenDetail = onOpenDetail,
                onDismiss = { sheetCardId = null },
            )
        }

        NoticeHud(notice, onUndo = vm::undo, onTimeout = vm::clearNotice, modifier = Modifier.align(Alignment.BottomCenter))
    }
}

@Composable
private fun EngineChip(state: AiState, showLabel: Boolean, onDownload: () -> Unit) {
    val (label, ai) = when (state) {
        AiState.Ready -> "Gemini Nano" to true
        is AiState.Downloading -> (if (state.total > 0) "Gemini Nano ${state.downloaded * 100 / state.total}%" else tr("Gemini Nano 準備中", "Preparing Gemini Nano")) to true
        AiState.WaitingForWifi -> tr("Gemini Nano を取得", "Get Gemini Nano") to true
        else -> tr("テンプレート", "Template") to false
    }
    Row(
        Modifier
            .padding(end = 4.dp)
            .semantics(mergeDescendants = true) { contentDescription = label }
            .clip(CircleShape)
            .clickable(enabled = state == AiState.WaitingForWifi, role = Role.Button, onClick = onDownload)
            .heightIn(min = 28.dp)
            .background(if (state == AiState.Ready) EncoreColors.Green.copy(alpha = 0.16f) else EncoreColors.SurfaceHigh, CircleShape)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            if (ai) Icons.Rounded.AutoAwesome else Icons.AutoMirrored.Rounded.Notes,
            contentDescription = null,
            tint = if (state == AiState.Ready) EncoreColors.Green else EncoreColors.TextSecondary,
            modifier = Modifier.size(13.dp),
        )
        AnimatedVisibility(visible = showLabel, enter = fadeIn() + expandHorizontally(), exit = fadeOut() + shrinkHorizontally()) {
            Text(
                label,
                style = MaterialTheme.typography.labelSmall,
                color = if (state == AiState.Ready) EncoreColors.Green else EncoreColors.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 4.dp).widthIn(max = 120.dp),
            )
        }
    }
}

@Composable
private fun GeneratingRow() {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CircularProgressIndicator(Modifier.size(14.dp), color = EncoreColors.Green, strokeWidth = 2.dp)
        Spacer(Modifier.width(10.dp))
        Text(tr("新しいカードを作成中…", "Creating new cards…"), style = MaterialTheme.typography.labelMedium, color = EncoreColors.TextSecondary)
    }
}

@Composable
private fun SkeletonCard(index: Int) {
    val transition = rememberInfiniteTransition(label = "skeleton")
    val alpha by transition.animateFloat(
        initialValue = 0.45f,
        targetValue = 0.9f,
        animationSpec = infiniteRepeatable(tween(900, delayMillis = index * 120), RepeatMode.Reverse),
        label = "skeletonAlpha",
    )
    Column(
        Modifier
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .fillMaxWidth()
            .graphicsLayer { this.alpha = alpha }
            .clip(RoundedCornerShape(24.dp))
            .background(EncoreColors.SurfaceHigh)
            .padding(20.dp),
    ) {
        Bar(0.3f, 12.dp)
        Spacer(Modifier.height(18.dp))
        Bar(0.55f, 56.dp)
        Spacer(Modifier.height(14.dp))
        Bar(0.4f, 14.dp)
        Spacer(Modifier.height(28.dp))
        Bar(0.7f, 20.dp)
        Spacer(Modifier.height(8.dp))
        Bar(0.95f, 14.dp)
        Spacer(Modifier.height(6.dp))
        Bar(0.8f, 14.dp)
    }
}

@Composable
private fun Bar(fraction: Float, height: Dp) {
    Box(
        Modifier
            .fillMaxWidth(fraction)
            .height(height)
            .clip(RoundedCornerShape(6.dp))
            .background(EncoreColors.SurfaceHighest),
    )
}

@Composable
private fun NoticeHud(notice: Notice?, onUndo: (Notice) -> Unit, onTimeout: (Notice) -> Unit, modifier: Modifier = Modifier) {
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    LaunchedEffect(notice) {
        if (notice != null) {
            delay(if (notice.undoCardId != null) 4_000 else 2_200)
            onTimeout(notice)
        }
    }
    var last by remember { mutableStateOf<Notice?>(null) }
    if (notice != null) last = notice
    AnimatedVisibility(
        visible = notice != null,
        enter = fadeIn() + scaleIn(initialScale = 0.9f),
        exit = fadeOut() + scaleOut(targetScale = 0.9f),
        modifier = modifier.padding(start = 16.dp, end = 16.dp, bottom = TabBarHeight + navBottom + 16.dp),
    ) {
        val shown = last ?: return@AnimatedVisibility
        Row(
            Modifier
                .clip(CircleShape)
                .background(EncoreColors.SurfaceHighest.copy(alpha = 0.97f))
                .heightIn(min = 44.dp)
                .padding(start = 18.dp, end = if (shown.undoCardId != null) 6.dp else 18.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(shown.message, style = MaterialTheme.typography.labelLarge, color = EncoreColors.TextPrimary, modifier = Modifier.weight(1f, fill = false))
            if (shown.undoCardId != null) {
                Box(
                    Modifier
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.08f))
                        .pressable(onClick = { onUndo(shown) }, role = Role.Button)
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                ) {
                    Text(tr("元に戻す", "Undo"), style = MaterialTheme.typography.labelLarge, color = EncoreColors.Green)
                }
            }
        }
    }
}

