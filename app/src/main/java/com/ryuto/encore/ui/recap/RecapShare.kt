package com.ryuto.encore.ui.recap

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.NightsStay
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.WbTwilight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import com.ryuto.encore.data.db.RankRow
import com.ryuto.encore.domain.recap.DayPart
import com.ryuto.encore.domain.recap.Recap
import com.ryuto.encore.ui.components.Artwork
import com.ryuto.encore.ui.components.ArtworkStyle
import com.ryuto.encore.ui.components.EncoreLogo
import com.ryuto.encore.ui.components.PillButton
import com.ryuto.encore.ui.components.formatNumber
import com.ryuto.encore.ui.components.pressable
import com.ryuto.encore.ui.history.shareLayerAsImage
import kotlinx.coroutines.launch
import kotlin.math.absoluteValue

internal fun DayPart.icon(): ImageVector = when (this) {
    DayPart.MORNING -> Icons.Rounded.WbTwilight
    DayPart.DAYTIME -> Icons.Rounded.LightMode
    DayPart.NIGHT -> Icons.Rounded.NightsStay
    DayPart.LATE_NIGHT -> Icons.Rounded.Bedtime
}

private enum class ShareCard { Summary, Highlights, Persona }

@Composable
internal fun ShareCarouselSlide(r: Recap, onRestart: () -> Unit) {
    val en = isEnglish()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val mood = LocalRecapMood.current
    val cards = remember(r) {
        buildList {
            add(ShareCard.Summary)
            if (r.topTracks.isNotEmpty() || r.topAlbums.isNotEmpty()) add(ShareCard.Highlights)
            add(ShareCard.Persona)
        }
    }
    val swatches = remember(mood) { Swatch.All.shuffled(kotlin.random.Random(mood.seed + 7)) }
    val layers = List(cards.size) { rememberGraphicsLayer() }
    val pager = rememberPagerState { cards.size }
    val label = periodLabel(r, en)

    Column(
        Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(top = 72.dp, bottom = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            t("音楽でふり返るあなたの${periodWord(r, false)}", "Your $label in music"),
            style = MaterialTheme.typography.titleSmall,
            color = LocalSwatch.current.accent,
            modifier = Modifier.enter(0),
        )
        Spacer(Modifier.height(12.dp))
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            val cardWidth = min(maxWidth - 72.dp, maxHeight * 0.62f)
            HorizontalPager(
                state = pager,
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = (maxWidth - cardWidth) / 2),
                pageSpacing = 14.dp,
                modifier = Modifier.fillMaxWidth().enter(1, fromScale = 0.8f),
            ) { page ->
                val offset = (pager.currentPage - page + pager.currentPageOffsetFraction).absoluteValue
                Box(
                    Modifier
                        .graphicsLayer {
                            val s = 1f - offset.coerceAtMost(1f) * 0.1f
                            scaleX = s
                            scaleY = s
                            alpha = 1f - offset.coerceAtMost(1f) * 0.35f
                        }
                        .capture(layers[page]),
                ) {
                    val swatch = swatches[page % swatches.size]
                    when (cards[page]) {
                        ShareCard.Summary -> SummaryShareCard(r, swatch, cardWidth)
                        ShareCard.Highlights -> HighlightsShareCard(r, swatch, cardWidth)
                        ShareCard.Persona -> PersonaShareCard(r, swatch, cardWidth)
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            cards.indices.forEach { i ->
                val c by animateColorAsState(if (i == pager.currentPage) Color.White else Color.White.copy(alpha = 0.3f), label = "dot")
                Box(Modifier.size(if (i == pager.currentPage) 18.dp else 6.dp, 6.dp).clip(CircleShape).background(c))
            }
        }
        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically, modifier = Modifier.enter(3)) {
            Row(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.16f))
                    .pressable(onClick = onRestart, role = Role.Button)
                    .padding(horizontal = 18.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.Replay, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(t("もう一度見る", "Replay"), style = MaterialTheme.typography.labelLarge, color = Color.White)
            }
            val shareTitle = t("${label}のリキャップ", "My $label Recap")
            val chooser = t("リキャップを共有", "Share recap")
            PillButton(t("このカードをシェア", "Share this card"), onClick = {
                scope.launch { shareLayerAsImage(context, layers[pager.currentPage], shareTitle, chooser) }
            })
        }
        Spacer(Modifier.height(8.dp))
        Text(
            t("スワイプしてほかのカードも", "Swipe for more cards"),
            style = MaterialTheme.typography.labelSmall,
            color = Color.White.copy(alpha = 0.55f),
        )
    }
}

internal fun Modifier.capture(layer: GraphicsLayer): Modifier = drawWithContent {
    layer.record { this@drawWithContent.drawContent() }
    drawLayer(layer)
}

@Composable
private fun CardShell(swatch: Swatch, width: androidx.compose.ui.unit.Dp, art: @Composable () -> Unit, body: @Composable () -> Unit) {
    val en = isEnglish()
    Column(
        Modifier
            .width(width)
            .clip(RoundedCornerShape(26.dp))
            .background(Color(0xFF161616)),
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(1.25f).clip(RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp))) {
            art()
        }
        Column(Modifier.padding(horizontal = 18.dp, vertical = 14.dp)) {
            body()
            Spacer(Modifier.height(14.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                EncoreLogo(18.dp, color = swatch.accent)
                Spacer(Modifier.width(8.dp))
                Text("Encore", fontSize = 13.sp, fontWeight = FontWeight.Black, color = Color.White)
                Spacer(Modifier.weight(1f))
                Text(if (en) "ENCORE RECAP" else "ENCORE リキャップ", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = swatch.accent)
            }
        }
    }
}

@Composable
private fun Label(text: String) {
    Text(text, fontSize = 10.sp, color = Color.White.copy(alpha = 0.6f), maxLines = 1)
}

@Composable
private fun Value(text: String, swatch: Swatch, big: Boolean = false) {
    Text(
        text,
        fontSize = if (big) 26.sp else 15.sp,
        lineHeight = if (big) 30.sp else 19.sp,
        fontWeight = FontWeight.Black,
        color = swatch.accent,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun NumberedList(title: String, items: List<String>, swatch: Swatch, modifier: Modifier = Modifier) {
    Column(modifier) {
        Label(title)
        Spacer(Modifier.height(3.dp))
        items.forEachIndexed { i, s ->
            Text(
                "${i + 1} $s",
                fontSize = 13.sp,
                lineHeight = 17.sp,
                fontWeight = FontWeight.Bold,
                color = if (i == 0) swatch.accent else Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun SummaryShareCard(r: Recap, swatch: Swatch, width: androidx.compose.ui.unit.Dp) {
    val en = isEnglish()
    val top = r.topArtists.firstOrNull()
    CardShell(
        swatch,
        width,
        art = {
            RecapBackdrop(BackdropStyle.Liquid, swatch, animate = false)
            if (top != null) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Artwork(top.id, top.title, width * 0.46f, imageUrl = top.imageUrl, modifier = Modifier.graphicsLayer { rotationZ = -3f })
                }
            }
        },
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            NumberedList(t("トップアーティスト", "Top Artists"), r.topArtists.take(5).map { it.title }, swatch, Modifier.weight(1f))
            NumberedList(t("トップソング", "Top Songs"), r.topTracks.take(5).map { it.title }, swatch, Modifier.weight(1f))
        }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f)) {
                Label(t("合計再生時間（分）", "Minutes listened"))
                Value(formatNumber(r.totals.totalMs / 60_000), swatch, big = true)
            }
            Column(Modifier.weight(1f)) {
                val genre = r.genres.firstOrNull()?.name
                Label(if (genre != null) t("トップジャンル", "Top Genre") else t("再生回数", "Plays"))
                Value(genre ?: formatNumber(r.totals.plays), swatch, big = true)
            }
        }
    }
}

@Composable
private fun HighlightsShareCard(r: Recap, swatch: Swatch, width: androidx.compose.ui.unit.Dp) {
    val en = isEnglish()
    val collage: List<RankRow> = (r.topAlbums.take(2) + r.topTracks.take(2)).distinctBy { it.imageUrl ?: it.id }.take(4)
    CardShell(
        swatch,
        width,
        art = {
            RecapBackdrop(BackdropStyle.Rings, swatch, animate = false)
            val spots = listOf(Triple(-0.2f, -0.12f, -6f), Triple(0.18f, -0.16f, 5f), Triple(-0.14f, 0.16f, 4f), Triple(0.2f, 0.14f, -4f))
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                collage.forEachIndexed { i, row ->
                    val (x, y, rot) = spots[i]
                    Artwork(
                        row.id, row.title, width * 0.36f, imageUrl = row.imageUrl,
                        modifier = Modifier
                            .offset(width * x, width * 0.8f * y)
                            .graphicsLayer { rotationZ = rot },
                    )
                }
            }
        },
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            r.topArtists.firstOrNull()?.let {
                Column(Modifier.weight(1f)) {
                    Label(t("トップアーティスト", "Top Artist"))
                    Value(it.title, swatch)
                    Label(if (en) "${formatNumber(it.plays)} plays" else "${formatNumber(it.plays)}回再生")
                }
            }
            r.topTracks.firstOrNull()?.let {
                Column(Modifier.weight(1f)) {
                    Label(t("トップソング", "Top Song"))
                    Value(it.title, swatch)
                    Label(if (en) "${formatNumber(it.plays)} plays" else "${formatNumber(it.plays)}回再生")
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f)) {
                val album = r.topAlbums.firstOrNull()
                Label(t("トップアルバム", "Top Album"))
                Value(album?.title ?: "—", swatch)
                if (album != null) Label(minutesText(album.totalMs, en))
            }
            Column(Modifier.weight(1f)) {
                Label(t("聴いた日数", "Days listened"))
                Value(if (en) "${r.totals.days} days" else "${r.totals.days}日", swatch)
                Label(if (en) "${formatNumber(r.totals.tracks)} songs" else "${formatNumber(r.totals.tracks)}曲")
            }
        }
    }
}

@Composable
private fun PersonaShareCard(r: Recap, swatch: Swatch, width: androidx.compose.ui.unit.Dp) {
    val en = isEnglish()
    val persona = remember(r, en) { personaOf(r, en) }
    val total = r.hourlyMs.sum().coerceAtLeast(1)
    val partShare = persona.part.hours.sumOf { r.hourlyMs.getOrElse(it) { 0L } } * 100 / total
    CardShell(
        swatch,
        width,
        art = {
            RecapBackdrop(BackdropStyle.Swirl, swatch, animate = false)
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Box(
                    Modifier
                        .size(width * 0.34f)
                        .border(3.dp, Color.White.copy(alpha = 0.85f), CircleShape)
                        .background(Color.Black.copy(alpha = 0.35f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(persona.part.icon(), contentDescription = null, tint = Color.White, modifier = Modifier.size(width * 0.16f))
                }
            }
        },
    ) {
        Label(t("音楽ステータス", "Listening status"))
        Value(persona.title, swatch, big = true)
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f)) {
                Label(t("よく聴く時間帯", "Peak time"))
                Value("${dayPartLabel(persona.part, en)} $partShare%", swatch)
            }
            Column(Modifier.weight(1f)) {
                Label(t("いちばん聴いた日", "Biggest day"))
                Value(r.topDay?.let { monthDay(it.date, en) } ?: "—", swatch)
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f)) {
                Label(t("アーティスト数", "Artists"))
                Value(formatNumber(r.totals.artists), swatch)
            }
            Column(Modifier.weight(1f)) {
                Label(t("新しい出会い", "New artists"))
                Value(r.newArtists?.count?.let(::formatNumber) ?: "—", swatch)
            }
        }
    }
}

@Composable
internal fun ShareFab(onClick: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier
            .clip(CircleShape)
            .background(Color.White)
            .pressable(onClick = onClick, pressedScale = 0.9f, role = Role.Button)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.Share, contentDescription = null, tint = Color.Black, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text(t("シェア", "Share"), style = MaterialTheme.typography.labelLarge, color = Color.Black)
    }
}
