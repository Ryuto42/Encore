package com.ryuto.encore.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest

enum class ArtworkStyle { Square, Circle }

fun seedColors(seed: String): Pair<Color, Color> {
    val hue = ((seed.hashCode() and 0x7fffffff) % 360).toFloat()
    return Color.hsv(hue, 0.55f, 0.62f) to Color.hsv((hue + 38f) % 360f, 0.7f, 0.28f)
}

@Composable
fun Artwork(
    seed: String,
    label: String,
    size: Dp,
    modifier: Modifier = Modifier,
    style: ArtworkStyle = ArtworkStyle.Square,
    imageUrl: String? = null,
    sharedKey: String? = null,
    sharedHero: Boolean = false,
) {
    if (sharedKey != null && imageUrl != null) {
        SideEffect { SharedArtworkImages.put(sharedKey, imageUrl) }
    }
    val (top, bottom) = remember(seed) { seedColors(seed) }
    // 共有要素遷移では中身が動いている大きさで測り直されるので、角丸は大きさに比例させる
    val shape: Shape = when (style) {
        ArtworkStyle.Square -> SquareArtworkShape
        ArtworkStyle.Circle -> CircleShape
    }
    val initial = remember(label) { label.trim().firstOrNull()?.uppercase() ?: "♪" }
    val density = LocalDensity.current
    val fontSize = with(density) { (size * 0.4f).toSp() }
    val sizePx = with(density) { size.roundToPx() }
    val context = LocalPlatformContext.current
    // 直前に表示できていた画像（遷移元の画像や、URL が変わる前の画像）を読み込み中のつなぎに使う
    var lastShown by remember { mutableStateOf<String?>(null) }
    val placeholderKey = lastShown ?: SharedArtworkImages[sharedKey] ?: imageUrl
    val request = remember(imageUrl, sizePx) {
        imageUrl?.let {
            ImageRequest.Builder(context)
                .data(it)
                .size(sizePx)
                .memoryCacheKey(it)
                .placeholderMemoryCacheKey(placeholderKey)
                .build()
        }
    }
    val epoch = rememberImageEpoch()
    var failed by remember(imageUrl, epoch) { mutableStateOf(false) }
    Box(
        modifier = modifier
            .sharedArtwork(sharedKey, settleFast = !sharedHero)
            .size(size)
            .clip(shape)
            .background(Brush.linearGradient(listOf(top, bottom))),
        contentAlignment = Alignment.Center,
    ) {
        if (request == null || failed) {
            Text(
                text = initial,
                color = Color.White.copy(alpha = 0.88f),
                fontSize = fontSize,
                fontWeight = FontWeight.Bold,
            )
        }
        if (request != null) {
            key(epoch) {
                AsyncImage(
                    model = request,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    onSuccess = { lastShown = imageUrl },
                    onError = { failed = true },
                    modifier = Modifier.matchParentSize(),
                )
            }
        }
    }
}

private val SquareArtworkShape = RoundedCornerShape(percent = 8)
