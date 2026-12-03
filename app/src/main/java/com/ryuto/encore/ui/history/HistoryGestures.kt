package com.ryuto.encore.ui.history

import com.ryuto.encore.i18n.tr
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkRemove
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ryuto.encore.domain.insight.CardImages
import com.ryuto.encore.domain.insight.InsightCard
import com.ryuto.encore.ui.components.Artwork
import com.ryuto.encore.ui.components.ArtworkStyle
import com.ryuto.encore.ui.theme.EncoreColors
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun SwipeActionsBox(
    pinned: Boolean,
    saved: Boolean,
    onSwipeRight: () -> Unit,
    onSwipeLeft: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val offset = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    var width by remember { mutableIntStateOf(1) }
    var armed by remember { mutableIntStateOf(0) }
    val threshold = width * THRESHOLD_FRACTION

    Box(modifier.onSizeChanged { width = it.width.coerceAtLeast(1) }) {
        Row(
            Modifier.matchParentSize().padding(horizontal = 24.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SwipeHint(
                icon = Icons.Rounded.PushPin,
                label = if (pinned) tr("ピン留めを解除", "Unpin") else tr("ピン留め", "Pin"),
                color = EncoreColors.Green,
                progress = { (offset.value / threshold).coerceIn(0f, 1.2f) },
            )
            Spacer(Modifier.weight(1f))
            SwipeHint(
                icon = if (saved) Icons.Rounded.BookmarkRemove else Icons.Rounded.Bookmark,
                label = if (saved) tr("保存を解除", "Remove from Saved") else tr("保存", "Save"),
                color = Color(0xFF4DA3FF),
                progress = { (-offset.value / threshold).coerceIn(0f, 1.2f) },
            )
        }
        Box(
            Modifier
                .offset { IntOffset(offset.value.roundToInt(), 0) }
                .draggable(
                    orientation = Orientation.Horizontal,
                    state = rememberDraggableState { delta ->
                        val current = offset.value
                        val resisted = if (abs(current) > threshold) delta * 0.35f else delta
                        scope.launch { offset.snapTo(current + resisted) }
                        val next = when {
                            current + resisted > threshold -> 1
                            current + resisted < -threshold -> -1
                            else -> 0
                        }
                        if (next != armed) {
                            if (next != 0) haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
                            armed = next
                        }
                    },
                    onDragStopped = { velocity ->
                        when (armed) {
                            1 -> onSwipeRight()
                            -1 -> onSwipeLeft()
                        }
                        armed = 0
                        offset.animateTo(
                            0f,
                            spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow),
                            initialVelocity = velocity,
                        )
                    },
                ),
        ) { content() }
    }
}

@Composable
private fun SwipeHint(icon: ImageVector, label: String, color: Color, progress: () -> Float) {
    Column(
        Modifier.graphicsLayer {
            val p = progress()
            alpha = (p * 1.4f).coerceIn(0f, 1f)
            val scale = 0.6f + 0.4f * p.coerceAtMost(1f)
            scaleX = scale
            scaleY = scale
        },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.size(44.dp).background(color.copy(alpha = 0.18f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.height(4.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, color = color)
    }
}

@Composable
fun SavedMiniCard(card: InsightCard, images: CardImages, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val image = images.track(card.data.trackUri) ?: images.artist(card.data.artistName)
    Column(
        modifier
            .atLeastSquare()
            .cardPress(onClick = onClick, onLongClick = null, pressedScale = 0.95f)
            .clip(RoundedCornerShape(20.dp))
            .background(cardBrush(card))
            .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.45f))))
            .padding(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                card.type.label,
                style = MaterialTheme.typography.labelSmall,
                color = Color.White.copy(alpha = 0.78f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (card.entity.pinned) {
                Icon(Icons.Rounded.PushPin, contentDescription = tr("ピン留め中", "Pinned"), tint = Color.White, modifier = Modifier.size(13.dp))
            }
        }
        Spacer(Modifier.weight(1f))
        when {
            card.data.hero != null -> Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    card.data.hero,
                    color = Color.White,
                    fontSize = 30.sp,
                    lineHeight = 32.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                card.data.heroUnit?.let {
                    Spacer(Modifier.width(2.dp))
                    Text(it, color = Color.White, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(bottom = 3.dp))
                }
            }
            image != null || card.data.trackUri != null || card.data.artistName != null -> Artwork(
                seed = card.data.trackUri ?: card.data.artistName ?: card.id,
                label = card.data.trackName ?: card.data.artistName ?: card.entity.title,
                size = 48.dp,
                imageUrl = image,
                style = if (card.data.trackUri == null) ArtworkStyle.Circle else ArtworkStyle.Square,
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            card.entity.title,
            style = MaterialTheme.typography.titleSmall,
            color = Color.White,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CardDetailSheet(
    card: InsightCard,
    images: CardImages,
    actions: CardActions,
    onOpenDetail: OpenDetail,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = EncoreColors.Background,
    ) {
        // 横向きなどで高さが足りないときはシートの中でスクロールする
        Column(Modifier.verticalScroll(rememberScrollState())) {
            InsightCardView(
                card = card,
                images = images,
                onOpenDetail = { target, _ ->
                    onDismiss()
                    onOpenDetail(target, null)
                },
                keyPrefix = "sheet",
                actions = actions,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 16.dp)
                    .navigationBarsPadding(),
            )
        }
    }
}

private fun Modifier.atLeastSquare(): Modifier = layout { measurable, constraints ->
    val side = constraints.maxWidth.coerceAtMost(constraints.maxHeight)
    val placeable = measurable.measure(constraints.copy(minWidth = constraints.maxWidth, minHeight = side))
    layout(placeable.width, placeable.height) { placeable.place(0, 0) }
}

private const val THRESHOLD_FRACTION = 0.25f
