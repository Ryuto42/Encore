package com.ryuto.encore.ui.recap

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.Crossfade
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import com.ryuto.encore.ui.components.EncoreLogo
import com.ryuto.encore.ui.history.shareLayerAsImage
import com.ryuto.encore.i18n.Lang
import kotlin.random.Random
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.currentStateAsState
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ryuto.encore.LocalAppContainer
import com.ryuto.encore.domain.detail.DetailTarget
import com.ryuto.encore.domain.recap.Recap
import com.ryuto.encore.ui.components.horizontalSafePadding
import com.ryuto.encore.ui.components.pressable
import com.ryuto.encore.ui.theme.EncoreColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs

@Composable
fun RecapScreen(
    year: Int,
    month: Int?,
    onClose: () -> Unit,
    onOpenDetail: (DetailTarget, String?) -> Unit = { _, _ -> },
) {
    val container = LocalAppContainer.current
    val vm: RecapViewModel = viewModel(key = "recap:$year:$month") {
        RecapViewModel(container.recapRepository, year, month)
    }
    val state by vm.recap.collectAsStateWithLifecycle()
    val english = remember(LocalConfiguration.current) { Lang.isEnglish }
    CompositionLocalProvider(LocalRecapEnglish provides english) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            when (val s = state) {
                is Loadable.Ready -> if (s.value.totals.plays > 0) {
                    StoryPlayer(s.value, onClose) { onOpenDetail(it, null) }
                } else {
                    Placeholder(t("この期間の再生はありません", "No plays in this period"), onClose)
                }
                Loadable.Failed -> Placeholder(t("リキャップを作成できませんでした", "Couldn't create your recap"), onClose)
                Loadable.Loading -> Placeholder(null, onClose)
            }
        }
    }
}

@Composable
private fun Placeholder(message: String?, onClose: () -> Unit) {
    Box(Modifier.fillMaxSize()) {
        AuroraBackground(RecapPalette.Spotify)
        Column(Modifier.align(Alignment.Center).padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            if (message == null) {
                CircularProgressIndicator(color = Color.White, strokeWidth = 3.dp, modifier = Modifier.size(32.dp))
                Spacer(Modifier.height(16.dp))
                Text(t("リキャップを準備しています", "Preparing your recap"), style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.8f))
            } else {
                Text(message, style = MaterialTheme.typography.titleMedium, color = Color.White, textAlign = TextAlign.Center)
            }
        }
        CloseButton(onClose, Modifier.align(Alignment.TopEnd).horizontalSafePadding().padding(top = statusTop() + 22.dp, end = 12.dp))
    }
}

@Composable
private fun statusTop() = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

@Composable
private fun StoryPlayer(recap: Recap, onClose: () -> Unit, open: (DetailTarget) -> Unit) {
    val slides = remember(recap) { slidesOf(recap) }
    val seed = rememberSaveable { Random.nextLong() }
    val mood = remember(seed, slides) { RecapMood(seed, slides) }
    val context = LocalContext.current
    val captureLayer = rememberGraphicsLayer()
    val en = isEnglish()
    val label = periodLabel(recap, en)
    val shareTitle = t("${label}のリキャップ", "My $label Recap")
    val chooser = t("リキャップを共有", "Share recap")
    var index by rememberSaveable { mutableIntStateOf(0) }
    var pressing by remember { mutableStateOf(false) }
    var chromeHidden by remember { mutableStateOf(false) }
    val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val paused = pressing || !lifecycleState.isAtLeast(Lifecycle.State.RESUMED)
    val progress = remember(index) { Animatable(0f) }
    val dismiss = remember { Animatable(0f) }
    val drag = remember { Animatable(0f) }
    var dragIndex by remember { mutableIntStateOf(-1) }
    var swiped by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val close by rememberUpdatedState(onClose)

    LaunchedEffect(index, paused) {
        if (paused || slides[index] in interactiveSlides) return@LaunchedEffect
        val remaining = ((1f - progress.value) * durationOf(slides[index], recap)).toInt()
        progress.animateTo(1f, tween(remaining, easing = LinearEasing))
        if (index < slides.lastIndex) index++
    }
    LaunchedEffect(pressing) {
        if (pressing) {
            delay(260)
            chromeHidden = true
        } else {
            chromeHidden = false
        }
    }
    val chromeAlpha by animateFloatAsState(if (chromeHidden) 0f else 1f, label = "chrome")
    val go: (Int) -> Unit = { target ->
        swiped = false
        if (target in slides.indices && target != index) {
            haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
            index = target
        } else if (target < 0) {
            scope.launch { progress.snapTo(0f) }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                val h = size.height.coerceAtLeast(1f)
                translationY = dismiss.value
                val s = 1f - (dismiss.value / h) * 0.12f
                scaleX = s
                scaleY = s
                clip = dismiss.value > 0f
                shape = RoundedCornerShape((dismiss.value / h * 160f).coerceAtMost(36f).dp)
            }
            .pointerInput(slides.size) {
                val slop = viewConfiguration.touchSlop
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    pressing = true
                    val start = index
                    var mode = Drag.None
                    var up: PointerInputChange? = null
                    val tracker = VelocityTracker()
                    var dy = 0f
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        tracker.addPosition(change.uptimeMillis, change.position)
                        val delta = change.position - down.position
                        dy = delta.y
                        if (!change.pressed) {
                            if (mode == Drag.None && abs(delta.y) > slop * 3 && abs(delta.y) > abs(delta.x) * 1.2f && !(start == 0 && delta.y > 0)) {
                                change.consume()
                                mode = Drag.Page
                                dragIndex = start
                            } else {
                                awaitPointerEvent(PointerEventPass.Final)
                            }
                            up = change
                            break
                        }
                        if (mode == Drag.None && abs(delta.y) > slop && abs(delta.y) > abs(delta.x) * 1.2f) {
                            mode = if (start == 0 && delta.y > 0) Drag.Dismiss else Drag.Page
                            if (mode == Drag.Page) dragIndex = start
                        }
                        when (mode) {
                            Drag.Dismiss -> {
                                change.consume()
                                scope.launch { dismiss.snapTo(delta.y.coerceAtLeast(0f)) }
                            }
                            Drag.Page -> {
                                change.consume()
                                val blocked = (delta.y < 0 && start == slides.lastIndex) || (delta.y > 0 && start == 0)
                                scope.launch { drag.snapTo(if (blocked) delta.y * 0.25f else delta.y) }
                            }
                            Drag.None -> if (awaitPointerEvent(PointerEventPass.Final).changes.any { it.id == down.id && it.isConsumed }) mode = Drag.Child
                            Drag.Child -> Unit
                        }
                    }
                    pressing = false
                    val vy = tracker.calculateVelocity().y
                    val settle = spring<Float>(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow)
                    when (mode) {
                        Drag.Dismiss -> if (dismiss.value > size.height * 0.16f || vy > 2400f) {
                            close()
                        } else {
                            scope.launch { dismiss.animateTo(0f, settle) }
                        }
                        Drag.Page -> {
                            val threshold = size.height * 0.14f
                            val step = when {
                                dy < -threshold || (dy < 0f && vy < -900f) -> 1
                                dy > threshold || (dy > 0f && vy > 900f) -> -1
                                else -> 0
                            }
                            val target = (start + step).coerceIn(0, slides.lastIndex)
                            if (target != start) {
                                haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
                                swiped = true
                                index = target
                                scope.launch {
                                    delay(450)
                                    drag.snapTo(0f)
                                    dragIndex = -1
                                }
                            } else {
                                scope.launch { drag.animateTo(0f, settle) }
                            }
                        }
                        Drag.Child -> Unit
                        Drag.None -> if (up != null && !up.isConsumed && up.uptimeMillis - down.uptimeMillis < 300 && (up.position - down.position).getDistance() < slop) {
                            if (down.position.x < size.width * 0.3f) go(index - 1) else go(index + 1)
                        }
                    }
                }
            },
    ) {
        CompositionLocalProvider(LocalRecapMood provides mood) {
            Box(Modifier.fillMaxSize().capture(captureLayer)) {
                Crossfade(targetState = index, animationSpec = tween(700), label = "backdrop") { i ->
                    RecapBackdrop(mood.backdrops[i], mood.swatches[i])
                }
                AnimatedContent(
                    targetState = index,
                    transitionSpec = {
                        val kind = if (swiped) SlideTransition.Push else mood.transitions[targetState]
                        slideTransition(kind, forward = targetState > initialState)
                    },
                    label = "recapSlide",
                ) { i ->
                    Box(Modifier.fillMaxSize().graphicsLayer { if (i == dragIndex) translationY = drag.value }) {
                    CompositionLocalProvider(
                        LocalSwatch provides mood.swatches[i],
                        LocalSlideDone provides { if (i == index) scope.launch { progress.animateTo(1f, tween(400)) } },
                    ) {
                        RecapSlideContent(slides[i], recap, open, onRestart = { go(0) })
                    }
                    }
                }
                if (slides[index] != SlideKind.Ending) {
                    Row(
                        Modifier
                            .align(Alignment.BottomStart)
                            .windowInsetsPadding(WindowInsets.safeDrawing)
                            .padding(start = 20.dp, bottom = 22.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        EncoreLogo(16.dp, color = mood.swatches[index].accent)
                        Spacer(Modifier.width(6.dp))
                        Text(
                            "Encore · $label",
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White.copy(alpha = 0.8f),
                        )
                    }
                }
            }
            if (slides[index] != SlideKind.Ending) {
                ShareFab(
                    onClick = { scope.launch { shareLayerAsImage(context, captureLayer, shareTitle, chooser) } },
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .graphicsLayer { alpha = chromeAlpha }
                        .windowInsetsPadding(WindowInsets.safeDrawing)
                        .padding(end = 16.dp, bottom = 12.dp),
                )
            }
        }
        Column(
            Modifier
                .fillMaxWidth()
                .graphicsLayer { alpha = chromeAlpha }
                .horizontalSafePadding()
                .padding(top = statusTop() + 8.dp, start = 10.dp, end = 10.dp),
        ) {
            Row(
                Modifier.fillMaxWidth().padding(start = 6.dp, top = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                EncoreLogo(16.dp, color = mood.swatches[index].accent)
                Spacer(Modifier.width(8.dp))
                Text(
                    shareTitle,
                    style = MaterialTheme.typography.labelLarge,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                CloseButton(onClose)
            }
        }
        ProgressRail(
            count = slides.size,
            index = index,
            progress = { progress.value },
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .graphicsLayer { alpha = chromeAlpha }
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(top = 64.dp, bottom = 84.dp, end = 5.dp),
        )
    }
}

private enum class Drag { None, Page, Dismiss, Child }

@Composable
private fun ProgressRail(count: Int, index: Int, progress: () -> Float, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxHeight().width(3.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        repeat(count) { i ->
            val active = i == index
            val w by animateFloatAsState(if (active) 1f else 0.67f, label = "railWidth")
            Box(
                Modifier
                    .weight(if (active) 2.4f else 1f)
                    .fillMaxWidth(w)
                    .align(Alignment.End)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.28f)),
            ) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .fillMaxHeight()
                        .graphicsLayer {
                            val fill = when {
                                i < index -> 1f
                                active -> progress()
                                else -> 0f
                            }
                            transformOrigin = TransformOrigin(0.5f, 0f)
                            scaleY = fill
                        }
                        .background(Color.White),
                )
            }
        }
    }
}

@Composable
private fun CloseButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .size(34.dp)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.18f))
            .pressable(onClick = onClick, pressedScale = 0.88f, role = Role.Button),
        contentAlignment = Alignment.Center,
    ) {
        Icon(Icons.Rounded.Close, contentDescription = t("閉じる", "Close"), tint = Color.White, modifier = Modifier.size(20.dp))
    }
}

private fun slideTransition(kind: SlideTransition, forward: Boolean): ContentTransform {
    val dir = if (forward) 1 else -1
    return when (kind) {
        SlideTransition.FadeZoom ->
            (fadeIn(tween(420)) + scaleIn(tween(560), initialScale = 1.08f)) togetherWith (fadeOut(tween(260)) + scaleOut(tween(300), targetScale = 0.94f))
        SlideTransition.Rise ->
            (fadeIn(tween(380)) + slideInVertically(tween(520)) { it / 5 }) togetherWith (fadeOut(tween(240)) + slideOutVertically(tween(320)) { -it / 8 })
        SlideTransition.Drop ->
            (fadeIn(tween(380)) + scaleIn(tween(620), initialScale = 0.82f)) togetherWith (fadeOut(tween(260)) + scaleOut(tween(320), targetScale = 1.12f))
        SlideTransition.Push ->
            (fadeIn(tween(300)) + slideInVertically(tween(480)) { dir * it / 3 }) togetherWith (fadeOut(tween(240)) + slideOutVertically(tween(420)) { -dir * it / 4 })
    }
}
