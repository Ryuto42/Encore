package com.ryuto.encore.ui.detail

import com.ryuto.encore.i18n.tr
import com.ryuto.encore.i18n.plural
import com.ryuto.encore.i18n.Lang
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBackIos
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavBackStackEntry
import com.ryuto.encore.LocalAppContainer
import com.ryuto.encore.data.db.EpisodeRow
import com.ryuto.encore.data.db.PlayEntity
import com.ryuto.encore.data.db.PlayKind
import com.ryuto.encore.data.db.RankRow
import com.ryuto.encore.domain.DataTime
import com.ryuto.encore.domain.RankingPeriod
import com.ryuto.encore.domain.detail.DetailHeader
import com.ryuto.encore.domain.detail.DetailTarget
import com.ryuto.encore.domain.detail.FirstListen
import com.ryuto.encore.ui.components.Artwork
import com.ryuto.encore.ui.components.ArtworkStyle
import com.ryuto.encore.ui.components.GlassIconButton
import com.ryuto.encore.ui.components.ListSectionHeader
import com.ryuto.encore.ui.components.MediaRow
import com.ryuto.encore.ui.components.PillButton
import com.ryuto.encore.ui.components.SharedArtworkImages
import com.ryuto.encore.ui.components.TabBarHeight
import com.ryuto.encore.ui.components.formatCount
import com.ryuto.encore.ui.components.formatDate
import com.ryuto.encore.ui.components.formatDuration
import com.ryuto.encore.ui.components.formatNumber
import com.ryuto.encore.ui.components.formatShortDate
import com.ryuto.encore.ui.components.horizontalSafePadding
import com.ryuto.encore.ui.components.openInSpotify
import com.ryuto.encore.ui.components.pressable
import com.ryuto.encore.ui.components.reveal
import com.ryuto.encore.ui.components.scrollEdgeFade
import com.ryuto.encore.ui.components.seed
import com.ryuto.encore.ui.theme.EncoreColors
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.roundToInt

private const val PREVIEW_COUNT = 10
private fun dateTimeFormatter(): DateTimeFormatter =
    if (Lang.isEnglish) DateTimeFormatter.ofPattern("EEE, MMM d, yyyy · h:mm a", Locale.US)
    else DateTimeFormatter.ofPattern("yyyy年M月d日（E） H:mm", Locale.JAPAN)
private val timeFormatter = DateTimeFormatter.ofPattern("H:mm", Locale.JAPAN)

@Composable
fun DetailScreen(
    target: DetailTarget,
    entry: NavBackStackEntry,
    onBack: () -> Unit,
    onOpenDetail: (DetailTarget, String?) -> Unit,
) {
    val container = LocalAppContainer.current
    val vm: DetailViewModel = viewModel(viewModelStoreOwner = entry, key = target.key) {
        DetailViewModel(container.detailRepository, target, container.metadataRefresher, container.networkConsent)
    }
    val state by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val sharedKey = remember(entry) { entry.arguments?.getString("sk") }
    val cachedImage = remember(sharedKey) { SharedArtworkImages[sharedKey] }
    val seen = remember { mutableSetOf<String>() }
    val listState = rememberLazyListState()

    val header = state.header
    val title = header?.title ?: target.fallbackTitle
    val imageUrl = header?.imageUrl ?: cachedImage
    val childKeyPrefix = "detail:${target.key}"
    val openWithoutArtwork: (DetailTarget) -> Unit = { onOpenDetail(it, null) }
    val openSpotify = {
        when {
            header != null -> openInSpotify(context, header.spotifyUri, header.webUrl)
            target is DetailTarget.Track ->
                openInSpotify(context, target.uri, "https://open.spotify.com/track/${target.uri.substringAfterLast(':')}")
        }
    }

    val collapseAt = with(LocalDensity.current) { 250.dp.toPx() }
    val collapsed by remember {
        derivedStateOf { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > collapseAt }
    }
    val barAlpha by animateFloatAsState(if (collapsed) 1f else 0f, tween(220), label = "detailBar")
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    Box(Modifier.fillMaxSize().background(EncoreColors.Background).horizontalSafePadding()) {
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(top = statusTop + 44.dp, bottom = TabBarHeight + navBottom + 32.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            item(key = "header") {
                HeaderBlock(
                    target = target,
                    title = title,
                    header = header,
                    imageUrl = imageUrl,
                    sharedKey = sharedKey,
                    onOpen = openWithoutArtwork,
                    onOpenSpotify = openSpotify,
                    refreshing = state.imageRefreshing,
                    refreshMessage = state.imageMessage,
                    onRefreshImage = vm::refreshImage.takeIf { target !is DetailTarget.Show },
                )
            }
            item(key = "stats") { StatsGrid(target, state) }

            when (target) {
                is DetailTarget.Track -> Unit
                is DetailTarget.Artist -> {
                    state.tracks?.takeIf { it.isNotEmpty() }?.let { tracks ->
                        expandableTracks("artistTracks", tr("人気曲", "Top songs"), tracks, seen, "$childKeyPrefix/top", numbered = true, onOpenDetail)
                    }
                    state.albums?.takeIf { it.isNotEmpty() }?.let { albums ->
                        item(key = "albums") {
                            Column(Modifier.animateItem().reveal(seen, "albums")) {
                                ListSectionHeader(tr("アルバム", "Albums"))
                                AlbumRow(albums, target.name, "$childKeyPrefix/albums", onOpenDetail)
                            }
                        }
                    }
                }
                is DetailTarget.Album -> {
                    state.tracks?.takeIf { it.isNotEmpty() }?.let { tracks ->
                        expandableTracks("albumTracks", tr("聴いた曲", "Songs played"), tracks, seen, "$childKeyPrefix/tracks", numbered = true, onOpenDetail, preview = 30)
                    }
                    item(key = "artistLink") {
                        Column(Modifier.animateItem().reveal(seen, "artistLink")) {
                            ListSectionHeader(tr("アーティスト", "Artist"))
                            val artist = DetailTarget.Artist(target.artist)
                            val artistKey = "$childKeyPrefix/artist|${artist.key}"
                            MediaRow(
                                title = target.artist,
                                subtitle = tr("アーティストの詳細を見る", "View artist details"),
                                seed = artist.seed,
                                style = ArtworkStyle.Circle,
                                sharedKey = artistKey,
                                onClick = { onOpenDetail(artist, artistKey) },
                            )
                        }
                    }
                }
                is DetailTarget.Show -> {
                    state.episodes?.takeIf { it.isNotEmpty() }?.let { episodes ->
                        expandableEpisodes(episodes, seen) { ep ->
                            openInSpotify(context, ep.uri, "https://open.spotify.com/episode/${ep.uri.substringAfterLast(':')}")
                        }
                    }
                }
            }

            state.firstListen?.let { listen ->
                item(key = "firstListen") {
                    Column(Modifier.animateItem().reveal(seen, "firstListen")) {
                        ListSectionHeader(
                            when (target) {
                                is DetailTarget.Track -> tr("初めて聴いた日", "First played")
                                is DetailTarget.Show -> tr("初めて聴いたエピソード", "First episode played")
                                else -> tr("初めて聴いた曲", "First song played")
                            },
                        )
                        FirstListenCard(target, listen, openWithoutArtwork)
                    }
                }
            }

            state.monthly?.takeIf { months -> months.any { it.plays > 0 } }?.let { months ->
                item(key = "monthly") {
                    Column(Modifier.animateItem().reveal(seen, "monthly")) {
                        ListSectionHeader(tr("月別の再生回数", "Plays by month"))
                        MonthlyBarChart(months)
                    }
                }
                if (target is DetailTarget.Artist) {
                    item(key = "yearly") {
                        Column(Modifier.animateItem().reveal(seen, "yearly")) {
                            ListSectionHeader(tr("年ごとの再生量", "Listening by year"))
                            YearlyBars(months)
                        }
                    }
                }
            }
            state.hourly?.takeIf { hours -> hours.any { it > 0 } }?.let { hours ->
                item(key = "hourly") {
                    Column(Modifier.animateItem().reveal(seen, "hourly")) {
                        ListSectionHeader(tr("時間帯", "Time of day"))
                        HourlyBarChart(hours)
                    }
                }
            }

            if (target is DetailTarget.Track) {
                state.tracks?.takeIf { it.isNotEmpty() }?.let { tracks ->
                    trackList("coListened", tr("よく一緒に聴かれる曲", "Often played together"), tracks, seen, "$childKeyPrefix/co", onOpenDetail)
                }
                state.around?.takeIf { it.isNotEmpty() }?.let { tracks ->
                    trackList("around", tr("初めて聴いた頃によく聴いていた曲", "On repeat around then"), tracks, seen, "$childKeyPrefix/around", onOpenDetail)
                }
            }
        }

        TopBar(title = title, barAlpha = { barAlpha }, onBack = onBack)
    }
}

private val DetailTarget.fallbackTitle: String
    get() = when (this) {
        is DetailTarget.Track -> ""
        is DetailTarget.Artist -> name
        is DetailTarget.Album -> album
        is DetailTarget.Show -> name
    }

@Composable
private fun TopBar(title: String, barAlpha: () -> Float, onBack: () -> Unit) {
    Box(
        Modifier
            .fillMaxWidth()
            .scrollEdgeFade(barAlpha)
            .statusBarsPadding()
            .height(44.dp),
    ) {
        Text(
            title,
            style = MaterialTheme.typography.titleMedium,
            color = EncoreColors.TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .align(Alignment.Center)
                .padding(horizontal = 56.dp)
                .graphicsLayer { alpha = barAlpha() },
        )
        // 大きなアートワークの上でも見えるよう、展開時は半透明の丸を敷く（Apple Music と同じ）
        Box(
            Modifier
                .align(Alignment.CenterStart)
                .padding(start = 8.dp)
                .size(34.dp)
                .drawBehind { drawCircle(Color.Black.copy(alpha = 0.38f * (1f - barAlpha()))) }
                .pressable(onClick = onBack, pressedScale = 0.88f, role = Role.Button),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.AutoMirrored.Rounded.ArrowBackIos,
                contentDescription = tr("戻る", "Back"),
                tint = EncoreColors.Green,
                modifier = Modifier.padding(start = 6.dp).size(20.dp),
            )
        }
    }
}

@Composable
private fun HeaderBlock(
    target: DetailTarget,
    title: String,
    header: DetailHeader?,
    imageUrl: String?,
    sharedKey: String?,
    onOpen: (DetailTarget) -> Unit,
    onOpenSpotify: () -> Unit,
    refreshing: Boolean,
    refreshMessage: String?,
    onRefreshImage: (() -> Unit)?,
) {
    val isArtist = target is DetailTarget.Artist
    Column(
        Modifier
            .fillMaxWidth()
            .padding(start = 24.dp, end = 24.dp, top = 12.dp, bottom = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Artwork(
            seed = target.seed,
            label = title,
            size = if (isArtist) 210.dp else 236.dp,
            style = if (isArtist) ArtworkStyle.Circle else ArtworkStyle.Square,
            imageUrl = imageUrl,
            sharedKey = sharedKey,
            sharedHero = true,
        )
        Spacer(Modifier.height(20.dp))
        AnimatedContent(
            targetState = title,
            transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(120)) },
            label = "detailTitle",
        ) {
            Text(
                it.ifEmpty { " " },
                style = MaterialTheme.typography.headlineSmall,
                color = EncoreColors.TextPrimary,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.height(4.dp))
        val artistName = when (target) {
            is DetailTarget.Track -> header?.artistName
            is DetailTarget.Album -> target.artist
            else -> null
        }
        if (artistName != null) {
            Text(
                artistName,
                style = MaterialTheme.typography.titleMedium,
                color = EncoreColors.Green,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.pressable(onClick = { onOpen(DetailTarget.Artist(artistName)) }, pressedScale = 0.95f),
            )
        }
        val caption = when (target) {
            is DetailTarget.Track -> header?.albumName
            is DetailTarget.Album -> tr("アルバム", "Album")
            is DetailTarget.Artist -> tr("アーティスト", "Artist")
            is DetailTarget.Show -> tr("ポッドキャスト", "Podcast")
        }
        if (caption != null) {
            val albumTarget = if (target is DetailTarget.Track && header?.artistName != null) {
                DetailTarget.Album(header.artistName, caption)
            } else {
                null
            }
            Text(
                caption,
                style = MaterialTheme.typography.bodySmall,
                color = EncoreColors.TextSecondary,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .padding(top = 2.dp)
                    .then(if (albumTarget != null) Modifier.pressable(onClick = { onOpen(albumTarget) }, pressedScale = 0.95f) else Modifier),
            )
        }
        Spacer(Modifier.height(16.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PillButton(tr("Spotify で開く", "Open in Spotify"), onClick = onOpenSpotify)
            if (onRefreshImage != null) {
                val spin by animateFloatAsState(if (refreshing) 360f else 0f, tween(if (refreshing) 900 else 0), label = "refreshSpin")
                GlassIconButton(
                    icon = Icons.Rounded.Refresh,
                    contentDescription = tr("画像を更新", "Refresh image"),
                    onClick = onRefreshImage,
                    size = 42.dp,
                    iconSize = 22.dp,
                    modifier = Modifier.graphicsLayer { rotationZ = spin },
                )
            }
        }
        AnimatedVisibility(visible = refreshMessage != null && !refreshing) {
            Text(
                refreshMessage.orEmpty(),
                style = MaterialTheme.typography.bodySmall,
                color = EncoreColors.TextSecondary,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 10.dp, start = 24.dp, end = 24.dp),
            )
        }
    }
}

@Composable
private fun StatsGrid(target: DetailTarget, state: DetailUiState) {
    val summary = state.summary
    val today = remember { DataTime.today() }
    val allTime = state.ranks[RankingPeriod.ALL_TIME]
    val itemsLabel = when (target) {
        is DetailTarget.Track -> null
        is DetailTarget.Show -> summary?.let { tr("${formatNumber(it.items)}エピソード", "${formatNumber(it.items)} ${plural(it.items, "episode", "episodes")}") }
        else -> summary?.let { tr("${formatNumber(it.items)}曲", "${formatNumber(it.items)} ${plural(it.items, "song", "songs")}") }
    }
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        StatRow {
            StatTile(tr("再生回数", "Plays"), summary?.let { formatCount(it.plays) }, Modifier.weight(1f), sub = itemsLabel)
            StatTile(tr("合計時間", "Total time"), summary?.let { formatDuration(it.totalMs) }, Modifier.weight(1f), delayMillis = 50)
        }
        StatRow {
            StatTile(
                tr("初めて聴いた日", "First played"),
                summary?.let { s -> s.firstTs?.let { formatDate(it) } ?: "—" },
                Modifier.weight(1f),
                sub = summary?.firstTs?.let { ago(it, today) },
                delayMillis = 100,
            )
            StatTile(
                tr("最後に聴いた日", "Last played"),
                summary?.let { s -> s.lastTs?.let { formatDate(it) } ?: "—" },
                Modifier.weight(1f),
                sub = summary?.lastTs?.let { ago(it, today) },
                delayMillis = 150,
            )
        }
        StatRow {
            StatTile(
                tr("スキップ率", "Skip rate"),
                summary?.let { s -> s.skipRate?.let { "${(it * 100).roundToInt()}%" } ?: "—" },
                Modifier.weight(1f),
                delayMillis = 200,
            )
            StatTile(
                tr("全期間の順位", "All-time rank"),
                allTime?.let { r -> r.rank?.let { tr("${formatNumber(it)}位", "#${formatNumber(it)}") } ?: "—" },
                Modifier.weight(1f),
                sub = allTime?.let { tr("${formatNumber(it.total)}件中", "of ${formatNumber(it.total)}") },
                delayMillis = 250,
            )
        }
        StatRow {
            listOf(RankingPeriod.WEEK, RankingPeriod.MONTH, RankingPeriod.HALF_YEAR, RankingPeriod.YEAR).forEach { period ->
                val rank = state.ranks[period]
                StatTile(
                    period.label,
                    rank?.let { r -> r.rank?.let { tr("${formatNumber(it)}位", "#${formatNumber(it)}") } ?: "—" },
                    Modifier.weight(1f),
                    compact = true,
                )
            }
        }
    }
}

@Composable
private fun StatRow(content: @Composable RowScope.() -> Unit) {
    Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp), content = content)
}

private fun ago(epochMs: Long, today: LocalDate): String {
    val date = Instant.ofEpochMilli(epochMs).atZone(ZoneId.systemDefault()).toLocalDate()
    val days = ChronoUnit.DAYS.between(date, today)
    val months = ChronoUnit.MONTHS.between(date, today)
    return when {
        days <= 0 -> tr("今日", "Today")
        days < 31 -> tr("${days}日前", "$days ${plural(days, "day", "days")} ago")
        months < 12 -> tr("${months}ヶ月前", "$months ${plural(months, "month", "months")} ago")
        else -> tr("${months / 12}年前", "${months / 12} ${plural(months / 12, "year", "years")} ago")
    }
}

/** 値が届いたらフェード＋下からスライドで現れるタイル。値が無い間も枠は出しておき、レイアウトが跳ねないようにする。 */
@Composable
private fun StatTile(
    label: String,
    value: String?,
    modifier: Modifier = Modifier,
    sub: String? = null,
    compact: Boolean = false,
    delayMillis: Int = 0,
) {
    Column(
        modifier
            .fillMaxHeight()
            .heightIn(min = if (compact) 60.dp else 86.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(EncoreColors.SurfaceHigh)
            .padding(horizontal = if (compact) 10.dp else 14.dp, vertical = if (compact) 8.dp else 12.dp),
    ) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = EncoreColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(4.dp))
        AnimatedVisibility(
            visible = value != null,
            enter = fadeIn(tween(380, delayMillis)) + slideInVertically(tween(460, delayMillis)) { it / 2 },
        ) {
            Column {
                val style = if (compact) MaterialTheme.typography.titleSmall else MaterialTheme.typography.titleMedium
                // 幅 360dp の画面では「2025年10月17日」や「12,345位」が入りきらないので、切らずに文字を小さくする
                BasicText(
                    value.orEmpty(),
                    style = style.copy(color = if (value == "—") EncoreColors.TextTertiary else EncoreColors.TextPrimary),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    autoSize = TextAutoSize.StepBased(minFontSize = 10.sp, maxFontSize = style.fontSize),
                )
                if (sub != null) {
                    Text(sub, style = MaterialTheme.typography.labelSmall, color = EncoreColors.TextTertiary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
private fun FirstListenCard(target: DetailTarget, listen: FirstListen, onOpen: (DetailTarget) -> Unit) {
    val play = listen.play
    val zone = remember { ZoneId.systemDefault() }
    Column(
        Modifier
            .padding(horizontal = 16.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(EncoreColors.SurfaceHigh)
            .padding(vertical = 14.dp),
    ) {
        Column(Modifier.padding(horizontal = 16.dp)) {
            Text(
                Instant.ofEpochMilli(play.ts).atZone(zone).format(dateTimeFormatter()),
                style = MaterialTheme.typography.titleMedium,
                color = EncoreColors.TextPrimary,
            )
            if (play.device.isNotBlank()) {
                Text(
                    tr("${play.device} で再生", "Played on ${play.device}"),
                    style = MaterialTheme.typography.bodySmall,
                    color = EncoreColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        if (listen.before.isNotEmpty() || listen.after.isNotEmpty()) {
            Text(
                tr("前後に聴いていたもの", "Played before and after"),
                style = MaterialTheme.typography.labelSmall,
                color = EncoreColors.TextTertiary,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
        }
        listen.before.forEach { NeighborRow(it, zone, highlighted = false, onOpen = onOpen) }
        NeighborRow(play, zone, highlighted = true, onOpen = if (target is DetailTarget.Track) null else onOpen)
        listen.after.forEach { NeighborRow(it, zone, highlighted = false, onOpen = onOpen) }
    }
}

private fun PlayEntity.toTarget(): DetailTarget? = when {
    kind == PlayKind.TRACK && trackUri != null -> DetailTarget.Track(trackUri)
    showName != null -> DetailTarget.Show(showName)
    else -> null
}

@Composable
private fun NeighborRow(play: PlayEntity, zone: ZoneId, highlighted: Boolean, onOpen: ((DetailTarget) -> Unit)?) {
    val target = play.toTarget()
    val title = (if (play.kind == PlayKind.TRACK) play.trackName else play.episodeName) ?: tr("不明", "Unknown")
    val subtitle = if (play.kind == PlayKind.TRACK) play.artistName else play.showName
    Row(
        Modifier
            .fillMaxWidth()
            .then(if (target != null && onOpen != null) Modifier.pressable(onClick = { onOpen(target) }, pressedScale = 0.98f) else Modifier)
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            Instant.ofEpochMilli(play.ts).atZone(zone).format(timeFormatter),
            style = MaterialTheme.typography.labelMedium,
            color = if (highlighted) EncoreColors.Green else EncoreColors.TextTertiary,
            modifier = Modifier.width(48.dp),
        )
        Box(
            Modifier
                .size(8.dp)
                .background(if (highlighted) EncoreColors.Green else EncoreColors.SurfaceHighest, CircleShape),
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.bodyMedium,
                color = EncoreColors.TextPrimary,
                fontWeight = if (highlighted) FontWeight.SemiBold else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle != null) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = EncoreColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun RankNumber(index: Int) {
    Text(
        "${index + 1}",
        style = MaterialTheme.typography.titleSmall,
        color = EncoreColors.TextSecondary,
        textAlign = TextAlign.Center,
        modifier = Modifier.width(28.dp).padding(end = 8.dp),
    )
}

@Composable
private fun TrackRow(
    row: RankRow,
    keyPrefix: String,
    onOpen: (DetailTarget, String?) -> Unit,
    modifier: Modifier = Modifier,
    index: Int? = null,
) {
    val target = DetailTarget.Track(row.id)
    val sharedKey = "$keyPrefix|${target.key}"
    MediaRow(
        title = row.title,
        subtitle = row.subtitle,
        seed = row.id,
        imageUrl = row.imageUrl,
        sharedKey = sharedKey,
        trailing = formatCount(row.plays),
        onClick = { onOpen(target, sharedKey) },
        modifier = modifier,
        leading = index?.let { { RankNumber(it) } },
    )
}

private fun LazyListScope.trackList(
    key: String,
    title: String,
    tracks: List<RankRow>,
    seen: MutableSet<String>,
    keyPrefix: String,
    onOpen: (DetailTarget, String?) -> Unit,
) {
    item(key = "$key:header") { ListSectionHeader(title, Modifier.animateItem().reveal(seen, "$key:header")) }
    items(tracks, key = { "$key:${it.id}" }) { row ->
        TrackRow(row, keyPrefix, onOpen, Modifier.animateItem().reveal(seen, "$key:${row.id}"))
    }
}

private fun LazyListScope.expandableTracks(
    key: String,
    title: String,
    tracks: List<RankRow>,
    seen: MutableSet<String>,
    keyPrefix: String,
    numbered: Boolean,
    onOpen: (DetailTarget, String?) -> Unit,
    preview: Int = PREVIEW_COUNT,
) {
    item(key = "$key:list") {
        var expanded by rememberSaveable { mutableStateOf(false) }
        val shown = if (expanded) tracks else tracks.take(preview)
        Column(Modifier.animateItem().reveal(seen, "$key:list")) {
            ListSectionHeader(
                title,
                actionLabel = when {
                    tracks.size <= preview -> null
                    expanded -> tr("閉じる", "Show less")
                    else -> tr("すべて表示", "Show all")
                },
                onAction = { expanded = !expanded },
            )
            shown.forEachIndexed { index, row ->
                TrackRow(
                    row,
                    keyPrefix,
                    onOpen,
                    Modifier.reveal(seen, "$key:${row.id}", delayMillis = if (index < preview) 0 else (index - preview) * 25),
                    index = if (numbered) index else null,
                )
            }
        }
    }
}

private fun LazyListScope.expandableEpisodes(
    episodes: List<EpisodeRow>,
    seen: MutableSet<String>,
    onOpen: (EpisodeRow) -> Unit,
) {
    item(key = "episodes") {
        var expanded by rememberSaveable { mutableStateOf(false) }
        val shown = if (expanded) episodes else episodes.take(PREVIEW_COUNT)
        Column(Modifier.animateItem().reveal(seen, "episodes")) {
            ListSectionHeader(
                tr("聴いたエピソード", "Episodes played"),
                actionLabel = when {
                    episodes.size <= PREVIEW_COUNT -> null
                    expanded -> tr("閉じる", "Show less")
                    else -> tr("すべて表示", "Show all")
                },
                onAction = { expanded = !expanded },
            )
            shown.forEach { ep ->
                MediaRow(
                    title = ep.name.ifEmpty { tr("不明なエピソード", "Unknown episode") },
                    subtitle = tr("最後に聴いた日 ${formatShortDate(ep.lastTs)} · ${formatDuration(ep.totalMs)}", "Last played ${formatShortDate(ep.lastTs)} · ${formatDuration(ep.totalMs)}"),
                    seed = ep.uri,
                    trailing = formatCount(ep.plays),
                    onClick = { onOpen(ep) },
                    modifier = Modifier.reveal(seen, "ep:${ep.uri}"),
                )
            }
        }
    }
}

@Composable
private fun AlbumRow(albums: List<RankRow>, artist: String, keyPrefix: String, onOpen: (DetailTarget, String?) -> Unit) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        items(albums, key = { it.id }) { row ->
            val target = DetailTarget.Album(row.subtitle ?: artist, row.title)
            val sharedKey = "$keyPrefix|${target.key}"
            Column(
                Modifier
                    .width(148.dp)
                    .pressable(onClick = { onOpen(target, sharedKey) }, pressedScale = 0.96f),
            ) {
                Artwork(
                    seed = target.seed,
                    label = row.title,
                    size = 148.dp,
                    imageUrl = row.imageUrl,
                    sharedKey = sharedKey,
                )
                Spacer(Modifier.height(6.dp))
                Text(row.title, style = MaterialTheme.typography.bodyMedium, color = EncoreColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    tr("${formatCount(row.plays)} · ${formatNumber(row.extra)}曲", "${formatCount(row.plays)} · ${formatNumber(row.extra)} ${plural(row.extra, "song", "songs")}"),
                    style = MaterialTheme.typography.bodySmall,
                    color = EncoreColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
