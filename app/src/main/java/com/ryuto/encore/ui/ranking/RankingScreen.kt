package com.ryuto.encore.ui.ranking

import androidx.compose.animation.AnimatedContent
import com.ryuto.encore.i18n.tr
import com.ryuto.encore.i18n.plural
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ryuto.encore.LocalAppContainer
import com.ryuto.encore.data.db.PeriodSummary
import com.ryuto.encore.data.db.RankRow
import com.ryuto.encore.domain.DataTime
import com.ryuto.encore.domain.PeriodKind
import com.ryuto.encore.domain.PeriodSlot
import com.ryuto.encore.domain.RankChange
import com.ryuto.encore.domain.RankedItem
import com.ryuto.encore.domain.RankingCategory
import com.ryuto.encore.domain.RankingMetric
import com.ryuto.encore.domain.TimeRange
import com.ryuto.encore.domain.detail.DetailTarget
import com.ryuto.encore.ui.components.AccountButton
import com.ryuto.encore.ui.components.Artwork
import com.ryuto.encore.ui.components.ArtworkStyle
import com.ryuto.encore.ui.components.EmptyState
import com.ryuto.encore.ui.components.EncoreMotion
import com.ryuto.encore.ui.components.LargeTitleList
import com.ryuto.encore.ui.components.SegmentedControl
import com.ryuto.encore.ui.components.formatCount
import com.ryuto.encore.ui.components.formatDuration
import com.ryuto.encore.ui.components.formatNumber
import com.ryuto.encore.ui.components.formatShortDate
import com.ryuto.encore.ui.components.pressable
import com.ryuto.encore.ui.components.seedColors
import com.ryuto.encore.ui.theme.EncoreColors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneOffset
import kotlin.math.abs

@Composable
fun RankingScreen(
    onOpenSettings: () -> Unit,
    onOpenDetail: (DetailTarget, String?) -> Unit = { _, _ -> },
) {
    val container = LocalAppContainer.current
    val vm: RankingViewModel = viewModel { RankingViewModel(container.statsRepository) }
    val state by vm.state.collectAsStateWithLifecycle()
    val filters = state.filters
    var showRangePicker by rememberSaveable { mutableStateOf(false) }
    // 引っ張って切り替えたときは上から、ボタンのときは選んだ向きから新しい内容を入れる
    var enterFromTop by remember { mutableStateOf(false) }
    val nextCategory = RankingCategory.entries[(filters.category.ordinal + 1) % RankingCategory.entries.size]
    val pull = rememberCategoryPull(onRelease = {
        enterFromTop = true
        vm.selectCategory(nextCategory)
    })

    Box(Modifier.fillMaxSize().nestedScroll(pull.connection)) {
        LargeTitleList(
            title = tr("ランキング", "Rankings"),
            actions = { AccountButton(onOpenSettings) },
            modifier = Modifier.graphicsLayer { translationY = pull.offset },
        ) {
            item(key = "category") {
                SegmentedControl(
                    items = RankingCategory.entries.map { it.label },
                    selectedIndex = filters.category.ordinal,
                    onSelect = {
                        enterFromTop = it < filters.category.ordinal
                        vm.selectCategory(RankingCategory.entries[it])
                    },
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
            }
            item(key = "period") {
                PeriodBar(
                    state = state,
                    onKind = { kind -> if (kind == PeriodKind.CUSTOM) showRangePicker = true else vm.selectKind(kind) },
                    onSlot = vm::selectSlot,
                    onEditCustom = { showRangePicker = true },
                    onMetric = vm::selectMetric,
                )
            }

            when {
                !state.hasAnyData -> item(key = "empty") {
                    EmptyState(
                        icon = Icons.Rounded.LibraryMusic,
                        title = tr("再生履歴がありません", "No listening history"),
                        message = tr("設定から Spotify の拡張ストリーミング履歴を読み込むと、ランキングが表示されます。", "Import your Spotify extended streaming history from Settings to see your rankings."),
                        actionLabel = tr("履歴を読み込む", "Import history"),
                        onAction = onOpenSettings,
                    )
                }
                else -> item(key = "pages") {
                    // カテゴリを変えたら、新しいランキングがそろうまで今の内容を出しておき、そろってから入れ替える
                    var shown by remember { mutableStateOf(state) }
                    val slidePx = with(LocalDensity.current) { 40.dp.roundToPx() }
                    LaunchedEffect(state) {
                        val key = if (state.filters.kind == PeriodKind.ALL || state.filters.kind == PeriodKind.CUSTOM) null else state.selectedSlot?.start
                        if (state.filters.category == shown.filters.category || state.pages.containsKey(key)) shown = state
                    }
                    AnimatedContent(
                        targetState = shown,
                        contentKey = { it.filters.category },
                        transitionSpec = {
                            val fromTop = enterFromTop
                            // 新旧を重ねて入れ替え、途中で中身が空になる瞬間を作らない
                            // 内容は縦に長い（100件）ので、高さの割合ではなく決まった距離だけ動かす
                            val enter = slideInVertically(tween(340, easing = EncoreMotion.IosEasing)) { if (fromTop) -slidePx else slidePx } +
                                fadeIn(tween(240), initialAlpha = 0.3f)
                            val exit = slideOutVertically(tween(260, easing = EncoreMotion.IosEasing)) { if (fromTop) slidePx / 2 else -slidePx / 2 } +
                                fadeOut(tween(240))
                            (enter togetherWith exit).using(SizeTransform(clip = true))
                        },
                        label = "category",
                    ) { shown ->
                        KindRevealBox(
                            selected = shown.filters.kind,
                            // 区切りが 1 つしかない（全期間・期間指定）ときは、横スワイプを自分で受ける
                            dragOnSelf = shown.filters.kind == PeriodKind.ALL || shown.filters.kind == PeriodKind.CUSTOM || shown.slots.isEmpty(),
                            onKind = { kind -> if (kind == PeriodKind.CUSTOM) showRangePicker = true else vm.selectKind(kind) },
                        ) {
                            RankingPager(state = shown, onSlot = vm::selectSlot, onOpenDetail = onOpenDetail)
                        }
                    }
                }
            }
        }
        PullHint(pull = pull, next = nextCategory)
    }

    if (showRangePicker) {
        CustomRangeDialog(
            onDismiss = { showRangePicker = false },
            onConfirm = {
                showRangePicker = false
                vm.setCustomRange(it)
            },
        )
    }
}

@Stable
private class CategoryPull(private val scope: CoroutineScope, private val threshold: Float, private val onArmed: () -> Unit, private val onRelease: () -> Unit) {
    private val anim = Animatable(0f)
    val offset: Float get() = anim.value
    val progress: Float get() = (anim.value / threshold).coerceIn(0f, 1.2f)
    private var armed = false

    val connection = object : NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
            if (anim.value > 0f && available.y < 0f && source == NestedScrollSource.UserInput) {
                val used = maxOf(available.y, -anim.value)
                set(anim.value + used)
                return Offset(0f, used)
            }
            return Offset.Zero
        }

        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
            if (available.y > 0f && source == NestedScrollSource.UserInput) {
                val resistance = 0.5f / (1f + anim.value / threshold)
                set(anim.value + available.y * resistance)
                return Offset(0f, available.y)
            }
            return Offset.Zero
        }

        override suspend fun onPreFling(available: Velocity): Velocity {
            if (anim.value <= 0f) return Velocity.Zero
            if (armed) onRelease()
            armed = false
            anim.animateTo(0f, spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow))
            return available
        }
    }

    private fun set(value: Float) {
        scope.launch { anim.snapTo(value.coerceAtLeast(0f)) }
        val nowArmed = value >= threshold
        if (nowArmed && !armed) onArmed()
        armed = nowArmed
    }
}

@Composable
private fun rememberCategoryPull(onRelease: () -> Unit): CategoryPull {
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val threshold = with(LocalDensity.current) { 96.dp.toPx() }
    val release by rememberUpdatedState(onRelease)
    return remember(threshold) {
        CategoryPull(scope, threshold, onArmed = { haptic.performHapticFeedback(HapticFeedbackType.SegmentTick) }, onRelease = { release() })
    }
}

@Composable
private fun PullHint(pull: CategoryPull, next: RankingCategory) {
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    Row(
        Modifier
            .fillMaxWidth()
            .padding(top = statusTop + 6.dp)
            .clearAndSetSemantics {}
            .graphicsLayer {
                alpha = (pull.progress * 1.3f - 0.15f).coerceIn(0f, 1f)
                translationY = pull.offset * 0.35f
            },
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            Icons.Rounded.ArrowDownward,
            contentDescription = null,
            tint = EncoreColors.Green,
            modifier = Modifier.size(16.dp).graphicsLayer { rotationZ = if (pull.progress >= 1f) 180f else 0f },
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = if (pull.progress >= 1f) tr("離して${next.label}へ", "Release for ${next.label}") else tr("引っ張って${next.label}へ", "Pull for ${next.label}"),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = EncoreColors.TextPrimary,
        )
    }
}

@Composable
private fun PeriodBar(
    state: RankingUiState,
    onKind: (PeriodKind) -> Unit,
    onSlot: (PeriodSlot) -> Unit,
    onEditCustom: () -> Unit,
    onMetric: (RankingMetric) -> Unit,
) {
    val filters = state.filters
    val listState = rememberLazyListState()
    LaunchedEffect(filters.kind, state.selectedIndex) {
        listState.animateScrollToItem((state.selectedIndex - 1).coerceAtLeast(0))
    }
    Row(
        Modifier
            .fillMaxWidth()
            .padding(top = 12.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Spacer(Modifier.width(16.dp))
        KindMenu(selected = filters.kind, onSelect = onKind)
        LazyRow(
            state = listState,
            contentPadding = PaddingValues(horizontal = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.weight(1f),
        ) {
            when (filters.kind) {
                PeriodKind.ALL -> item(key = "all") { PeriodChip(tr("すべての期間", "All time"), selected = true, onClick = {}) }
                PeriodKind.CUSTOM -> item(key = "custom") {
                    val range = filters.customRange
                    PeriodChip(
                        if (range == null) tr("期間を選択", "Select range") else tr("${formatShortDate(range.from)}〜${formatShortDate(range.to - 1)}", "${formatShortDate(range.from)} – ${formatShortDate(range.to - 1)}"),
                        selected = true,
                        onClick = onEditCustom,
                    )
                }
                else -> items(state.slots, key = { "${it.kind}:${it.start}" }) { slot ->
                    PeriodChip(slot.label, selected = slot == state.selectedSlot, onClick = { onSlot(slot) })
                }
            }
        }
        MetricToggle(filters.metric, onMetric)
        Spacer(Modifier.width(16.dp))
    }
}

@Composable
private fun KindRevealBox(
    selected: PeriodKind,
    dragOnSelf: Boolean,
    onKind: (PeriodKind) -> Unit,
    content: @Composable () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val panelWidth = with(density) { KindPanelWidth.toPx() }
    val threshold = panelWidth * 0.6f
    val offset = remember { Animatable(0f) }
    var armed by remember { mutableStateOf(false) }
    // 閉じている間はパネルが見えないので、タップも読み上げも内容の側だけが受ける
    val open by remember { derivedStateOf { offset.value > 0f } }

    fun drag(delta: Float) {
        val next = (offset.value + if (delta > 0) delta * 0.6f else delta).coerceIn(0f, panelWidth * 1.25f)
        scope.launch { offset.snapTo(next) }
        val nowArmed = next >= threshold
        if (nowArmed && !armed) haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
        armed = nowArmed
    }
    suspend fun settle() {
        val target = if (offset.value >= threshold) panelWidth else 0f
        offset.animateTo(target, spring(dampingRatio = 0.82f, stiffness = Spring.StiffnessMediumLow))
        armed = false
    }
    fun close() = scope.launch { offset.animateTo(0f, spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessMediumLow)) }

    val connection = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (offset.value > 0f && available.x < 0f && source == NestedScrollSource.UserInput) {
                    val used = maxOf(available.x, -offset.value)
                    drag(used)
                    return Offset(used, 0f)
                }
                return Offset.Zero
            }

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (available.x > 0f && source == NestedScrollSource.UserInput) {
                    drag(available.x)
                    return Offset(available.x, 0f)
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (offset.value <= 0f) return Velocity.Zero
                settle()
                return available
            }
        }
    }

    Box(
        Modifier
            .fillMaxWidth()
            .nestedScroll(connection)
            .then(
                if (dragOnSelf) {
                    Modifier.draggable(
                        orientation = Orientation.Horizontal,
                        state = rememberDraggableState { drag(it) },
                        onDragStopped = { settle() },
                    )
                } else {
                    Modifier
                },
            ),
    ) {
        Column(
            Modifier
                .padding(start = 16.dp, top = 4.dp)
                .width(KindPanelWidth - 24.dp)
                .then(if (open) Modifier else Modifier.clearAndSetSemantics {})
                .graphicsLayer {
                    val p = (offset.value / panelWidth).coerceIn(0f, 1f)
                    alpha = p
                    translationX = -(1f - p) * 40.dp.toPx()
                },
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(tr("期間", "Period"), style = MaterialTheme.typography.labelMedium, color = EncoreColors.TextTertiary, modifier = Modifier.padding(start = 4.dp))
            PeriodKind.entries.forEach { kind ->
                val isSelected = kind == selected
                Box(
                    Modifier
                        .fillMaxWidth()
                        .clip(CircleShape)
                        .background(if (isSelected) EncoreColors.Green else EncoreColors.SurfaceHigh)
                        .pressable(
                            onClick = {
                                close()
                                onKind(kind)
                            },
                            enabled = open,
                            pressedScale = 0.94f,
                            haptic = true,
                        )
                        .padding(vertical = 9.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        kind.label,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = if (isSelected) Color.Black else EncoreColors.TextPrimary,
                    )
                }
            }
        }
        Box(Modifier.graphicsLayer { translationX = offset.value }) {
            content()
            if (open) {
                Box(
                    Modifier
                        .matchParentSize()
                        .clickable(interactionSource = null, indication = null) { close() },
                )
            }
        }
    }
}

private val KindPanelWidth = 132.dp

@Composable
private fun RankingPager(
    state: RankingUiState,
    onSlot: (PeriodSlot) -> Unit,
    onOpenDetail: (DetailTarget, String?) -> Unit,
) {
    val filters = state.filters
    val slots = state.slots
    if (filters.kind == PeriodKind.ALL || filters.kind == PeriodKind.CUSTOM || slots.isEmpty()) {
        RankingPageContent(state.pages[null], filters, onOpenDetail, full = true)
        return
    }
    key(filters.kind, slots.size) {
        val pagerState = rememberPagerState(initialPage = state.selectedIndex) { slots.size }
        val currentSlots by rememberUpdatedState(slots)
        val currentSlot by rememberUpdatedState(state.selectedSlot)
        val select by rememberUpdatedState(onSlot)
        LaunchedEffect(state.selectedIndex) {
            if (pagerState.currentPage != state.selectedIndex && !pagerState.isScrollInProgress) {
                pagerState.animateScrollToPage(state.selectedIndex)
            }
        }
        LaunchedEffect(pagerState) {
            snapshotFlow { pagerState.settledPage }.collect { page ->
                currentSlots.getOrNull(page)?.let { if (it != currentSlot) select(it) }
            }
        }
        HorizontalPager(
            state = pagerState,
            beyondViewportPageCount = 1,
            verticalAlignment = Alignment.Top,
            key = { slots[it].start.toString() },
        ) { page ->
            Box(
                Modifier.graphicsLayer {
                    val distance = abs((pagerState.currentPage - page) + pagerState.currentPageOffsetFraction).coerceIn(0f, 1f)
                    alpha = 1f - 0.35f * distance
                    val scale = 1f - 0.04f * distance
                    scaleX = scale
                    scaleY = scale
                },
            ) {
                RankingPageContent(
                    state.pages[slots[page].start],
                    filters,
                    onOpenDetail,
                    // settledPage は戻った直後の 1 フレーム目に決まっておらず、ジャケットの移動が遅れて始まるため選択中の区切りで判定する
                    full = page == state.selectedIndex,
                    pageKey = slots[page].start.toString(),
                )
            }
        }
    }
}

@Composable
private fun RankingPageContent(
    page: RankingPage?,
    filters: RankingFilters,
    onOpenDetail: (DetailTarget, String?) -> Unit,
    full: Boolean,
    pageKey: String = "all",
) {
    // 共有要素（ジャケットの移動）のキーは表示中のページだけに付ける。
    // 先読みしている隣のページに同じ曲があるとキーが重なり、ジャケットが二重に飛ぶため
    val sharedPrefix = if (full) "ranking|$pageKey" else null
    when {
        page == null -> Box(Modifier.fillMaxWidth().padding(vertical = 64.dp), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = EncoreColors.Green, strokeWidth = 3.dp, modifier = Modifier.size(28.dp))
        }
        page.items.isEmpty() -> EmptyState(
            icon = Icons.Rounded.BarChart,
            title = tr("この期間の再生はありません", "No plays in this period"),
            message = tr("左右にスワイプするか、期間やカテゴリを変えてみてください。", "Swipe left or right, or try a different period or category."),
        )
        else -> Column(Modifier.fillMaxWidth()) {
            HeroCard(page.items.first(), filters.category, filters.metric, onOpenDetail, summary = summaryText(page.summary), sharedPrefix = sharedPrefix)
            page.items.drop(1).take(if (full) Int.MAX_VALUE else PREVIEW_ROWS).forEach { item ->
                RankRowItem(item, filters.category, filters.metric, onOpenDetail, sharedPrefix = sharedPrefix)
            }
        }
    }
}

private const val PREVIEW_ROWS = 12

@Composable
private fun KindMenu(selected: PeriodKind, onSelect: (PeriodKind) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        Row(
            Modifier
                .clip(CircleShape)
                .background(EncoreColors.SurfaceHighest)
                .pressable(onClick = { open = true }, pressedScale = 0.94f, haptic = true)
                .padding(start = 12.dp, end = 6.dp, top = 7.dp, bottom = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(selected.label, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = EncoreColors.TextPrimary)
            Icon(Icons.Rounded.ExpandMore, contentDescription = tr("期間の種類", "Period type"), tint = EncoreColors.TextSecondary, modifier = Modifier.size(18.dp))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }, containerColor = EncoreColors.SurfaceHigh) {
            PeriodKind.entries.forEach { kind ->
                DropdownMenuItem(
                    text = { Text(kind.label, color = if (kind == selected) EncoreColors.Green else EncoreColors.TextPrimary) },
                    onClick = {
                        open = false
                        onSelect(kind)
                    },
                )
            }
        }
    }
}

@Composable
private fun PeriodChip(label: String, selected: Boolean, onClick: () -> Unit) {
    val bg by animateColorAsState(if (selected) EncoreColors.Green else EncoreColors.SurfaceHigh, label = "chipBg")
    val fg by animateColorAsState(if (selected) Color.Black else EncoreColors.TextPrimary, label = "chipFg")
    Box(
        Modifier
            .clip(CircleShape)
            .background(bg)
            .pressable(onClick = onClick, pressedScale = 0.94f, haptic = true)
            .padding(horizontal = 14.dp, vertical = 7.dp),
    ) {
        Text(label, color = fg, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

@Composable
private fun MetricToggle(metric: RankingMetric, onMetric: (RankingMetric) -> Unit) {
    val next = if (metric == RankingMetric.PLAYS) RankingMetric.TIME else RankingMetric.PLAYS
    Row(
        Modifier
            .clip(CircleShape)
            .background(EncoreColors.SurfaceHighest)
            .pressable(onClick = { onMetric(next) }, pressedScale = 0.94f, haptic = true)
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.SwapVert, contentDescription = tr("並び順を切り替え", "Change sort order"), tint = EncoreColors.Green, modifier = Modifier.size(15.dp))
        Spacer(Modifier.width(2.dp))
        AnimatedContent(targetState = metric.label, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "metric") { label ->
            Text(label, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = EncoreColors.TextPrimary)
        }
    }
}

private fun summaryText(summary: PeriodSummary?): String? = summary?.let {
    tr("この期間 ${formatCount(it.plays)} · ${formatDuration(it.totalMs)} · ${formatNumber(it.tracks)}曲", "This period: ${formatCount(it.plays)} · ${formatDuration(it.totalMs)} · ${formatNumber(it.tracks)} ${plural(it.tracks, "track", "tracks")}")
}

@Composable
private fun HeroCard(
    item: RankedItem,
    category: RankingCategory,
    metric: RankingMetric,
    onOpenDetail: (DetailTarget, String?) -> Unit,
    modifier: Modifier = Modifier,
    summary: String? = null,
    sharedPrefix: String? = null,
) {
    val row = item.row
    val target = remember(row.id, category) { targetOf(row, category) }
    val sharedKey = sharedPrefix?.let { "$it|${target.key}" }
    val (accent, _) = remember(row.id) { seedColors(row.id) }
    Column(
        modifier = modifier
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .fillMaxWidth()
            .pressable(onClick = { onOpenDetail(target, sharedKey) }, pressedScale = 0.97f)
            .clip(RoundedCornerShape(18.dp))
            .background(Brush.linearGradient(listOf(accent.copy(alpha = 0.55f), EncoreColors.Surface))),
    ) {
        Row(Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = if (summary != null) 9.dp else 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Artwork(
                seed = row.id,
                label = row.title,
                size = 116.dp,
                style = if (category == RankingCategory.ARTISTS) ArtworkStyle.Circle else ArtworkStyle.Square,
                imageUrl = row.imageUrl,
                sharedKey = sharedKey,
            )
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(tr("No.1", "No. 1"), style = MaterialTheme.typography.labelMedium, color = EncoreColors.Green, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(2.dp))
                Text(
                    row.title,
                    style = MaterialTheme.typography.headlineSmall,
                    color = EncoreColors.TextPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                subtitleOf(row.subtitle, row.extra, category)?.let {
                    Text(it, style = MaterialTheme.typography.bodyMedium, color = EncoreColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        primaryValue(item, metric),
                        style = MaterialTheme.typography.titleMedium,
                        color = EncoreColors.TextPrimary,
                        maxLines = 1,
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        secondaryValue(item, metric),
                        style = MaterialTheme.typography.bodySmall,
                        color = EncoreColors.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    ChangeBadge(item.change)
                }
            }
        }
        if (summary != null) {
            Text(
                summary,
                style = MaterialTheme.typography.labelSmall,
                color = EncoreColors.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
            )
        }
    }
}

@Composable
private fun RankRowItem(
    item: RankedItem,
    category: RankingCategory,
    metric: RankingMetric,
    onOpenDetail: (DetailTarget, String?) -> Unit,
    modifier: Modifier = Modifier,
    sharedPrefix: String? = null,
) {
    val row = item.row
    val target = remember(row.id, category) { targetOf(row, category) }
    val sharedKey = sharedPrefix?.let { "$it|${target.key}" }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .pressable(onClick = { onOpenDetail(target, sharedKey) }, pressedScale = 0.98f)
            .padding(start = 8.dp, end = 16.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = item.rank.toString(),
            style = MaterialTheme.typography.titleSmall,
            color = if (item.rank <= 3) EncoreColors.TextPrimary else EncoreColors.TextSecondary,
            textAlign = TextAlign.Center,
            maxLines = 1,
            modifier = Modifier.widthIn(min = 36.dp),
        )
        Spacer(Modifier.width(6.dp))
        Artwork(
            seed = row.id,
            label = row.title,
            size = 52.dp,
            style = if (category == RankingCategory.ARTISTS) ArtworkStyle.Circle else ArtworkStyle.Square,
            imageUrl = row.imageUrl,
            sharedKey = sharedKey,
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(row.title, style = MaterialTheme.typography.bodyLarge, color = EncoreColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            subtitleOf(row.subtitle, row.extra, category)?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = EncoreColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Spacer(Modifier.width(8.dp))
        Column(horizontalAlignment = Alignment.End) {
            Text(primaryValue(item, metric), style = MaterialTheme.typography.labelMedium, color = EncoreColors.TextPrimary)
            Spacer(Modifier.height(2.dp))
            ChangeBadge(item.change)
        }
    }
}

@Composable
private fun ChangeBadge(change: RankChange) {
    when (change) {
        RankChange.None -> Unit
        RankChange.Same -> Text("—", style = MaterialTheme.typography.labelSmall, color = EncoreColors.TextTertiary)
        is RankChange.Up -> Text("▲${change.by}", style = MaterialTheme.typography.labelSmall, color = EncoreColors.Up)
        is RankChange.Down -> Text("▼${change.by}", style = MaterialTheme.typography.labelSmall, color = EncoreColors.Down)
        RankChange.New -> Text(
            "NEW",
            style = MaterialTheme.typography.labelSmall,
            color = EncoreColors.Green,
            fontWeight = FontWeight.Bold,
            modifier = Modifier
                .border(1.dp, EncoreColors.Green.copy(alpha = 0.6f), RoundedCornerShape(4.dp))
                .padding(horizontal = 4.dp, vertical = 1.dp),
        )
    }
}

private fun targetOf(row: RankRow, category: RankingCategory): DetailTarget = when (category) {
    RankingCategory.TRACKS -> DetailTarget.Track(row.id)
    RankingCategory.ARTISTS -> DetailTarget.Artist(row.id)
    RankingCategory.ALBUMS -> DetailTarget.Album(row.subtitle.orEmpty(), row.title)
    RankingCategory.SHOWS -> DetailTarget.Show(row.id)
}

private fun subtitleOf(subtitle: String?, extra: Int, category: RankingCategory): String? = when (category) {
    RankingCategory.TRACKS, RankingCategory.ALBUMS -> subtitle
    RankingCategory.ARTISTS -> tr("${formatNumber(extra)}曲", "${formatNumber(extra)} ${plural(extra, "track", "tracks")}")
    RankingCategory.SHOWS -> tr("${formatNumber(extra)}エピソード", "${formatNumber(extra)} ${plural(extra, "episode", "episodes")}")
}

private fun primaryValue(item: RankedItem, metric: RankingMetric) = when (metric) {
    RankingMetric.PLAYS -> formatCount(item.row.plays)
    RankingMetric.TIME -> formatDuration(item.row.totalMs)
}

private fun secondaryValue(item: RankedItem, metric: RankingMetric) = when (metric) {
    RankingMetric.PLAYS -> formatDuration(item.row.totalMs)
    RankingMetric.TIME -> formatCount(item.row.plays)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CustomRangeDialog(onDismiss: () -> Unit, onConfirm: (TimeRange) -> Unit) {
    // 「今日」は履歴の最後の日なので、その月から表示する
    val pickerState = rememberDateRangePickerState(
        initialDisplayedMonthMillis = DataTime.today().withDayOfMonth(1).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
    )
    val colors = DatePickerDefaults.colors(
        containerColor = EncoreColors.SurfaceHigh,
        selectedDayContainerColor = EncoreColors.Green,
        selectedDayContentColor = Color.Black,
        dayInSelectionRangeContainerColor = EncoreColors.Green.copy(alpha = 0.25f),
        todayDateBorderColor = EncoreColors.Green,
    )
    val start = pickerState.selectedStartDateMillis
    val end = pickerState.selectedEndDateMillis
    DatePickerDialog(
        onDismissRequest = onDismiss,
        colors = colors,
        confirmButton = {
            TextButton(
                enabled = start != null && end != null,
                onClick = {
                    if (start != null && end != null) {
                        // DatePicker の値は UTC の 0 時なので、日付だけ取り出してローカル時間の範囲にする
                        val startDate = Instant.ofEpochMilli(start).atZone(ZoneOffset.UTC).toLocalDate()
                        val endDate = Instant.ofEpochMilli(end).atZone(ZoneOffset.UTC).toLocalDate()
                        onConfirm(TimeRange.ofDates(startDate, endDate))
                    }
                },
            ) { Text(tr("決定", "OK"), color = if (start != null && end != null) EncoreColors.Green else EncoreColors.TextTertiary) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(tr("キャンセル", "Cancel"), color = EncoreColors.TextSecondary) }
        },
    ) {
        DateRangePicker(
            state = pickerState,
            colors = colors,
            showModeToggle = false,
            title = { Text(tr("期間を選択", "Select range"), modifier = Modifier.padding(start = 24.dp, top = 16.dp)) },
            modifier = Modifier.weight(1f),
        )
    }
}
