package com.ryuto.encore.ui.recap

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.TrendingDown
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.ryuto.encore.data.db.RankRow
import com.ryuto.encore.domain.DataTime
import com.ryuto.encore.domain.detail.DetailTarget
import com.ryuto.encore.domain.recap.DayPart
import com.ryuto.encore.domain.recap.Recap
import com.ryuto.encore.domain.recap.RecapMilestone
import com.ryuto.encore.ui.components.Artwork
import com.ryuto.encore.ui.components.ArtworkStyle
import com.ryuto.encore.ui.components.formatNumber
import com.ryuto.encore.ui.components.pressable
import com.ryuto.encore.ui.components.rememberImageEpoch
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

internal enum class SlideKind {
    Opening, TotalTime, TopArtists, TopTracks, TopAlbums, NewArtists, TopDay, Monthly, DayPart, Genres, Persona, Milestones,
    Interlude, Ending,
}

internal fun slidesOf(r: Recap): List<SlideKind> = buildList {
    add(SlideKind.Opening)
    add(SlideKind.TotalTime)
    if (r.topArtists.size >= 3) add(SlideKind.TopArtists)
    if (r.topTracks.size >= 3) add(SlideKind.TopTracks)
    if (r.topAlbums.size >= 3) add(SlideKind.TopAlbums)
    r.newArtists?.let { if (it.count >= 3 && it.top.first().row.plays >= 3) add(SlideKind.NewArtists) }
    if (r.topDay != null && r.totals.days >= 3) add(SlideKind.TopDay)
    if (r.monthlyMs != null && r.monthlyMs.count { it > 0 } >= 2) add(SlideKind.Monthly)
    if (r.totals.plays >= 30) add(SlideKind.DayPart)
    if (r.genres.size >= 3) add(SlideKind.Genres)
    if (r.totals.plays >= 30) add(SlideKind.Persona)
    if (r.milestones.isNotEmpty()) add(SlideKind.Milestones)
    add(SlideKind.Interlude)
    add(SlideKind.Ending)
}

internal val interactiveSlides = setOf(SlideKind.TopArtists, SlideKind.Ending)

internal fun durationOf(kind: SlideKind, r: Recap): Int = when (kind) {
    SlideKind.Opening -> 7_000
    SlideKind.TotalTime -> 10_500
    SlideKind.TopTracks -> 8_000
    SlideKind.Persona -> 8_000
    SlideKind.Interlude -> 3_200
    else -> 7_000
}

@Composable
internal fun RecapSlideContent(kind: SlideKind, recap: Recap, open: (DetailTarget) -> Unit, onRestart: () -> Unit) {
    when (kind) {
        SlideKind.Opening -> OpeningSlide(recap)
        SlideKind.TotalTime -> TotalTimeSlide(recap)
        SlideKind.TopArtists -> ArtistPackSlide(recap, open)
        SlideKind.TopTracks -> TopTracksSlide(recap, open)
        SlideKind.TopAlbums -> TopAlbumsSlide(recap, open)
        SlideKind.NewArtists -> NewArtistsSlide(recap, open)
        SlideKind.TopDay -> TopDaySlide(recap, open)
        SlideKind.Monthly -> MonthlySlide(recap)
        SlideKind.DayPart -> DayPartSlide(recap)
        SlideKind.Genres -> GenresSlide(recap)
        SlideKind.Persona -> PersonaSlide(recap)
        SlideKind.Milestones -> MilestonesSlide(recap, open)
        SlideKind.Interlude -> InterludeSlide()
        SlideKind.Ending -> ShareCarouselSlide(recap, onRestart)
    }
}

private val White = Color.White
private val Dim = Color.White.copy(alpha = 0.72f)
private val HugeNumber = TextStyle(fontSize = 92.sp, lineHeight = 1.04.em, fontWeight = FontWeight.Black, letterSpacing = (-3).sp)

/** スライドの中身が収まる最低の高さ。これより低い画面（横向きなど）では全体を縮めて表示する。 */
private val SlideMinHeight = 560.dp
private val SlideMaxWidthWhenScaled = 520.dp
private val SlideTitle = TextStyle(fontSize = 30.sp, lineHeight = 36.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp)

private fun trackTarget(row: RankRow): DetailTarget? = row.id.takeIf { it.startsWith("spotify:") }?.let(DetailTarget::Track)

private fun albumTarget(row: RankRow): DetailTarget? = row.subtitle?.let { DetailTarget.Album(it, row.title) }

private fun dateOf(ts: Long) = Instant.ofEpochMilli(ts).atZone(ZoneId.systemDefault()).toLocalDate()

@Composable
private fun plays(n: Int): String = if (isEnglish()) "${formatNumber(n)} plays" else "${formatNumber(n)}回"

@Composable
private fun Modifier.openOn(target: DetailTarget?, open: (DetailTarget) -> Unit): Modifier =
    if (target == null) this else pressable(onClick = { open(target) }, pressedScale = 0.97f)

@Composable
private fun SlideColumn(
    horizontalAlignment: Alignment.Horizontal = Alignment.Start,
    verticalArrangement: Arrangement.Vertical = Arrangement.Top,
    content: @Composable ColumnScope.() -> Unit,
) {
    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(top = 68.dp, bottom = 64.dp, start = 24.dp, end = 24.dp),
        contentAlignment = Alignment.Center,
    ) {
        val scale = if (maxHeight < SlideMinHeight) maxHeight / SlideMinHeight else 1f
        val width = if (scale < 1f) min(maxWidth / scale, SlideMaxWidthWhenScaled) else maxWidth
        val height = if (scale < 1f) SlideMinHeight else maxHeight
        Column(
            modifier = Modifier
                .requiredSize(width, height)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                },
            horizontalAlignment = horizontalAlignment,
            verticalArrangement = verticalArrangement,
            content = content,
        )
    }
}

@Composable
private fun FitText(text: String, style: TextStyle, modifier: Modifier = Modifier, color: Color = White) {
    Text(
        text,
        style = style,
        color = if (style.brush != null) Color.Unspecified else color,
        maxLines = 1,
        autoSize = TextAutoSize.StepBased(minFontSize = style.fontSize * 0.35f, maxFontSize = style.fontSize, stepSize = 2.sp),
        modifier = modifier,
    )
}

@Composable
private fun SlideHeader(eyebrow: String, title: String, center: Boolean = false) {
    Text(eyebrow, style = MaterialTheme.typography.labelLarge, color = LocalSwatch.current.accent, modifier = Modifier.enter(0))
    Spacer(Modifier.height(6.dp))
    Text(
        title,
        style = SlideTitle,
        color = White,
        textAlign = if (center) TextAlign.Center else TextAlign.Start,
        modifier = Modifier.enter(1),
    )
}

@Composable
private fun Backdrop(imageUrl: String?, alpha: Float = 0.5f) {
    if (imageUrl == null) return
    key(rememberImageEpoch()) {
        AsyncImage(
            model = imageUrl,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { this.alpha = alpha }
                .blur(56.dp),
        )
    }
    Box(
        Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.25f), Color.Black.copy(alpha = 0.6f)))),
    )
}

@Composable
private fun Modifier.floating(order: Int): Modifier {
    val transition = rememberInfiniteTransition(label = "float$order")
    val v by transition.animateFloat(
        -1f, 1f,
        infiniteRepeatable(tween(2600 + order * 420, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "floatY$order",
    )
    return graphicsLayer { translationY = v * 7.dp.toPx() }
}

@Composable
private fun OpeningSlide(r: Recap) {
    val en = isEnglish()
    val swatch = LocalSwatch.current
    val (line, sub) = LocalRecapMood.current.pick("opening", openingLines(r, en))
    val artists = r.topArtists
    Box(Modifier.fillMaxSize()) {
        Backdrop(artists.firstOrNull()?.imageUrl, alpha = 0.25f)
        SlideColumn(horizontalAlignment = Alignment.CenterHorizontally) {
            Spacer(Modifier.weight(0.5f))
            StaggeredText(
                line,
                style = TextStyle(fontSize = 24.sp, lineHeight = 32.sp, fontWeight = FontWeight.Bold),
                color = swatch.accent,
                delayMillis = 200,
            )
            Spacer(Modifier.height(10.dp))
            Text(sub, style = MaterialTheme.typography.bodyMedium, color = Dim, modifier = Modifier.enter(0, baseDelay = 1_500))
            Spacer(Modifier.height(28.dp))
            if (artists.isNotEmpty()) {
                Box(Modifier.fillMaxWidth().height(250.dp), contentAlignment = Alignment.Center) {
                    val satellites = listOf(Triple(-112, -88, 66), Triple(110, -80, 56), Triple(-106, 86, 52), Triple(108, 92, 70))
                    artists.drop(1).take(4).forEachIndexed { i, row ->
                        val (x, y, s) = satellites[i]
                        Artwork(
                            seed = row.id, label = row.title, size = s.dp, style = ArtworkStyle.Circle, imageUrl = row.imageUrl,
                            modifier = Modifier.offset(x.dp, y.dp).enter(1 + i, fromScale = 0.3f, baseDelay = 2_000).floating(i + 1),
                        )
                    }
                    val top = artists.first()
                    Artwork(
                        seed = top.id, label = top.title, size = 150.dp, style = ArtworkStyle.Circle, imageUrl = top.imageUrl,
                        modifier = Modifier.enter(0, fromScale = 0.4f, baseDelay = 1_900).floating(0),
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
            FitText(
                periodLabel(r, en),
                style = HugeNumber.copy(fontSize = if (r.period.isYear) 88.sp else 60.sp),
                color = swatch.accent,
                modifier = Modifier.enter(0, fromScale = 0.6f, baseDelay = 2_500),
            )
            Text(
                t("リキャップ", "RECAP"),
                fontSize = 18.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = if (en) 6.sp else 2.sp,
                color = White,
                modifier = Modifier.enter(1, baseDelay = 2_500),
            )
            Spacer(Modifier.weight(1f))
        }
    }
}

@Composable
private fun TotalTimeSlide(r: Recap) {
    val en = isEnglish()
    val swatch = LocalSwatch.current
    val mood = LocalRecapMood.current
    val totalMs = r.totals.totalMs
    val minutes = totalMs / 60_000
    val stops = remember(minutes) {
        listOf(0.0025, 0.01, 0.04, 0.15, 0.45, 1.0).map { (minutes * it).toLong() }.filter { it > 0 }.distinct().ifEmpty { listOf(minutes) }
    }
    val phrases = mood.pick("escalate", escalationPhrases(en))
    val colors = listOf(swatch.colors[0], swatch.colors[1], swatch.colors[3], swatch.colors[2], swatch.soft, swatch.accent)
    var stage by remember { mutableIntStateOf(-1) }
    var done by remember { mutableStateOf(false) }
    val shown = remember { Animatable(0f) }
    LaunchedEffect(stops) {
        delay(400)
        stops.forEachIndexed { i, v ->
            stage = i
            val last = i == stops.lastIndex
            shown.animateTo(v.toFloat(), tween(if (last) 1_000 else 420, easing = FastOutSlowInEasing))
            if (!last) delay(620)
        }
        done = true
    }
    val s = stage.coerceAtLeast(0)
    val phrase = phrases[(phrases.size - stops.size + s).coerceIn(0, phrases.lastIndex)]
    val color = colors[(colors.size - stops.size + s).coerceIn(0, colors.lastIndex)]
    val scale = punch(stage, 0.18f)
    val today = DataTime.today()
    val elapsedDays = ChronoUnit.DAYS.between(r.period.start, minOf(r.period.endExclusive, today.plusDays(1))).coerceAtLeast(1)

    SlideColumn(horizontalAlignment = Alignment.CenterHorizontally) {
        Spacer(Modifier.weight(1f))
        AnimatedContent(
            targetState = phrase,
            transitionSpec = { (slideInVertically { it / 2 } + fadeIn()) togetherWith (slideOutVertically { -it / 2 } + fadeOut()) },
            label = "phrase",
        ) {
            Text(it, style = MaterialTheme.typography.titleMedium, color = color, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(8.dp))
        FitText(
            formatNumber(shown.value.roundToInt()),
            style = HugeNumber,
            color = color,
            modifier = Modifier.graphicsLayer {
                scaleX = scale
                scaleY = scale
            },
        )
        Spacer(Modifier.height(4.dp))
        Text(t("あなたの再生時間（分）", "Minutes you listened"), style = MaterialTheme.typography.titleMedium, color = color)
        Spacer(Modifier.weight(1f))
        if (done) {
            Text(
                if (en) "That's ${minutesText(totalMs / elapsedDays, true)} a day on average"
                else "1日あたり平均${minutesText(totalMs / elapsedDays, false)}",
                style = MaterialTheme.typography.bodyLarge,
                color = Dim,
                modifier = Modifier.enter(0),
            )
            r.previousTotalMs?.let { prev ->
                Spacer(Modifier.height(12.dp))
                ComparisonPill(totalMs, prev, t(if (r.period.isYear) "昨年" else "先月", if (r.period.isYear) "last year" else "last month"), Modifier.enter(1))
            }
            Spacer(Modifier.height(20.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatTile(t("再生回数", "Plays"), r.totals.plays.toLong(), t("回", ""), 2, Modifier.weight(1f))
                StatTile(t("聴いた日", "Days"), r.totals.days.toLong(), t("日", ""), 3, Modifier.weight(1f))
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatTile(t("曲", "Songs"), r.totals.tracks.toLong(), t("曲", ""), 4, Modifier.weight(1f))
                StatTile(t("アーティスト", "Artists"), r.totals.artists.toLong(), t("組", ""), 5, Modifier.weight(1f))
            }
        } else {
            Spacer(Modifier.height(210.dp))
        }
    }
}

@Composable
private fun ComparisonPill(current: Long, previous: Long, against: String, modifier: Modifier = Modifier) {
    val en = isEnglish()
    val ratio = current.toDouble() / previous
    val pct = ((ratio - 1) * 100).roundToInt()
    val (icon, text) = when {
        ratio >= 3 -> Icons.AutoMirrored.Rounded.TrendingUp to
            (if (en) "${String.format(Locale.US, "%.1f", ratio)}× $against" else "${against}の${String.format(Locale.JAPAN, "%.1f", ratio)}倍")
        abs(pct) < 1 -> null to (if (en) "About the same as $against" else "${against}とほぼ同じ")
        pct > 0 -> Icons.AutoMirrored.Rounded.TrendingUp to (if (en) "Up $pct% from $against" else "${against}より$pct%アップ")
        else -> Icons.AutoMirrored.Rounded.TrendingDown to (if (en) "Down ${-pct}% from $against" else "${against}より${-pct}%ダウン")
    }
    Row(
        modifier = modifier
            .background(Color.Black.copy(alpha = 0.28f), CircleShape)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = LocalSwatch.current.accent, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(6.dp))
        }
        Text(text, style = MaterialTheme.typography.labelLarge, color = White)
    }
}

@Composable
private fun StatTile(label: String, value: Long, unit: String, order: Int, modifier: Modifier = Modifier) {
    val shown = countUp(value, delayMillis = 300L + order * 80L, durationMillis = 1100)
    Column(
        modifier = modifier
            .enter(order)
            .clip(RoundedCornerShape(18.dp))
            .background(Color.Black.copy(alpha = 0.3f))
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = Dim)
        Row(verticalAlignment = Alignment.Bottom) {
            Text(formatNumber(shown), fontSize = 24.sp, fontWeight = FontWeight.Bold, color = White, maxLines = 1)
            Spacer(Modifier.width(2.dp))
            Text(unit, style = MaterialTheme.typography.labelMedium, color = Dim, modifier = Modifier.padding(bottom = 4.dp))
        }
    }
}

@Composable
private fun RankLine(
    rank: Int,
    row: RankRow,
    style: ArtworkStyle,
    artworkSize: Dp,
    subtitle: String?,
    order: Int,
    target: DetailTarget?,
    open: (DetailTarget) -> Unit,
    trailing: String? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .enter(order)
            .openOn(target, open)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(rank.toString(), style = MaterialTheme.typography.titleMedium, color = Dim, textAlign = TextAlign.Center, modifier = Modifier.width(28.dp))
        Spacer(Modifier.width(8.dp))
        Artwork(row.id, row.title, artworkSize, style = style, imageUrl = row.imageUrl)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(row.title, style = MaterialTheme.typography.titleMedium, color = White, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle != null) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = Dim, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Spacer(Modifier.width(8.dp))
        Text(trailing ?: plays(row.plays), style = MaterialTheme.typography.labelMedium, color = Dim)
    }
}

@Composable
private fun TopTracksSlide(r: Recap, open: (DetailTarget) -> Unit) {
    if (LocalRecapMood.current.pick("tracksLayout", listOf(true, false))) StaggerTracks(r, open) else HeroTracks(r, open)
}

@Composable
private fun StaggerTracks(r: Recap, open: (DetailTarget) -> Unit) {
    val swatch = LocalSwatch.current
    val rows = r.topTracks.take(5)
    SlideColumn {
        Text(
            t("あなたのトップソング", "Your top songs"),
            style = MaterialTheme.typography.titleMedium,
            color = swatch.accent,
            modifier = Modifier.align(Alignment.CenterHorizontally).enter(0),
        )
        Spacer(Modifier.weight(1f))
        rows.forEachIndexed { i, row ->
            val size = if (i == 0) 104.dp else 72.dp
            Row(
                Modifier
                    .fillMaxWidth()
                    .enter(1 + i, fromScale = 0.6f)
                    .openOn(trackTarget(row), open),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("${i + 1}", style = MaterialTheme.typography.titleSmall, color = Dim, modifier = Modifier.width(22.dp))
                Artwork(row.id, row.title, size, imageUrl = row.imageUrl, modifier = Modifier.offset(x = (i % 2 * 10).dp))
                Spacer(Modifier.width(18.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        row.title,
                        fontSize = if (i == 0) 24.sp else 18.sp,
                        fontWeight = FontWeight.Black,
                        color = swatch.accent,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    row.subtitle?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Dim, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                }
            }
            Spacer(Modifier.height(if (i == 0) 10.dp else 4.dp))
        }
        Spacer(Modifier.weight(1f))
        Text(
            "TOP ${rows.size}",
            fontSize = 22.sp,
            fontWeight = FontWeight.Black,
            color = White,
            modifier = Modifier.align(Alignment.End).enter(7),
        )
    }
}

@Composable
private fun HeroTracks(r: Recap, open: (DetailTarget) -> Unit) {
    val en = isEnglish()
    val top = r.topTracks.first()
    SlideColumn {
        SlideHeader(t("トップソング", "Top songs"), if (en) "Your #1 song ${periodWord(r, true)}" else "${periodWord(r, false)}のトップソング")
        Spacer(Modifier.height(20.dp))
        Row(
            modifier = Modifier.fillMaxWidth().enter(2, fromScale = 0.75f).openOn(trackTarget(top), open),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Artwork(top.id, top.title, 132.dp, imageUrl = top.imageUrl, modifier = Modifier.floating(0))
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text("No.1", style = MaterialTheme.typography.labelLarge, color = LocalSwatch.current.accent, fontWeight = FontWeight.Black)
                Text(top.title, fontSize = 24.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold, color = White, maxLines = 3, overflow = TextOverflow.Ellipsis)
                top.subtitle?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = Dim, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                Spacer(Modifier.height(6.dp))
                Text(plays(countUp(top.plays.toLong()).toInt()), style = MaterialTheme.typography.titleMedium, color = White)
            }
        }
        Spacer(Modifier.height(16.dp))
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            val fit = (maxHeight / 56.dp).toInt().coerceIn(0, 9)
            Column {
                r.topTracks.drop(1).take(fit).forEachIndexed { i, row ->
                    RankLine(i + 2, row, ArtworkStyle.Square, 44.dp, row.subtitle, 3 + i, trackTarget(row), open)
                }
            }
        }
    }
}

@Composable
private fun TopAlbumsSlide(r: Recap, open: (DetailTarget) -> Unit) {
    val en = isEnglish()
    val top = r.topAlbums.first()
    SlideColumn(horizontalAlignment = Alignment.CenterHorizontally) {
        SlideHeader(t("トップアルバム", "Top albums"), if (en) "Albums on repeat" else "${periodWord(r, false)}によく聴いたアルバム", center = true)
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            val size = min(maxWidth * 0.72f, maxHeight * 0.62f)
            val spin = rememberInfiniteTransition(label = "vinyl").animateFloat(0f, 360f, infiniteRepeatable(tween(9_000, easing = androidx.compose.animation.core.LinearEasing)), label = "spin")
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.openOn(albumTarget(top), open)) {
                Box(contentAlignment = Alignment.CenterEnd, modifier = Modifier.enter(2, fromScale = 0.6f)) {
                    // ジャケットの後ろからレコードが少しのぞく
                    Box(
                        Modifier
                            .offset(x = size * 0.22f)
                            .size(size * 0.92f)
                            .graphicsLayer { rotationZ = spin.value }
                            .background(Brush.radialGradient(listOf(Color(0xFF333333), Color(0xFF0A0A0A), Color(0xFF222222), Color(0xFF050505))), CircleShape)
                            .border(1.dp, Color.White.copy(alpha = 0.12f), CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(Modifier.size(size * 0.28f).background(LocalSwatch.current.accent, CircleShape))
                    }
                    Artwork(top.id, top.title, size, imageUrl = top.imageUrl, modifier = Modifier.align(Alignment.Center))
                }
                Spacer(Modifier.height(14.dp))
                Text(
                    top.title, fontSize = 26.sp, lineHeight = 30.sp, fontWeight = FontWeight.Bold, color = White,
                    textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.enter(3),
                )
                Text(
                    "${top.subtitle.orEmpty()} ・ ${plays(countUp(top.plays.toLong()).toInt())}",
                    style = MaterialTheme.typography.bodyLarge, color = Dim, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.enter(4),
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
            r.topAlbums.drop(1).take(4).forEachIndexed { i, row ->
                Column(Modifier.weight(1f).enter(5 + i).openOn(albumTarget(row), open)) {
                    BoxWithConstraints(Modifier.fillMaxWidth().aspectRatio(1f)) {
                        Artwork(row.id, row.title, maxWidth, imageUrl = row.imageUrl)
                    }
                    Spacer(Modifier.height(6.dp))
                    Text("${i + 2}. ${row.title}", style = MaterialTheme.typography.labelMedium, color = White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(row.subtitle.orEmpty(), style = MaterialTheme.typography.labelSmall, color = Dim, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
private fun NewArtistsSlide(r: Recap, open: (DetailTarget) -> Unit) {
    val en = isEnglish()
    val news = r.newArtists ?: return
    SlideColumn {
        SlideHeader(t("新しい出会い", "New discoveries"), if (en) "Artists you heard for the first time" else "${periodWord(r, false)}に初めて聴いたアーティスト")
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.Bottom, modifier = Modifier.enter(2, fromScale = 0.7f)) {
            FitText(formatNumber(countUp(news.count.toLong())), style = HugeNumber, color = LocalSwatch.current.accent, modifier = Modifier.weight(1f, fill = false))
            Spacer(Modifier.width(6.dp))
            Text(t("組", "artists"), fontSize = 28.sp, fontWeight = FontWeight.Bold, color = White, modifier = Modifier.padding(bottom = 14.dp))
        }
        Spacer(Modifier.weight(1f))
        Text(t("なかでもよく聴いたのは", "The ones you played most"), style = MaterialTheme.typography.titleSmall, color = Dim, modifier = Modifier.enter(3))
        Spacer(Modifier.height(8.dp))
        news.top.forEachIndexed { i, artist ->
            val day = monthDay(dateOf(artist.firstTs), en)
            RankLine(
                rank = i + 1, row = artist.row, style = ArtworkStyle.Circle, artworkSize = 52.dp,
                subtitle = if (en) "First heard $day" else "${day}に出会う", order = 4 + i,
                target = DetailTarget.Artist(artist.row.id), open = open,
            )
        }
    }
}

@Composable
private fun TopDaySlide(r: Recap, open: (DetailTarget) -> Unit) {
    val en = isEnglish()
    val day = r.topDay ?: return
    val weekday = day.date.dayOfWeek.getDisplayName(java.time.format.TextStyle.FULL, if (en) Locale.ENGLISH else Locale.JAPAN)
    val minutes = countUp(day.totalMs / 60_000)
    SlideColumn {
        SlideHeader(t("いちばん聴いた日", "Your biggest day"), if (en) "The day you listened the most" else "${periodWord(r, false)}でいちばん音楽を聴いた日")
        Spacer(Modifier.weight(1f))
        FitText(monthDay(day.date, en), style = HugeNumber.copy(fontSize = 76.sp), color = LocalSwatch.current.accent, modifier = Modifier.enter(2, fromScale = 0.7f))
        Text(weekday, fontSize = 24.sp, fontWeight = FontWeight.Bold, color = White, modifier = Modifier.enter(3))
        Spacer(Modifier.height(10.dp))
        Text(
            "${minutesText(minutes * 60_000, en)} ・ ${plays(day.plays)}",
            style = MaterialTheme.typography.titleMedium, color = Dim, modifier = Modifier.enter(4),
        )
        Spacer(Modifier.weight(1f))
        if (day.topTracks.isNotEmpty()) {
            Text(t("この日よく聴いた曲", "On repeat that day"), style = MaterialTheme.typography.titleSmall, color = Dim, modifier = Modifier.enter(5))
            Spacer(Modifier.height(8.dp))
            day.topTracks.forEachIndexed { i, row ->
                RankLine(i + 1, row, ArtworkStyle.Square, 52.dp, row.subtitle, 6 + i, trackTarget(row), open)
            }
        }
    }
}

@Composable
private fun MonthlySlide(r: Recap) {
    val en = isEnglish()
    val values = r.monthlyMs ?: return
    val peak = values.indices.maxBy { values[it] }
    val max = values[peak].coerceAtLeast(1)
    val swatch = LocalSwatch.current
    val peakName = java.time.Month.of(peak + 1).getDisplayName(java.time.format.TextStyle.FULL, Locale.ENGLISH)
    SlideColumn {
        SlideHeader(t("月ごとの推移", "Month by month"), if (en) "$peakName was your peak" else "いちばん聴いたのは${peak + 1}月")
        Text(
            if (en) "${minutesText(values[peak], true)} (${values[peak] * 100 / r.totals.totalMs.coerceAtLeast(1)}% of the year)"
            else "${minutesText(values[peak], false)}（${periodWord(r, false)}全体の${values[peak] * 100 / r.totals.totalMs.coerceAtLeast(1)}%）",
            style = MaterialTheme.typography.titleMedium, color = Dim, modifier = Modifier.padding(top = 6.dp).enter(2),
        )
        Spacer(Modifier.height(28.dp))
        Row(modifier = Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            values.forEachIndexed { i, v ->
                val g = growth(450L + i * 70L)
                Column(Modifier.weight(1f).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .fillMaxHeight((v.toFloat() / max * g).coerceIn(0.012f, 1f))
                                .clip(RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp))
                                .background(
                                    if (i == peak) Brush.verticalGradient(listOf(swatch.accent, swatch.colors[1]))
                                    else Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.45f), Color.White.copy(alpha = 0.2f))),
                                ),
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "${i + 1}", style = MaterialTheme.typography.labelSmall,
                        color = if (i == peak) White else Dim, fontWeight = if (i == peak) FontWeight.Bold else null,
                    )
                }
            }
        }
        Spacer(Modifier.height(12.dp))
    }
}

private fun DayPart.headline(en: Boolean): String = if (en) when (this) {
    DayPart.MORNING -> "You're a morning listener"
    DayPart.DAYTIME -> "You listen most in the daytime"
    DayPart.NIGHT -> "Evenings are your time"
    DayPart.LATE_NIGHT -> "You come alive late at night"
} else when (this) {
    DayPart.MORNING -> "朝に聴くことが多い"
    DayPart.DAYTIME -> "昼に聴くことが多い"
    DayPart.NIGHT -> "夜に聴くことが多い"
    DayPart.LATE_NIGHT -> "深夜に聴くことが多い"
}

private fun DayPart.span(en: Boolean): String = when (this) {
    DayPart.MORNING -> if (en) "5–11 AM" else "5〜11時"
    DayPart.DAYTIME -> if (en) "11 AM–5 PM" else "11〜17時"
    DayPart.NIGHT -> if (en) "5–11 PM" else "17〜23時"
    DayPart.LATE_NIGHT -> if (en) "11 PM–5 AM" else "23〜5時"
}

@Composable
private fun DayPartSlide(r: Recap) {
    val en = isEnglish()
    val hourly = r.hourlyMs
    val total = hourly.sum().coerceAtLeast(1)
    val part = dominantPart(hourly)
    val shares = DayPart.entries.associateWith { p -> p.hours.sumOf { hourly.getOrElse(it) { 0L } } * 100f / total }
    val max = (hourly.maxOrNull() ?: 0L).coerceAtLeast(1)
    val swatch = LocalSwatch.current
    SlideColumn {
        SlideHeader(t("時間帯", "Time of day"), part.headline(en))
        Spacer(Modifier.weight(1f))
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.enter(2, fromScale = 0.6f)) {
            Box(Modifier.size(84.dp).floating(0).background(swatch.accent.copy(alpha = 0.22f), CircleShape), contentAlignment = Alignment.Center) {
                Icon(part.icon(), contentDescription = null, tint = swatch.accent, modifier = Modifier.size(48.dp))
            }
            Spacer(Modifier.width(18.dp))
            Column(Modifier.weight(1f, fill = false)) {
                Row(verticalAlignment = Alignment.Bottom) {
                    FitText(countUp(shares.getValue(part).roundToInt().toLong()).toString(), style = HugeNumber.copy(fontSize = 72.sp), modifier = Modifier.weight(1f, fill = false))
                    Text("%", fontSize = 28.sp, fontWeight = FontWeight.Bold, color = White, modifier = Modifier.padding(bottom = 12.dp))
                }
                Text(
                    if (en) "of plays in the ${dayPartLabel(part, true).lowercase()} (${part.span(true)})" else "が${part.label}（${part.span(false)}）の再生",
                    style = MaterialTheme.typography.bodyMedium, color = Dim,
                )
            }
        }
        Spacer(Modifier.height(32.dp))
        Row(modifier = Modifier.fillMaxWidth().height(150.dp), horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.Bottom) {
            hourly.forEachIndexed { h, v ->
                val g = growth(500L + h * 28L)
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight((v.toFloat() / max * g).coerceIn(0.02f, 1f))
                        .clip(RoundedCornerShape(topStart = 3.dp, topEnd = 3.dp))
                        .background(if (DayPart.of(h) == part) swatch.accent else Color.White.copy(alpha = 0.28f)),
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            (if (en) listOf("12AM", "6AM", "12PM", "6PM", "12AM") else listOf("0時", "6時", "12時", "18時", "24時")).forEach {
                Text(it, style = MaterialTheme.typography.labelSmall, color = Dim)
            }
        }
        Spacer(Modifier.weight(1f))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            DayPart.entries.forEachIndexed { i, p ->
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .enter(4 + i)
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (p == part) Color.White.copy(alpha = 0.22f) else Color.Black.copy(alpha = 0.22f))
                        .padding(vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(p.icon(), contentDescription = null, tint = White, modifier = Modifier.size(20.dp))
                    Text(dayPartLabel(p, en), style = MaterialTheme.typography.labelMedium, color = White, maxLines = 1)
                    Text("${shares.getValue(p).roundToInt()}%", style = MaterialTheme.typography.labelSmall, color = Dim)
                }
            }
        }
    }
}

@Composable
private fun GenresSlide(r: Recap) {
    val swatch = LocalSwatch.current
    SlideColumn {
        Text(
            t("あなたのトップジャンル", "Your top genres"),
            style = MaterialTheme.typography.titleMedium,
            color = swatch.accent,
            modifier = Modifier.align(Alignment.CenterHorizontally).enter(0),
        )
        Spacer(Modifier.weight(1f))
        Box(Modifier.fillMaxWidth().height(1.dp).background(swatch.accent.copy(alpha = 0.5f)))
        r.genres.forEachIndexed { i, genre ->
            val g = growth(500L + i * 120L)
            Column(Modifier.enter(1 + i, fromScale = 0.9f)) {
                Row(Modifier.padding(vertical = if (i == 0) 16.dp else 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("${i + 1}", style = MaterialTheme.typography.titleSmall, color = swatch.accent, modifier = Modifier.width(26.dp))
                    Text(
                        genre.name, color = if (i == 0) swatch.accent else White, fontWeight = FontWeight.Black,
                        fontSize = if (i == 0) 32.sp else 22.sp, lineHeight = if (i == 0) 36.sp else 26.sp,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
                    )
                    Text("${(genre.share * 100 * g).roundToInt()}%", style = MaterialTheme.typography.titleSmall, color = Dim)
                }
                Box(Modifier.fillMaxWidth().height(1.dp).background(swatch.accent.copy(alpha = 0.5f)))
            }
        }
        Spacer(Modifier.weight(1f))
    }
}

private fun PersonaKind.icon(): ImageVector = when (this) {
    PersonaKind.Devoted -> Icons.Rounded.Favorite
    PersonaKind.Explorer -> Icons.Rounded.Explore
    PersonaKind.Repeater -> Icons.Rounded.Repeat
    PersonaKind.Connoisseur -> Icons.Rounded.Headphones
}

@Composable
private fun PersonaSlide(r: Recap) {
    val en = isEnglish()
    val swatch = LocalSwatch.current
    val persona = remember(r, en) { personaOf(r, en) }
    val intro = LocalRecapMood.current.pick("persona", personaIntroLines(en))
    val glow = rememberInfiniteTransition(label = "glow").animateFloat(
        0.6f, 1f, infiniteRepeatable(tween(1_400, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "glowV",
    )
    SlideColumn(horizontalAlignment = Alignment.CenterHorizontally) {
        Spacer(Modifier.weight(1f))
        StaggeredText(intro, style = MaterialTheme.typography.titleMedium, color = swatch.soft)
        Spacer(Modifier.height(36.dp))
        Box(Modifier.enter(0, fromScale = 0.2f, baseDelay = 1_500).floating(0), contentAlignment = Alignment.Center) {
            Box(
                Modifier
                    .size(200.dp)
                    .graphicsLayer { alpha = glow.value }
                    .blur(40.dp)
                    .background(Brush.radialGradient(listOf(swatch.colors[0], swatch.colors[3], Color.Transparent)), CircleShape),
            )
            Box(
                Modifier
                    .size(132.dp)
                    .clip(CircleShape)
                    .background(swatch.accent)
                    .padding(4.dp)
                    .background(Color(0xFF151515), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(persona.kind.icon(), contentDescription = null, tint = swatch.accent, modifier = Modifier.size(64.dp))
            }
        }
        Spacer(Modifier.height(28.dp))
        Text(
            t("あなたの音楽ステータス", "Your listening status"),
            style = MaterialTheme.typography.labelLarge,
            color = Dim,
            modifier = Modifier.enter(0, baseDelay = 2_100),
        )
        Spacer(Modifier.height(4.dp))
        Text(
            persona.title,
            style = TextStyle(fontSize = 38.sp, lineHeight = 44.sp, fontWeight = FontWeight.Black),
            color = swatch.accent,
            textAlign = TextAlign.Center,
            modifier = Modifier.enter(1, fromScale = 0.5f, baseDelay = 2_100),
        )
        Spacer(Modifier.height(12.dp))
        Text(
            persona.description,
            style = MaterialTheme.typography.bodyLarge,
            color = Dim,
            textAlign = TextAlign.Center,
            modifier = Modifier.enter(2, baseDelay = 2_300),
        )
        Spacer(Modifier.weight(1f))
    }
}

@Composable
private fun MilestonesSlide(r: Recap, open: (DetailTarget) -> Unit) {
    val en = isEnglish()
    SlideColumn {
        SlideHeader(t("マイルストーン", "Milestones"), if (en) "Records you set ${periodWord(r, true)}" else "${periodWord(r, false)}に達成した記録")
        Spacer(Modifier.weight(1f))
        r.milestones.forEachIndexed { i, m ->
            val (target, seed, label, imageUrl, style) = when (m) {
                is RecapMilestone.TotalPlays -> MilestoneView(
                    m.trackUri?.takeIf { it.startsWith("spotify:") }?.let(DetailTarget::Track),
                    m.trackUri ?: m.trackName.orEmpty(), m.trackName.orEmpty(), m.imageUrl, ArtworkStyle.Square,
                )
                is RecapMilestone.ArtistPlays -> MilestoneView(DetailTarget.Artist(m.artist), m.artist, m.artist, m.imageUrl, ArtworkStyle.Circle)
            }
            val date = monthDay(dateOf(m.ts), en)
            val (title, detail) = when (m) {
                is RecapMilestone.TotalPlays ->
                    (if (en) "Your ${formatNumber(m.count)}th play" else "通算${formatNumber(m.count)}回目の再生") to
                        "$date ・ ${m.trackName.orEmpty()}${m.artistName?.let { " — $it" }.orEmpty()}"
                is RecapMilestone.ArtistPlays ->
                    (if (en) "${formatNumber(m.count)} plays of ${m.artist}" else "${m.artist}を通算${formatNumber(m.count)}回再生") to
                        (if (en) "Reached on $date" else "${date}に達成")
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 6.dp)
                    .enter(2 + i)
                    .openOn(target, open)
                    .clip(RoundedCornerShape(20.dp))
                    .background(Color.Black.copy(alpha = 0.3f))
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box {
                    Artwork(seed, label, 56.dp, style = style, imageUrl = imageUrl)
                    Box(
                        Modifier.align(Alignment.BottomEnd).offset(6.dp, 6.dp).size(24.dp).background(LocalSwatch.current.accent, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Rounded.EmojiEvents, contentDescription = null, tint = Color.Black, modifier = Modifier.size(15.dp))
                    }
                }
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleMedium, color = White, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(detail, style = MaterialTheme.typography.bodySmall, color = Dim, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        Spacer(Modifier.weight(1f))
    }
}

private data class MilestoneView(
    val target: DetailTarget?,
    val seed: String,
    val label: String,
    val imageUrl: String?,
    val style: ArtworkStyle,
)

@Composable
private fun InterludeSlide() {
    val en = isEnglish()
    val line = LocalRecapMood.current.pick("interlude", interludeLines(en))
    val zoom = remember { Animatable(0.7f) }
    LaunchedEffect(Unit) { zoom.animateTo(1.06f, tween(3_200, easing = FastOutSlowInEasing)) }
    Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        StaggeredText(
            line,
            style = TextStyle(fontSize = 34.sp, lineHeight = 42.sp, fontWeight = FontWeight.Black),
            color = LocalSwatch.current.soft,
            perChar = 45,
            modifier = Modifier.graphicsLayer {
                scaleX = zoom.value
                scaleY = zoom.value
            },
        )
    }
}
