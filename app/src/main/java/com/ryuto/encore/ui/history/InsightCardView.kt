package com.ryuto.encore.ui.history

import com.ryuto.encore.i18n.tr
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.ryuto.encore.domain.detail.DetailTarget
import com.ryuto.encore.domain.insight.CardImages
import com.ryuto.encore.domain.insight.CardRow
import com.ryuto.encore.domain.insight.InsightCard
import com.ryuto.encore.domain.insight.InsightLayout
import com.ryuto.encore.domain.insight.InsightType
import com.ryuto.encore.ui.components.Artwork
import com.ryuto.encore.ui.components.ArtworkStyle
import com.ryuto.encore.ui.components.maxWidthFraction
import com.ryuto.encore.ui.components.pressGesture
import com.ryuto.encore.ui.components.pressable
import com.ryuto.encore.ui.components.rememberPressState
import androidx.compose.ui.util.lerp
import com.ryuto.encore.ui.components.seedColors
import com.ryuto.encore.ui.theme.EncoreColors
import kotlinx.coroutines.launch

class CardActions(
    val onPin: () -> Unit,
    val onSave: () -> Unit,
    val onDismiss: () -> Unit,
)

typealias OpenDetail = (DetailTarget, String?) -> Unit

private val CardShape = RoundedCornerShape(24.dp)
private val White = Color.White

/** keyPrefix は共有要素キーの接頭辞。同じ画面に同じカードが2枚出るとき（ホームのカルーセルとシートなど）に分ける。 */
@Composable
fun InsightCardView(
    card: InsightCard,
    images: CardImages,
    onOpenDetail: OpenDetail,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    keyPrefix: String = "history",
    actions: CardActions? = null,
    onClick: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val layer = rememberGraphicsLayer()
    var menuOpen by remember { mutableStateOf(false) }

    val open: (DetailTarget) -> Unit = { target -> onOpenDetail(target, sharedKey(keyPrefix, card, target)) }
    val primary: DetailTarget? = card.data.trackUri?.let { DetailTarget.Track(it) } ?: card.data.artistName?.let { DetailTarget.Artist(it) }
    val click = onClick ?: primary?.let { { open(it) } }

    Box(
        modifier
            .cardPress(
                onClick = click,
                onLongClick = actions?.let {
                    {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        menuOpen = true
                    }
                },
            )
            .recordInto(layer),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(CardShape)
                .background(cardBrush(card))
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.35f))))
                .padding(if (compact) 16.dp else 20.dp),
        ) {
            CardHeader(card, showMore = actions != null, onMore = { menuOpen = true })
            Spacer(Modifier.height(if (compact) 10.dp else 14.dp))
            when (card.type.layout) {
                InsightLayout.HERO -> HeroBody(card, images, compact, keyPrefix, open)
                InsightLayout.TRACK -> TrackBody(card, images, compact, keyPrefix, open)
                InsightLayout.RANKING -> RankingBody(card, images, compact, keyPrefix, open)
                InsightLayout.TIMELINE -> TimelineBody(card, images, compact, keyPrefix, open)
            }
            Spacer(Modifier.height(if (compact) 12.dp else 18.dp))
            Text(
                card.entity.title,
                style = if (compact) MaterialTheme.typography.titleMedium else MaterialTheme.typography.headlineSmall,
                color = White,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                card.entity.body,
                style = MaterialTheme.typography.bodyMedium,
                color = White.copy(alpha = 0.86f),
                maxLines = if (compact) 3 else 5,
                overflow = TextOverflow.Ellipsis,
            )
        }

        if (actions != null) {
            Box(Modifier.align(Alignment.TopEnd).padding(top = 44.dp, end = 12.dp)) {
                CardMenu(
                    expanded = menuOpen,
                    onClose = { menuOpen = false },
                    card = card,
                    actions = actions,
                    onShare = { scope.launch { shareLayerAsImage(context, layer, card.entity.title, tr("カードを共有", "Share card")) } },
                )
            }
        }
    }
}

fun sharedKey(prefix: String, card: InsightCard, target: DetailTarget) = "$prefix|${card.id}|${target.key}"

private fun Modifier.recordInto(layer: GraphicsLayer): Modifier = drawWithContent {
    layer.record { this@drawWithContent.drawContent() }
    drawLayer(layer)
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Modifier.cardPress(onClick: (() -> Unit)?, onLongClick: (() -> Unit)?, pressedScale: Float = 0.97f): Modifier {
    if (onClick == null && onLongClick == null) return this
    val press = rememberPressState()
    return this
        .graphicsLayer {
            val scale = lerp(1f, pressedScale, press.value)
            scaleX = scale
            scaleY = scale
        }
        .pressGesture(press)
        .combinedClickable(
            interactionSource = null,
            indication = null,
            onLongClick = onLongClick,
            onClick = { onClick?.invoke() },
        )
}

private val greenBrushes = listOf(
    listOf(Color(0xFF1DB954), Color(0xFF0E6B33), Color(0xFF0B2516)),
    listOf(Color(0xFF1ED760), Color(0xFF127A5B), Color(0xFF0A1F2A)),
    listOf(Color(0xFF2FA35E), Color(0xFF1C4D3A), Color(0xFF121212)),
    listOf(Color(0xFF4FC97A), Color(0xFF0F5E4B), Color(0xFF14241D)),
)

internal fun cardBrush(card: InsightCard): Brush {
    val hash = card.id.hashCode() and 0x7fffffff
    return when (card.type.layout) {
        InsightLayout.HERO, InsightLayout.TIMELINE -> Brush.linearGradient(greenBrushes[hash % greenBrushes.size])
        else -> {
            val (top, bottom) = seedColors(card.data.trackUri ?: card.data.artistName ?: card.id)
            Brush.linearGradient(listOf(top, bottom, Color(0xFF121212)))
        }
    }
}

@Composable
private fun CardHeader(card: InsightCard, showMore: Boolean, onMore: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            card.type.label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = White.copy(alpha = 0.78f),
            modifier = Modifier.weight(1f),
            maxLines = 1,
        )
        if (card.entity.pinned) {
            Icon(Icons.Rounded.PushPin, contentDescription = tr("ピン留め中", "Pinned"), tint = White.copy(alpha = 0.85f), modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
        }
        if (card.entity.aiGenerated) {
            AiBadge()
            Spacer(Modifier.width(6.dp))
        }
        if (showMore) {
            Box(
                Modifier
                    .size(28.dp)
                    .background(White.copy(alpha = 0.16f), CircleShape)
                    .pressable(onClick = onMore, pressedScale = 0.85f, role = Role.Button),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.MoreHoriz, contentDescription = tr("メニュー", "Menu"), tint = White, modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
fun AiBadge(modifier: Modifier = Modifier) {
    Row(
        modifier
            .background(White.copy(alpha = 0.18f), CircleShape)
            .padding(horizontal = 7.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = White, modifier = Modifier.size(11.dp))
        Spacer(Modifier.width(3.dp))
        Text("AI", color = White, fontSize = 11.sp, fontWeight = FontWeight.Bold, lineHeight = 13.sp)
    }
}

@Composable
private fun CardMenu(expanded: Boolean, onClose: () -> Unit, card: InsightCard, actions: CardActions, onShare: () -> Unit) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onClose,
        shape = RoundedCornerShape(14.dp),
        containerColor = EncoreColors.SurfaceHigh,
    ) {
        MenuItem(
            if (card.entity.pinned) tr("ピン留めを解除", "Unpin") else tr("ピン留め", "Pin"),
            if (card.entity.pinned) Icons.Outlined.PushPin else Icons.Rounded.PushPin,
        ) { onClose(); actions.onPin() }
        MenuItem(
            if (card.entity.saved) tr("保存を解除", "Remove from Saved") else tr("保存", "Save"),
            if (card.entity.saved) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
        ) { onClose(); actions.onSave() }
        MenuItem(tr("画像として共有", "Share as Image"), Icons.Rounded.IosShare) { onClose(); onShare() }
        HorizontalDivider(color = EncoreColors.Hairline)
        MenuItem(tr("非表示", "Hide"), Icons.Rounded.VisibilityOff, EncoreColors.Down) { onClose(); actions.onDismiss() }
    }
}

@Composable
private fun MenuItem(label: String, icon: ImageVector, color: Color = EncoreColors.TextPrimary, onClick: () -> Unit) {
    DropdownMenuItem(
        text = { Text(label, color = color, style = MaterialTheme.typography.bodyLarge) },
        trailingIcon = { Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(20.dp)) },
        onClick = onClick,
    )
}

private fun heroStyle(compact: Boolean) = TextStyle(
    fontSize = if (compact) 52.sp else 76.sp,
    lineHeight = 1.03.em,
    fontWeight = FontWeight.Black,
    letterSpacing = if (compact) (-1.5).sp else (-2.5).sp,
)

@Composable
private fun HeroNumber(hero: String, unit: String?, compact: Boolean, scale: Float = 1f) {
    Row(verticalAlignment = Alignment.Bottom) {
        val base = heroStyle(compact)
        val size = base.fontSize * scale
        Text(
            hero,
            style = base.copy(fontSize = size),
            color = White,
            maxLines = 1,
            autoSize = TextAutoSize.StepBased(minFontSize = size * 0.4f, maxFontSize = size, stepSize = 2.sp),
            modifier = Modifier.weight(1f, fill = false),
        )
        if (unit != null) {
            Spacer(Modifier.width(4.dp))
            Text(
                unit,
                style = (if (compact) MaterialTheme.typography.titleSmall else MaterialTheme.typography.titleLarge).copy(lineBreak = LineBreak.Heading),
                color = White,
                modifier = Modifier.maxWidthFraction(0.6f).padding(bottom = if (compact) 6.dp else 10.dp),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun Eyebrow(text: String?, compact: Boolean) {
    if (text.isNullOrBlank()) return
    Text(
        text,
        style = if (compact) MaterialTheme.typography.labelLarge else MaterialTheme.typography.titleSmall,
        color = White.copy(alpha = 0.9f),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun Caption(text: String?) {
    if (text.isNullOrBlank()) return
    Text(text, style = MaterialTheme.typography.bodyMedium, color = White.copy(alpha = 0.78f), maxLines = 2, overflow = TextOverflow.Ellipsis)
}

@Composable
private fun HeroBody(card: InsightCard, images: CardImages, compact: Boolean, prefix: String, open: (DetailTarget) -> Unit) {
    val d = card.data
    Eyebrow(d.eyebrow, compact)
    if (d.hero != null) HeroNumber(d.hero, d.heroUnit, compact)
    Caption(d.caption)
    if (d.rows.isNotEmpty() && d.rows.all { it.ratio == null && it.trackUri == null }) {
        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            d.rows.take(if (compact) 2 else 3).forEach { row ->
                Column(Modifier.weight(1f, fill = false)) {
                    Text(row.title, style = MaterialTheme.typography.titleMedium, color = White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        row.subtitle?.let { "${row.label}${tr("・", " · ")}$it" } ?: row.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = White.copy(alpha = 0.72f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
    val target = d.trackUri?.let { DetailTarget.Track(it) } ?: d.artistName?.let { DetailTarget.Artist(it) }
    if (target != null && (d.trackName != null || card.type == InsightType.LOYAL_ARTIST)) {
        Spacer(Modifier.height(14.dp))
        MediaChip(card, target, d.trackName ?: d.artistName.orEmpty(), if (d.trackName != null) d.artistName else tr("アーティスト", "Artist"), images, prefix, open)
    }
}

@Composable
private fun MediaChip(
    card: InsightCard,
    target: DetailTarget,
    title: String,
    subtitle: String?,
    images: CardImages,
    prefix: String,
    open: (DetailTarget) -> Unit,
) {
    val isArtist = target is DetailTarget.Artist
    Row(
        Modifier
            .clip(RoundedCornerShape(14.dp))
            .background(Color.Black.copy(alpha = 0.22f))
            .pressable(onClick = { open(target) }, pressedScale = 0.96f)
            .padding(8.dp)
            .padding(end = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Artwork(
            seed = targetSeed(target),
            label = title,
            size = 40.dp,
            style = if (isArtist) ArtworkStyle.Circle else ArtworkStyle.Square,
            imageUrl = imageFor(target, images),
            sharedKey = sharedKey(prefix, card, target),
        )
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f, fill = false)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = White, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (!subtitle.isNullOrBlank()) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = White.copy(alpha = 0.75f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

private fun targetSeed(target: DetailTarget) = when (target) {
    is DetailTarget.Track -> target.uri
    is DetailTarget.Artist -> target.name
    is DetailTarget.Album -> "${target.artist}\u0001${target.album}"
    is DetailTarget.Show -> target.name
}

private fun imageFor(target: DetailTarget, images: CardImages): String? = when (target) {
    is DetailTarget.Track -> images.track(target.uri)
    is DetailTarget.Artist -> images.artist(target.name)
    else -> null
}

private fun CardRow.target(): DetailTarget? = trackUri?.let { DetailTarget.Track(it) } ?: artistName?.let { DetailTarget.Artist(it) }

@Composable
private fun TrackBody(card: InsightCard, images: CardImages, compact: Boolean, prefix: String, open: (DetailTarget) -> Unit) {
    val d = card.data
    val target = d.trackUri?.let { DetailTarget.Track(it) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        val art = if (compact) 84.dp else 116.dp
        Artwork(
            seed = d.trackUri ?: d.trackName ?: card.id,
            label = d.trackName.orEmpty(),
            size = art,
            imageUrl = images.track(d.trackUri),
            sharedKey = target?.let { sharedKey(prefix, card, it) },
            modifier = Modifier.pressable(onClick = { target?.let(open) }, enabled = target != null),
        )
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Eyebrow(d.eyebrow, compact)
            if (d.hero != null) HeroNumber(d.hero, d.heroUnit, compact, scale = 0.62f)
            Caption(d.caption)
        }
    }
    if (d.trackName != null) {
        Spacer(Modifier.height(12.dp))
        Text(
            d.trackName,
            style = if (compact) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge,
            color = White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.pressable(onClick = { target?.let(open) }, enabled = target != null, pressedScale = 0.98f),
        )
        if (d.artistName != null) {
            Text(
                d.artistName,
                style = MaterialTheme.typography.bodyMedium,
                color = White.copy(alpha = 0.78f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.pressable(onClick = { open(DetailTarget.Artist(d.artistName)) }, pressedScale = 0.98f),
            )
        }
    }
    if (!compact && d.rows.isNotEmpty()) {
        Spacer(Modifier.height(10.dp))
        d.rows.take(3).forEach { RankLine(card, it, images, prefix, open, small = true) }
    }
}

@Composable
private fun RankLine(card: InsightCard, row: CardRow, images: CardImages, prefix: String, open: (DetailTarget) -> Unit, small: Boolean = false) {
    val target = row.target()
    Row(
        Modifier
            .fillMaxWidth()
            .pressable(onClick = { target?.let(open) }, enabled = target != null, pressedScale = 0.98f)
            .padding(vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            row.label,
            style = if (small) MaterialTheme.typography.titleSmall else MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Black,
            color = White.copy(alpha = 0.9f),
            maxLines = 1,
            modifier = Modifier.widthIn(min = if (small) 22.dp else 28.dp).padding(end = 2.dp),
        )
        if (target != null) {
            Artwork(
                seed = targetSeed(target),
                label = row.title,
                size = if (small) 36.dp else 44.dp,
                imageUrl = imageFor(target, images),
                sharedKey = sharedKey(prefix, card, target),
            )
            Spacer(Modifier.width(10.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(row.title, style = MaterialTheme.typography.titleSmall, color = White, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (row.subtitle != null) {
                Text(row.subtitle, style = MaterialTheme.typography.bodySmall, color = White.copy(alpha = 0.72f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (row.value != null) {
            Spacer(Modifier.width(8.dp))
            Text(row.value, style = MaterialTheme.typography.labelMedium, color = White.copy(alpha = 0.8f), maxLines = 1)
        }
    }
}

@Composable
private fun RankingBody(card: InsightCard, images: CardImages, compact: Boolean, prefix: String, open: (DetailTarget) -> Unit) {
    val d = card.data
    Text(
        d.eyebrow.orEmpty(),
        style = if (compact) MaterialTheme.typography.titleLarge else MaterialTheme.typography.headlineMedium,
        color = White,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
    )
    Spacer(Modifier.height(10.dp))
    d.rows.take(if (compact) 3 else 5).forEachIndexed { i, row ->
        RankLine(card, row, images, prefix, open, small = compact || i > 0)
    }
}

@Composable
private fun TimelineBody(card: InsightCard, images: CardImages, compact: Boolean, prefix: String, open: (DetailTarget) -> Unit) {
    val d = card.data
    Eyebrow(d.eyebrow, compact)
    if (d.hero != null) HeroNumber(d.hero, d.heroUnit, compact)
    Caption(d.caption)
    if (d.rows.isEmpty()) return
    Spacer(Modifier.height(14.dp))
    if (d.rows.any { it.ratio != null }) {
        BarChart(d.rows, compact)
    } else {
        Timeline(card, d.rows.take(if (compact) 3 else 6), images, prefix, open)
    }
}

@Composable
private fun BarChart(rows: List<CardRow>, compact: Boolean) {
    val shown = rows.takeLast(if (compact) 8 else 12)
    val peak = shown.maxOf { it.ratio ?: 0f }.coerceAtLeast(0.0001f)
    Row(
        Modifier
            .fillMaxWidth()
            .height(if (compact) 72.dp else 104.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        shown.forEachIndexed { i, row ->
            val highlight = i == shown.lastIndex || row.ratio == peak
            Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.Bottom, horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .fillMaxHeight(((row.ratio ?: 0f) / peak).coerceIn(0.04f, 1f))
                            .clip(RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp))
                            .background(if (highlight) White else White.copy(alpha = 0.35f)),
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text("'" + row.label.takeLast(2), fontSize = 10.sp, color = White.copy(alpha = 0.75f), maxLines = 1)
            }
        }
    }
}

@Composable
private fun Timeline(card: InsightCard, rows: List<CardRow>, images: CardImages, prefix: String, open: (DetailTarget) -> Unit) {
    Column {
        rows.forEachIndexed { i, row ->
            val target = row.target()
            Row(
                Modifier
                    .fillMaxWidth()
                    .pressable(onClick = { target?.let(open) }, enabled = target != null, pressedScale = 0.98f),
            ) {
                Text(
                    row.label,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = White.copy(alpha = 0.85f),
                    modifier = Modifier.width(52.dp).padding(top = 10.dp),
                    maxLines = 1,
                    autoSize = TextAutoSize.StepBased(minFontSize = 8.sp, maxFontSize = MaterialTheme.typography.labelMedium.fontSize),
                )
                Column(Modifier.width(14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.width(1.5.dp).height(12.dp).background(if (i == 0) Color.Transparent else White.copy(alpha = 0.3f)))
                    Box(Modifier.size(8.dp).background(White, CircleShape))
                    Box(Modifier.width(1.5.dp).height(34.dp).background(if (i == rows.lastIndex) Color.Transparent else White.copy(alpha = 0.3f)))
                }
                Spacer(Modifier.width(10.dp))
                if (target != null) {
                    Artwork(
                        seed = targetSeed(target),
                        label = row.title,
                        size = 38.dp,
                        imageUrl = imageFor(target, images),
                        sharedKey = sharedKey(prefix, card, target),
                        modifier = Modifier.padding(top = 6.dp),
                    )
                    Spacer(Modifier.width(10.dp))
                }
                Column(Modifier.weight(1f).padding(top = 6.dp)) {
                    Text(row.title, style = MaterialTheme.typography.titleSmall, color = White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val sub = listOfNotNull(row.subtitle, row.value.takeIf { target == null }).joinToString(tr("・", " · "))
                    if (sub.isNotEmpty()) {
                        Text(sub, style = MaterialTheme.typography.bodySmall, color = White.copy(alpha = 0.72f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}
