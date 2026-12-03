package com.ryuto.encore.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp

/** seen は画面単位の集合。LazyColumn で一度見えた要素がスクロールで戻ってきても再生しないために使う。 */
@Composable
fun Modifier.reveal(seen: MutableSet<String>, key: String, delayMillis: Int = 0): Modifier {
    val first = remember(key) { key !in seen }
    val progress = remember(key) { Animatable(if (first) 0f else 1f) }
    LaunchedEffect(key) {
        if (first) {
            seen += key
            progress.animateTo(1f, tween(460, delayMillis, FastOutSlowInEasing))
        }
    }
    return graphicsLayer {
        alpha = progress.value
        translationY = (1f - progress.value) * 18.dp.toPx()
    }
}
