package com.ryuto.encore.ui.home

import com.ryuto.encore.i18n.tr
import com.ryuto.encore.i18n.plural
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ryuto.encore.AppContainer
import com.ryuto.encore.LocalAppContainer
import com.ryuto.encore.domain.DataTime
import com.ryuto.encore.domain.Overview
import com.ryuto.encore.domain.detail.DetailTarget
import com.ryuto.encore.domain.home.HomeSnapshot
import com.ryuto.encore.domain.home.RecentTrack
import com.ryuto.encore.domain.insight.CardImages
import com.ryuto.encore.domain.insight.InsightCard
import com.ryuto.encore.domain.insight.InsightType
import com.ryuto.encore.domain.insight.OnThisDayGenerator
import com.ryuto.encore.domain.insight.cardId
import com.ryuto.encore.ui.components.AccountButton
import com.ryuto.encore.ui.components.Artwork
import com.ryuto.encore.ui.components.ArtworkStyle
import com.ryuto.encore.ui.components.EmptyState
import com.ryuto.encore.ui.components.LargeTitleList
import com.ryuto.encore.ui.components.formatDate
import com.ryuto.encore.ui.components.formatNumber
import com.ryuto.encore.ui.components.pressable
import com.ryuto.encore.ui.components.reveal
import com.ryuto.encore.ui.history.CardActions
import com.ryuto.encore.ui.history.InsightCardView
import com.ryuto.encore.ui.theme.EncoreColors
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.launch
import java.time.YearMonth

sealed interface HomeUiState {
    data object Loading : HomeUiState
    data object Empty : HomeUiState
    data class Ready(val overview: Overview, val snapshot: HomeSnapshot?) : HomeUiState
}

@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
class HomeViewModel(container: AppContainer) : ViewModel() {
    private val stats = container.statsRepository
    private val home = container.homeRepository
    private val insights = container.insightRepository
    private var lastSnapshot: HomeSnapshot? = null

    val state: StateFlow<HomeUiState> = stats.playCount
        .debounce(400)
        .transformLatest { count ->
            if (count == 0) {
                lastSnapshot = null
                emit(HomeUiState.Empty)
            } else {
                val overview = stats.overview()
                emit(HomeUiState.Ready(overview, lastSnapshot))
                val snapshot = runCatching { home.load() }.getOrNull() ?: lastSnapshot
                lastSnapshot = snapshot
                emit(HomeUiState.Ready(overview, snapshot))
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeUiState.Loading)

    val pinned: StateFlow<List<InsightCard>> = insights.pinned
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    // 「◯年前の今日」も履歴の最後の日を「今日」とする
    val today: StateFlow<InsightCard?> = DataTime.todayFlow
        .flatMapLatest { day -> insights.card(cardId(InsightType.ON_THIS_DAY, OnThisDayGenerator.keyFor(day))) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val images: StateFlow<CardImages> = insights.images(combine(pinned, today) { p, t -> p + listOfNotNull(t) })
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CardImages())

    val revealed: MutableSet<String> = mutableSetOf()

    init {
        container.insightEngine.requestAiUpgrade()
    }

    fun togglePin(card: InsightCard) = viewModelScope.launch { insights.setPinned(card.id, !card.entity.pinned) }
    fun toggleSave(card: InsightCard) = viewModelScope.launch { insights.setSaved(card.id, !card.entity.saved) }
    fun dismiss(card: InsightCard) = viewModelScope.launch { insights.dismiss(card.id) }
}

@Composable
private fun Modifier.appear(seen: MutableSet<String>, key: String, order: Int): Modifier =
    reveal(seen, key, delayMillis = order.coerceAtMost(7) * 60)

/** 累計時間のカウントアップはプロセス内で一度だけ。タブを切り替えて戻ったときは前回の値から動かす。 */
private object CountUpMemory {
    var shownHours: Int = -1
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    onOpenSettings: () -> Unit,
    onOpenDetail: (DetailTarget, String?) -> Unit = { _, _ -> },
    onOpenRecap: (year: Int, month: Int?) -> Unit = { _, _ -> },
    onOpenCalendar: () -> Unit = {},
    onOpenCompare: () -> Unit = {},
    onOpenRanking: () -> Unit = {},
    onOpenRecapHub: () -> Unit = {},
) {
    val container = LocalAppContainer.current
    val vm: HomeViewModel = viewModel { HomeViewModel(container) }
    val state by vm.state.collectAsStateWithLifecycle()
    val pinned by vm.pinned.collectAsStateWithLifecycle()
    val today by vm.today.collectAsStateWithLifecycle()
    val images by vm.images.collectAsStateWithLifecycle()
    var sheetCardId by rememberSaveable { mutableStateOf<String?>(null) }
    val seen = vm.revealed

    LargeTitleList(title = tr("ホーム", "Home"), actions = { AccountButton(onOpenSettings) }) {
        when (val s = state) {
            HomeUiState.Loading -> Unit
            HomeUiState.Empty -> item(key = "empty") {
                EmptyState(
                    icon = Icons.Rounded.LibraryMusic,
                    title = tr("ようこそ", "Welcome"),
                    message = tr("Spotify の拡張ストリーミング履歴を読み込んで、これまでの音楽の歴史を振り返りましょう。", "Import your Spotify extended streaming history and look back on your music story."),
                    actionLabel = tr("履歴を読み込む", "Import history"),
                    onAction = onOpenSettings,
                )
            }
            is HomeUiState.Ready -> {
                val snap = s.snapshot
                if (snap != null) {
                    item(key = "recap-h") { SectionHeader(tr("リキャップ", "Recaps"), actionLabel = tr("すべて見る", "See all"), onAction = onOpenRecapHub) }
                    item(key = "replay") { ReplayBanner(snap.recapYear, snap.yearArt, { onOpenRecap(snap.recapYear, null) }, Modifier.appear(seen, "replay", 0)) }
                    item(key = "month-recap") {
                        MonthRecapBanner(snap.recapMonth, snap.monthArt, { onOpenRecap(snap.recapMonth.year, snap.recapMonth.monthValue) }, Modifier.appear(seen, "month-recap", 1))
                    }
                }

                today?.let { card ->
                    item(key = "today-h") { SectionHeader(tr("今日の歴史", "On this day")) }
                    item(key = "today") { TodayCard(card, images, onOpenDetail, Modifier.appear(seen, "today", 2)) }
                }

                item(key = "records-h") { SectionHeader(tr("あなたの記録", "Your records")) }
                item(key = "total") { TotalCard(s.overview, Modifier.appear(seen, "total", 3)) }
                if (snap != null) {
                    item(key = "grid-period") {
                        TileRow(Modifier.appear(seen, "grid-period", 4)) {
                            PeriodTile(tr("今週", "This week"), tr("先週比", "vs last week"), snap.week, Modifier.weight(1f).fillMaxHeight())
                            PeriodTile(tr("今月", "This month"), tr("先月比", "vs last month"), snap.month, Modifier.weight(1f).fillMaxHeight())
                        }
                    }
                    item(key = "grid-streak") {
                        TileRow(Modifier.appear(seen, "grid-streak", 5)) {
                            Tile(tr("連続リスニング", "Listening streak"), Modifier.weight(1f).fillMaxHeight()) {
                                MainNumber(formatNumber(snap.streak.current), tr("日", plural(snap.streak.current, "day", "days")))
                                Spacer(Modifier.weight(1f, fill = true).height(4.dp))
                                Note(if (snap.streak.current > 0 && snap.streak.current >= snap.streak.best) tr("自己ベスト更新中", "Personal best") else tr("最長 ${formatNumber(snap.streak.best)}日", "Best: ${formatNumber(snap.streak.best)} ${plural(snap.streak.best, "day", "days")}"))
                            }
                            val na = snap.newArtists
                            Tile(tr("${snap.today.year}年の新しい出会い", "New artists in ${snap.today.year}"), Modifier.weight(1f).fillMaxHeight()) {
                                MainNumber(formatNumber(na?.count ?: 0), tr("組", plural(na?.count ?: 0, "artist", "artists")))
                                Spacer(Modifier.weight(1f, fill = true).height(4.dp))
                                Note(na?.previousYearCount?.let { tr("昨年は ${formatNumber(it)}組", "Last year: ${formatNumber(it)}") } ?: tr("はじめて聴いたアーティスト", "Artists you heard for the first time"))
                            }
                        }
                    }

                    if (snap.topTrack != null || snap.topArtist != null) {
                        val topHeader = if (snap.topMonth == YearMonth.from(snap.today)) {
                            tr("今月のトップ", "Top this month")
                        } else {
                            tr("${snap.topMonth.monthValue}月のトップ", "Top in ${snap.topMonth.month.getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.US)}")
                        }
                        item(key = "top-h") { SectionHeader(topHeader, actionLabel = tr("すべて見る", "See all"), onAction = onOpenRanking) }
                        item(key = "top") {
                            TileRow(Modifier.appear(seen, "top", 6)) {
                                val t = snap.topTrack
                                val a = snap.topArtist
                                if (t != null) {
                                    val target = DetailTarget.Track(t.uri)
                                    val key = "home|top|${target.key}"
                                    Tile(tr("トップ曲", "Top song"), Modifier.weight(1f).fillMaxHeight(), onClick = { onOpenDetail(target, key) }) {
                                        Artwork(seed = t.uri, label = t.name, size = 56.dp, imageUrl = t.imageUrl, sharedKey = key)
                                        Spacer(Modifier.height(8.dp))
                                        Text(t.name, style = MaterialTheme.typography.titleSmall, color = EncoreColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Spacer(Modifier.weight(1f, fill = true))
                                        Note(tr("${formatNumber(t.plays)}回再生", "${formatNumber(t.plays)} ${plural(t.plays, "play", "plays")}"))
                                    }
                                }
                                if (a != null) {
                                    val target = DetailTarget.Artist(a.name)
                                    val key = "home|top|${target.key}"
                                    Tile(tr("トップアーティスト", "Top artist"), Modifier.weight(1f).fillMaxHeight(), onClick = { onOpenDetail(target, key) }) {
                                        Artwork(seed = a.name, label = a.name, size = 56.dp, style = ArtworkStyle.Circle, imageUrl = a.imageUrl, sharedKey = key)
                                        Spacer(Modifier.height(8.dp))
                                        Text(a.name, style = MaterialTheme.typography.titleSmall, color = EncoreColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Spacer(Modifier.weight(1f, fill = true))
                                        Note(tr("${formatNumber(a.plays)}回再生", "${formatNumber(a.plays)} ${plural(a.plays, "play", "plays")}"))
                                    }
                                }
                            }
                        }
                    }

                    if (snap.recent.isNotEmpty()) {
                        item(key = "recent-h") { SectionHeader(tr("最近聴いた曲", "Recently played")) }
                        item(key = "recent") { RecentRow(snap.recent, onOpenDetail, Modifier.appear(seen, "recent", 7)) }
                    }
                }

                if (pinned.isNotEmpty()) {
                    item(key = "pinned-h") { SectionHeader(tr("ピン留めしたカード", "Pinned cards")) }
                    item(key = "pinned") {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.appear(seen, "pinned", 8).padding(vertical = 6.dp),
                        ) {
                            items(pinned, key = { it.id }) { card ->
                                InsightCardView(
                                    card = card,
                                    images = images,
                                    onOpenDetail = onOpenDetail,
                                    compact = true,
                                    keyPrefix = "home-pin",
                                    onClick = { sheetCardId = card.id },
                                    modifier = Modifier.width(290.dp).animateItem(),
                                )
                            }
                        }
                    }
                }

                if (snap != null) {
                    item(key = "trend-h") { SectionHeader(tr("リスニングの傾向", "Listening trends")) }
                    item(key = "grid-trend") {
                        TileRow(Modifier.appear(seen, "grid-trend", 9)) {
                            snap.hours?.let { HourTile(it, Modifier.weight(1f).fillMaxHeight()) }
                            CompareTile(snap.compare, onOpenCompare, Modifier.weight(1f).fillMaxHeight())
                        }
                    }
                    item(key = "heatmap") { HeatmapCard(snap.heatmap, onOpenCalendar, Modifier.appear(seen, "heatmap", 10)) }
                }

                item(key = "first-h") { SectionHeader(tr("はじまり", "The beginning")) }
                item(key = "first") { FirstPlayCard(s.overview, onOpenDetail, Modifier.appear(seen, "first", 11)) }
            }
        }
    }

    val sheetCard = sheetCardId?.let { id -> pinned.firstOrNull { it.id == id } ?: today?.takeIf { it.id == id } }
    if (sheetCard != null) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        val scope = rememberCoroutineScope()
        val close: () -> Unit = {
            scope.launch { sheetState.hide() }.invokeOnCompletion { sheetCardId = null }
        }
        ModalBottomSheet(
            onDismissRequest = { sheetCardId = null },
            sheetState = sheetState,
            containerColor = EncoreColors.Background,
        ) {
            InsightCardView(
                card = sheetCard,
                images = images,
                onOpenDetail = { target, key ->
                    sheetCardId = null
                    onOpenDetail(target, key)
                },
                keyPrefix = "home-sheet",
                actions = CardActions(
                    onPin = { vm.togglePin(sheetCard); if (sheetCard.entity.pinned) close() },
                    onSave = { vm.toggleSave(sheetCard) },
                    onDismiss = { vm.dismiss(sheetCard); close() },
                ),
                modifier = Modifier.padding(horizontal = 16.dp).padding(bottom = 24.dp).navigationBarsPadding(),
            )
        }
    }
}

@Composable
private fun TodayCard(card: InsightCard, images: CardImages, onOpenDetail: (DetailTarget, String?) -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(Brush.linearGradient(listOf(EncoreColors.GreenDeep.copy(alpha = 0.55f), EncoreColors.SurfaceHigh, EncoreColors.Surface)))
            .padding(vertical = 14.dp),
    ) {
        card.data.eyebrow?.let {
            Text(it, style = MaterialTheme.typography.labelMedium, color = EncoreColors.Green, modifier = Modifier.padding(horizontal = 16.dp))
        }
        Text(
            card.entity.title,
            style = MaterialTheme.typography.titleLarge,
            color = EncoreColors.TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
        Spacer(Modifier.height(8.dp))
        card.data.rows.take(3).forEach { row ->
            val uri = row.trackUri
            val target = uri?.let { DetailTarget.Track(it) }
            val key = target?.let { "home|today|${card.id}|${it.key}" }
            Row(
                Modifier
                    .fillMaxWidth()
                    .pressable(onClick = { target?.let { onOpenDetail(it, key) } }, enabled = target != null, pressedScale = 0.98f)
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Artwork(seed = uri ?: row.title, label = row.title, size = 44.dp, imageUrl = images.track(uri), sharedKey = key)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(row.title, style = MaterialTheme.typography.bodyLarge, color = EncoreColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(row.subtitle.orEmpty(), style = MaterialTheme.typography.bodySmall, color = EncoreColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Spacer(Modifier.width(8.dp))
                Text(row.label, style = MaterialTheme.typography.labelMedium, color = EncoreColors.TextSecondary, maxLines = 1)
            }
        }
    }
}

@Composable
private fun RecentRow(tracks: List<RecentTrack>, onOpenDetail: (DetailTarget, String?) -> Unit, modifier: Modifier = Modifier) {
    LazyRow(
        modifier = modifier.padding(vertical = 4.dp),
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(tracks, key = { it.uri }) { t ->
            val target = DetailTarget.Track(t.uri)
            val key = "home|recent|${target.key}"
            Column(
                Modifier
                    .width(128.dp)
                    .pressable(onClick = { onOpenDetail(target, key) }),
            ) {
                Artwork(seed = t.uri, label = t.name, size = 128.dp, imageUrl = t.imageUrl, sharedKey = key)
                Spacer(Modifier.height(6.dp))
                Text(t.name, style = MaterialTheme.typography.labelLarge, color = EncoreColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(t.artist.orEmpty(), style = MaterialTheme.typography.labelMedium, color = EncoreColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun TotalCard(overview: Overview, modifier: Modifier = Modifier) {
    val hours = (overview.summary.totalMs / 3_600_000).toInt()
    val counter = remember { Animatable(CountUpMemory.shownHours.coerceAtLeast(0).toFloat()) }
    LaunchedEffect(hours) {
        val first = CountUpMemory.shownHours < 0
        CountUpMemory.shownHours = hours
        counter.animateTo(hours.toFloat(), tween(if (first) 1400 else 600, easing = FastOutSlowInEasing))
    }

    Column(
        modifier = modifier
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(Brush.linearGradient(listOf(EncoreColors.GreenDeep, EncoreColors.GreenDeep.copy(alpha = 0.35f), EncoreColors.Surface)))
            .padding(20.dp),
    ) {
        Text(tr("これまでに聴いた時間", "Total listening time"), style = MaterialTheme.typography.labelMedium, color = EncoreColors.TextPrimary.copy(alpha = 0.85f))
        Row {
            Text(
                formatNumber(counter.value.toInt()),
                style = MaterialTheme.typography.displaySmall.copy(fontSize = MaterialTheme.typography.displaySmall.fontSize * 1.5f),
                color = EncoreColors.TextPrimary,
                modifier = Modifier.alignByBaseline(),
            )
            Text(tr("時間", "hours"), style = MaterialTheme.typography.titleLarge, color = EncoreColors.TextPrimary, modifier = Modifier.alignByBaseline().padding(start = 4.dp))
        }
        Text(
            tr("およそ ${formatNumber(hours / 24)} 日分", "About ${formatNumber(hours / 24)} ${plural(hours / 24, "day", "days")}"),
            style = MaterialTheme.typography.bodyMedium,
            color = EncoreColors.TextPrimary.copy(alpha = 0.8f),
        )
        Spacer(Modifier.height(18.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Stat(tr("再生", "Plays"), tr("${formatNumber(overview.summary.plays)}回", formatNumber(overview.summary.plays)))
            Stat(tr("曲", "Songs"), formatNumber(overview.summary.tracks))
            Stat(tr("アーティスト", "Artists"), formatNumber(overview.summary.artists))
            Stat(tr("アルバム", "Albums"), formatNumber(overview.summary.albums))
        }
    }
}

@Composable
private fun Stat(label: String, value: String) {
    Column {
        Text(value, style = MaterialTheme.typography.titleMedium, color = EncoreColors.TextPrimary)
        Text(label, style = MaterialTheme.typography.labelSmall, color = EncoreColors.TextPrimary.copy(alpha = 0.7f))
    }
}

@Composable
private fun FirstPlayCard(overview: Overview, onOpenDetail: (DetailTarget, String?) -> Unit, modifier: Modifier = Modifier) {
    val first = overview.firstPlay ?: return
    val target = first.trackUri?.let { DetailTarget.Track(it) }
    val key = target?.let { "home|first|${it.key}" }
    Box(
        modifier
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .fillMaxWidth()
            .pressable(onClick = { target?.let { onOpenDetail(it, key) } }, enabled = target != null, pressedScale = 0.97f)
            .clip(RoundedCornerShape(20.dp))
            .background(EncoreColors.Surface)
            .padding(18.dp),
    ) {
        Column {
            Text(tr("はじまりの日", "Day one"), style = MaterialTheme.typography.labelMedium, color = EncoreColors.Green)
            Spacer(Modifier.height(2.dp))
            Text(formatDate(first.ts), style = MaterialTheme.typography.headlineSmall, color = EncoreColors.TextPrimary)
            Spacer(Modifier.height(14.dp))
            Row {
                Artwork(seed = first.trackUri ?: first.contentUri, label = first.trackName.orEmpty(), size = 56.dp, sharedKey = key)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(tr("最初に聴いた曲", "First song"), style = MaterialTheme.typography.labelSmall, color = EncoreColors.TextSecondary)
                    Text(first.trackName.orEmpty(), style = MaterialTheme.typography.titleMedium, color = EncoreColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(first.artistName.orEmpty(), style = MaterialTheme.typography.bodySmall, color = EncoreColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}
