package com.ryuto.encore.ui.recap

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import com.ryuto.encore.data.db.RankRow
import com.ryuto.encore.domain.detail.DetailTarget
import com.ryuto.encore.domain.recap.Recap
import com.ryuto.encore.ui.components.Artwork
import com.ryuto.encore.ui.components.ArtworkStyle
import com.ryuto.encore.ui.components.formatNumber
import com.ryuto.encore.ui.components.pressable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.animation.core.keyframes
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.max
import com.ryuto.encore.i18n.tr
import kotlin.math.abs
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalHapticFeedback
import kotlin.math.roundToInt

internal const val PACK_INTRO_MILLIS = 1_800L

/** カードやパックに入れる期間の表記。年間は「2026」、月は「2026.09」。 */
internal fun badgeOf(r: Recap): String = r.period.month?.let { "${r.period.year}.${it.toString().padStart(2, '0')}" } ?: "${r.period.year}"

private enum class PackPhase { Intro, Sealed, Torn, Cards }

@Composable
internal fun ArtistPackSlide(r: Recap, open: (DetailTarget) -> Unit) {
    val en = isEnglish()
    val swatch = LocalSwatch.current
    val mood = LocalRecapMood.current
    val done = LocalSlideDone.current
    val haptic = LocalHapticFeedback.current
    val cards = r.topArtists.take(5)
    val n = cards.size
    var phase by remember { mutableStateOf(PackPhase.Intro) }
    var revealed by remember { mutableIntStateOf(0) }
    val flipped = remember { mutableStateMapOf<Int, Boolean>() }
    LaunchedEffect(Unit) {
        delay(PACK_INTRO_MILLIS)
        phase = PackPhase.Sealed
    }
    LaunchedEffect(phase) {
        if (phase == PackPhase.Torn) {
            delay(900)
            phase = PackPhase.Cards
        }
    }
    val topRank = n - revealed
    LaunchedEffect(topRank, phase) {
        if (phase != PackPhase.Cards) return@LaunchedEffect
        if (rarityOf(cards[topRank - 1], r) >= Rarity.SuperRare) {
            delay(120)
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        }
        if (topRank == 1) done()
    }
    val (lead, count, tail) = mood.pick("artistIntro", artistIntroLines(en, r.totals.artists, n))

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(top = 72.dp, bottom = 64.dp, start = 24.dp, end = 24.dp),
    ) {
        val cardWidth = min(maxWidth * 0.8f, min(300.dp, maxHeight * 0.66f * 0.68f))
        val cardHeight = cardWidth / 0.68f

        val introAlpha by animateFloatAsState(if (phase == PackPhase.Intro) 1f else 0f, tween(500), label = "introAlpha")
        if (introAlpha > 0f) {
            Column(
                Modifier.align(Alignment.Center).graphicsLayer { alpha = introAlpha },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(lead, style = MaterialTheme.typography.titleMedium, color = swatch.soft, modifier = Modifier.enter(0))
                Text(count, fontSize = 40.sp, lineHeight = 46.sp, fontWeight = FontWeight.Black, color = swatch.accent, modifier = Modifier.enter(1, fromScale = 0.6f))
                Spacer(Modifier.height(10.dp))
                Text(tail, style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.7f), textAlign = TextAlign.Center, modifier = Modifier.enter(3))
            }
        }

        if (phase == PackPhase.Sealed || phase == PackPhase.Torn) {
            Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                Pack(
                    torn = phase == PackPhase.Torn,
                    onTear = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        phase = PackPhase.Torn
                    },
                    title = t("あなたの\nトップ\nアーティスト", "Your\nTop\nArtists"),
                    caption = t("トレーディングカードパック", "Trading card pack"),
                    range = t("1〜${n}位", "#1–$n"),
                    badge = badgeOf(r),
                    width = cardWidth * 1.04f,
                    height = cardHeight * 1.04f,
                )
                Spacer(Modifier.height(18.dp))
                val hintAlpha by animateFloatAsState(if (phase == PackPhase.Sealed) 1f else 0f, label = "hint")
                Text(
                    t("上のラインを横になぞって開封", "Swipe across the top to open"),
                    style = MaterialTheme.typography.labelLarge,
                    color = Color.White.copy(alpha = 0.8f * hintAlpha),
                )
            }
        }

        if (phase == PackPhase.Cards) {
            Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                AnimatedContent(
                    targetState = topRank,
                    transitionSpec = { (slideInVertically { it } + fadeIn()) togetherWith (slideOutVertically { -it } + fadeOut()) },
                    label = "rankHeading",
                ) { rank ->
                    val rarity = rarityOf(cards[rank - 1], r)
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            if (en) "#$rank" else "${rank}位",
                            fontSize = 28.sp,
                            fontWeight = FontWeight.Black,
                            color = swatch.accent,
                        )
                        Text(
                            rarity.label,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 2.sp,
                            color = rarity.frame[1],
                        )
                    }
                }
                Spacer(Modifier.weight(1f))
                Box(Modifier.size(cardWidth + 24.dp, cardHeight + 16.dp), contentAlignment = Alignment.CenterStart) {
                    if (topRank == 1) FinalGlow(swatch, cardWidth, Modifier.align(Alignment.Center))
                    cards.indices.forEach { i ->
                        val rank = i + 1
                        if (rank <= topRank) {
                            key(rank) {
                                StackedCard(
                                    row = cards[i],
                                    rank = rank,
                                    depth = topRank - rank,
                                    swipeable = rank == topRank,
                                    dismissable = rank > 1,
                                    flipped = flipped[rank] == true,
                                    recap = r,
                                    width = cardWidth,
                                    height = cardHeight,
                                    onTap = { flipped[rank] = flipped[rank] != true },
                                    onSwiped = {
                                        haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
                                        revealed++
                                    },
                                    onOpen = { open(DetailTarget.Artist(cards[i].id)) },
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.weight(1f))
                AnimatedContent(targetState = topRank == 1, label = "cardHint") { last ->
                    Text(
                        if (last) t("タップで裏返す ・ 上にスワイプで次へ", "Tap to flip · Swipe up to continue")
                        else t("スワイプで次のカード ・ タップで裏返す", "Swipe for the next card · Tap to flip"),
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White.copy(alpha = 0.65f),
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}

@Composable
private fun FinalGlow(swatch: Swatch, size: Dp, modifier: Modifier = Modifier) {
    val burst = remember { Animatable(0f) }
    LaunchedEffect(Unit) { burst.animateTo(1f, tween(900)) }
    val pulse by rememberInfiniteTransition(label = "finalGlow").animateFloat(
        0.85f, 1.1f, infiniteRepeatable(tween(1_600), RepeatMode.Reverse), label = "pulse",
    )
    Box(
        modifier
            .size(size * 1.5f)
            .graphicsLayer {
                val s = burst.value * pulse
                scaleX = s
                scaleY = s
                alpha = burst.value * 0.9f
            }
            .blur(48.dp, BlurredEdgeTreatment.Unbounded)
            .background(Brush.radialGradient(listOf(swatch.accent, swatch.colors[3].copy(alpha = 0.5f), Color.Transparent)), CircleShape),
    )
}

@Composable
private fun Pack(
    torn: Boolean,
    onTear: () -> Unit,
    title: String,
    caption: String,
    range: String,
    badge: String,
    width: Dp,
    height: Dp,
) {
    val swatch = LocalSwatch.current
    val scope = rememberCoroutineScope()
    val enter = remember { Animatable(0f) }
    val cut = remember { Animatable(0f) }
    var touched by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { enter.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessLow)) }
    val tear by animateFloatAsState(if (torn) 1f else 0f, tween(650), label = "tear")
    val drop by animateFloatAsState(if (torn) 1f else 0f, tween(600, delayMillis = 350), label = "drop")
    val flash by animateFloatAsState(if (torn) 0f else 1f, tween(700), label = "flash")
    val brush = Brush.verticalGradient(listOf(Color.White, swatch.soft))
    val stripHeight = height * 0.08f
    val guide by rememberInfiniteTransition(label = "guide").animateFloat(
        0f, 1f, infiniteRepeatable(tween(1_500), RepeatMode.Restart), label = "guideX",
    )
    val shake by animateFloatAsState(if (cut.value > 0f && !torn) 1f else 0f, label = "shake")

    Box(
        Modifier
            .size(width, height)
            .graphicsLayer {
                translationY = (1f - enter.value) * 900f + drop * 1800f
                rotationZ = (1f - enter.value) * -8f + drop * 6f + shake * cut.value * 1.5f
                alpha = 1f - drop * 0.5f
            }
            .pointerInput(Unit) { detectTapGestures { } }
            .pointerInput(torn) {
                if (torn) return@pointerInput
                var travelled = 0f
                val tracker = VelocityTracker()
                detectHorizontalDragGestures(
                    onDragStart = {
                        touched = true
                        tracker.resetTracking()
                        travelled = cut.value * size.width + viewConfiguration.touchSlop
                    },
                    onDragEnd = {
                        val fast = abs(tracker.calculateVelocity().x) > 1_400f
                        scope.launch {
                            if (cut.value > 0.72f || (fast && cut.value > 0.35f)) {
                                cut.animateTo(1f, tween(120))
                                onTear()
                            } else {
                                cut.animateTo(0f, spring(dampingRatio = 0.6f))
                            }
                        }
                    },
                    onDragCancel = { scope.launch { cut.animateTo(0f) } },
                ) { change, dx ->
                    change.consume()
                    tracker.addPosition(change.uptimeMillis, change.position)
                    travelled += abs(dx)
                    scope.launch { cut.snapTo((travelled / size.width).coerceIn(0f, 1f)) }
                }
            },
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .padding(top = stripHeight)
                .clip(RoundedCornerShape(bottomStart = 8.dp, bottomEnd = 8.dp))
                .background(brush)
                .padding(18.dp),
        ) {
            Row(Modifier.weight(1f)) {
                Text(
                    title,
                    fontSize = 34.sp,
                    lineHeight = 36.sp,
                    fontWeight = FontWeight.Black,
                    color = Color(0xFF111111),
                    modifier = Modifier.weight(1f),
                )
                Text("ENCORE $badge", fontSize = 22.sp, fontWeight = FontWeight.Black, color = swatch.dark, modifier = Modifier.sideways())
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(caption, style = MaterialTheme.typography.labelMedium, color = Color(0xFF222222), modifier = Modifier.weight(1f))
                Text(range, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = Color(0xFF222222))
            }
        }
        if (torn) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(height * 0.4f)
                    .graphicsLayer { alpha = (1f - flash) * (1f - drop) }
                    .blur(30.dp, BlurredEdgeTreatment.Unbounded)
                    .background(Brush.verticalGradient(listOf(Color.White, swatch.accent.copy(alpha = 0.6f), Color.Transparent))),
            )
        }
        Box(
            Modifier
                .fillMaxWidth()
                .height(stripHeight)
                .graphicsLayer {
                    transformOrigin = TransformOrigin(0f, 1f)
                    rotationZ = -cut.value * 4f + tear * -30f
                    translationX = tear * 520f
                    translationY = -tear * 420f
                    alpha = 1f - tear
                }
                .clip(RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp))
                .background(brush),
        )
        Canvas(Modifier.fillMaxWidth().height(stripHeight * 2).padding(top = stripHeight - 2.dp)) {
            if (torn) return@Canvas
            val y = 2.dp.toPx()
            val dash = 8.dp.toPx()
            var x = 0f
            while (x < size.width) {
                drawLine(Color(0xFF999999), Offset(x, y), Offset((x + dash * 0.6f).coerceAtMost(size.width), y), strokeWidth = 1.5.dp.toPx())
                x += dash
            }
            val end = size.width * cut.value
            if (end > 0f) {
                drawLine(swatch.accent, Offset(0f, y), Offset(end, y), strokeWidth = 4.dp.toPx(), cap = StrokeCap.Round)
                drawCircle(Color.White, radius = 7.dp.toPx(), center = Offset(end, y))
                drawCircle(swatch.accent.copy(alpha = 0.5f), radius = 14.dp.toPx(), center = Offset(end, y))
            }
            if (!touched) {
                val gx = size.width * guide
                drawCircle(Color.White.copy(alpha = 0.85f * (1f - guide * 0.6f)), radius = 11.dp.toPx(), center = Offset(gx, y))
            }
        }
    }
}

@Composable
private fun StackedCard(
    row: RankRow,
    rank: Int,
    depth: Int,
    swipeable: Boolean,
    dismissable: Boolean,
    flipped: Boolean,
    recap: Recap,
    width: Dp,
    height: Dp,
    onTap: () -> Unit,
    onSwiped: () -> Unit,
    onOpen: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val rise = remember { Animatable(0f) }
    val dragX = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        delay(150L + (5 - rank) * 70L)
        rise.animateTo(1f, spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessLow))
    }
    val d by animateFloatAsState(depth.toFloat(), spring(dampingRatio = 0.75f, stiffness = Spring.StiffnessLow), label = "depth")
    val flip by animateFloatAsState(if (flipped) 180f else 0f, spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessLow), label = "flip")
    if (depth > 3) return
    Box(
        Modifier
            .size(width, height)
            .graphicsLayer {
                val s = 1f - d * 0.05f
                scaleX = s
                scaleY = s
                translationX = d * 12.dp.toPx() + dragX.value
                translationY = (1f - rise.value) * 700f
                rotationZ = d * 1.5f + dragX.value / width.toPx() * 14f
                rotationY = flip
                cameraDistance = 14f * density
            }
            .pointerInput(depth) {
                if (depth == 0) detectTapGestures(onTap = { onTap() })
            }
            .pointerInput(swipeable) {
                if (!swipeable) return@pointerInput
                val tracker = VelocityTracker()
                detectHorizontalDragGestures(
                    onDragStart = { tracker.resetTracking() },
                    onDragEnd = {
                        val v = tracker.calculateVelocity().x
                        val w = size.width
                        scope.launch {
                            if (dismissable && (abs(dragX.value) > w * 0.3f || abs(v) > 1_800f)) {
                                val dir = if (dragX.value + v * 0.1f >= 0f) 1f else -1f
                                dragX.animateTo(dir * w * 1.6f, tween(260))
                                onSwiped()
                            } else {
                                dragX.animateTo(0f, spring(dampingRatio = 0.6f))
                            }
                        }
                    },
                ) { change, dx ->
                    change.consume()
                    tracker.addPosition(change.uptimeMillis, change.position)
                    scope.launch { dragX.snapTo(dragX.value + if (dismissable) dx else dx * 0.35f) }
                }
            },
    ) {
        if (flip <= 90f) {
            CardFront(row, rank, recap, isTop = depth == 0)
        } else {
            Box(Modifier.fillMaxSize().graphicsLayer { rotationY = 180f }) {
                CardBack(row, rank, recap, onOpen)
            }
        }
    }
}

/** トップ5の再生時間のうち、そのアーティストが占める割合で決まるレア度。 */
internal enum class Rarity(
    val code: String,
    val ja: String,
    val en: String,
    val stars: Int,
    val frame: List<Color>,
    val inner: List<Color>,
    val ink: Color,
    val shine: Float,
    val sparkles: Int,
) {
    Common(
        "C", "コモン", "Common", 1,
        frame = listOf(Color(0xFF9AA0A8), Color(0xFF6E737B)),
        inner = listOf(Color(0xFF30343A), Color(0xFF1C1E22)),
        ink = Color(0xFFD5D9DE), shine = 0f, sparkles = 0,
    ),
    Rare(
        "R", "レア", "Rare", 2,
        frame = listOf(Color(0xFFF4F6F8), Color(0xFFA7AEB8), Color(0xFFFFFFFF), Color(0xFF8D96A3)),
        inner = listOf(Color(0xFF1F4FA8), Color(0xFF0B1A3F)),
        ink = Color(0xFFCFE0FF), shine = 0.35f, sparkles = 0,
    ),
    SuperRare(
        "SR", "スーパーレア", "Super Rare", 3,
        frame = listOf(Color(0xFFFFF0B3), Color(0xFFC8922A), Color(0xFFFFE07A), Color(0xFF9E6B17)),
        inner = listOf(Color(0xFF5B21B6), Color(0xFF14082F)),
        ink = Color(0xFFFFE7A3), shine = 0.55f, sparkles = 7,
    ),
    UltraRare(
        "UR", "ウルトラレア", "Ultra Rare", 4,
        frame = listOf(Color(0xFFFFF6CC), Color(0xFFD9A331), Color(0xFFFFF1A8), Color(0xFFB07A17), Color(0xFFFFE58A)),
        inner = listOf(Color(0xFF2A1F08), Color(0xFF070502)),
        ink = Color(0xFFFFE08A), shine = 0.85f, sparkles = 16,
    );

    val label: String get() = tr(ja, en)
}

internal fun rarityOf(row: RankRow, recap: Recap): Rarity {
    val top = recap.topArtists.take(5).sumOf { it.totalMs }.coerceAtLeast(1)
    val share = row.totalMs.toDouble() / top
    return when {
        share >= 0.28 -> Rarity.UltraRare
        share >= 0.21 -> Rarity.SuperRare
        share >= 0.16 -> Rarity.Rare
        else -> Rarity.Common
    }
}

private val CardShape = RoundedCornerShape(18.dp)

@Composable
private fun RarityFrame(rarity: Rarity, seed: Int, isTop: Boolean, content: @Composable () -> Unit) {
    val flash = remember { Animatable(1f) }
    LaunchedEffect(isTop) {
        if (isTop && rarity != Rarity.Common) {
            flash.snapTo(0f)
            flash.animateTo(1f, tween(if (rarity == Rarity.UltraRare) 1_100 else 800))
        }
    }
    val idle by rememberInfiniteTransition(label = "shine").animateFloat(
        initialValue = -0.5f,
        targetValue = -0.5f,
        animationSpec = infiniteRepeatable(
            keyframes {
                durationMillis = 3_600
                -0.5f at 0
                -0.5f at 1_800
                1.5f at 2_700
            },
        ),
        label = "shineX",
    )
    val twinkle by rememberInfiniteTransition(label = "twinkle").animateFloat(
        0f, 1f, infiniteRepeatable(tween(2_400)), label = "twinkleT",
    )
    val sparkles = remember(seed, rarity) {
        val rnd = kotlin.random.Random(seed)
        List(rarity.sparkles) { Triple(Offset(rnd.nextFloat(), rnd.nextFloat()), rnd.nextFloat(), 0.6f + rnd.nextFloat() * 0.8f) }
    }
    Box(
        Modifier
            .fillMaxSize()
            .clip(CardShape)
            .background(Brush.linearGradient(rarity.frame))
            .padding(if (rarity == Rarity.UltraRare) 7.dp else 5.dp)
            .clip(RoundedCornerShape(13.dp))
            .background(Brush.verticalGradient(rarity.inner))
            .drawWithContent {
                drawContent()
                if (rarity.shine > 0f) {
                    shineBand(idle, rarity.shine * 0.6f)
                    if (flash.value < 1f) {
                        shineBand(-0.4f + flash.value * 1.9f, 0.95f)
                        drawRect(Color.White.copy(alpha = (1f - flash.value) * 0.25f * rarity.shine))
                    }
                }
                sparkles.forEach { (p, phase, scale) ->
                    val a = ((kotlin.math.sin((twinkle + phase) * 2 * Math.PI) + 1) / 2).toFloat()
                    val boost = if (flash.value < 1f) 1f - flash.value else 0f
                    star(Offset(p.x * size.width, p.y * size.height), 5.dp.toPx() * scale * (0.6f + a * 0.6f + boost), (a * 0.9f + boost).coerceAtMost(1f), rarity.ink)
                }
            },
    ) {
        content()
    }
}

private fun DrawScope.shineBand(x: Float, strength: Float) {
    val w = size.width
    val cx = x * w
    drawRect(
        Brush.linearGradient(
            0f to Color.Transparent,
            0.42f to Color.White.copy(alpha = 0f),
            0.5f to Color.White.copy(alpha = strength * 0.55f),
            0.58f to Color.White.copy(alpha = 0f),
            1f to Color.Transparent,
            start = Offset(cx - w * 0.5f, 0f),
            end = Offset(cx + w * 0.5f, size.height * 0.6f),
        ),
    )
}

private fun DrawScope.star(center: Offset, r: Float, alpha: Float, color: Color) {
    if (alpha <= 0.02f) return
    val path = Path().apply {
        moveTo(center.x, center.y - r)
        lineTo(center.x + r * 0.22f, center.y - r * 0.22f)
        lineTo(center.x + r, center.y)
        lineTo(center.x + r * 0.22f, center.y + r * 0.22f)
        lineTo(center.x, center.y + r)
        lineTo(center.x - r * 0.22f, center.y + r * 0.22f)
        lineTo(center.x - r, center.y)
        lineTo(center.x - r * 0.22f, center.y - r * 0.22f)
        close()
    }
    drawCircle(color.copy(alpha = alpha * 0.35f), radius = r * 0.9f, center = center)
    drawPath(path, Color.White.copy(alpha = alpha))
}

@Composable
private fun RarityMark(rarity: Rarity, modifier: Modifier = Modifier) {
    Row(
        modifier
            .clip(RoundedCornerShape(6.dp))
            .background(Brush.linearGradient(rarity.frame))
            .padding(horizontal = 6.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(rarity.code, fontSize = 11.sp, fontWeight = FontWeight.Black, color = Color(0xFF15120A))
        Spacer(Modifier.width(3.dp))
        Text("★".repeat(rarity.stars), fontSize = 9.sp, color = Color(0xFF15120A))
    }
}

@Composable
private fun CardFront(row: RankRow, rank: Int, recap: Recap, isTop: Boolean) {
    val en = isEnglish()
    val rarity = rarityOf(row, recap)
    val total = recap.topArtists.size.coerceAtMost(5)
    RarityFrame(rarity, seed = row.id.hashCode(), isTop = isTop) {
        Column(Modifier.fillMaxSize().padding(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    row.title,
                    style = TextStyle(fontSize = 20.sp, lineHeight = 24.sp, fontWeight = FontWeight.Black),
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    autoSize = TextAutoSize.StepBased(minFontSize = 12.sp, maxFontSize = 20.sp),
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(6.dp))
                Text(if (en) "#$rank" else "${rank}位", fontSize = 16.sp, fontWeight = FontWeight.Black, color = rarity.ink)
            }
            Spacer(Modifier.height(6.dp))
            BoxWithConstraints(
                Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(RoundedCornerShape(8.dp))
                    .border(2.dp, Brush.linearGradient(rarity.frame), RoundedCornerShape(8.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Artwork(row.id, row.title, max(maxWidth, maxHeight), imageUrl = row.imageUrl)
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(Brush.verticalGradient(0.6f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.55f))),
                )
                Text(
                    "ENCORE ${badgeOf(recap)}",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Black,
                    color = Color.White.copy(alpha = 0.85f),
                    modifier = Modifier.align(Alignment.BottomStart).padding(8.dp),
                )
            }
            Spacer(Modifier.height(8.dp))
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color.Black.copy(alpha = 0.3f))
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                CardStat(t("再生回数", "Plays"), formatNumber(row.plays), rarity.ink)
                CardStat(t("再生時間", "Time"), minutesText(row.totalMs, en), rarity.ink)
            }
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                RarityMark(rarity)
                Spacer(Modifier.weight(1f))
                Text(
                    "${rank.toString().padStart(3, '0')}/${total.toString().padStart(3, '0')}",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White.copy(alpha = 0.6f),
                )
            }
        }
    }
}

@Composable
private fun CardStat(label: String, value: String, ink: Color) {
    Column {
        Text(label, fontSize = 10.sp, color = Color.White.copy(alpha = 0.65f))
        Text(value, fontSize = 17.sp, fontWeight = FontWeight.Black, color = ink, maxLines = 1)
    }
}

@Composable
private fun CardBack(row: RankRow, rank: Int, recap: Recap, onOpen: () -> Unit) {
    val en = isEnglish()
    val rarity = rarityOf(row, recap)
    val share = row.totalMs * 100f / recap.totals.totalMs.coerceAtLeast(1)
    val perDay = row.totalMs / recap.totals.days.coerceAtLeast(1)
    RarityFrame(rarity, seed = row.id.hashCode() + 1, isTop = false) {
        Column(Modifier.fillMaxSize().padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                RarityMark(rarity)
                Spacer(Modifier.width(8.dp))
                Text(rarity.label, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = rarity.ink)
            }
            Spacer(Modifier.height(10.dp))
            Text(
                row.title,
                fontSize = 24.sp,
                lineHeight = 28.sp,
                fontWeight = FontWeight.Black,
                color = Color.White,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(12.dp))
            Box(Modifier.fillMaxWidth().height(1.dp).background(Brush.horizontalGradient(rarity.frame)))
            Spacer(Modifier.height(12.dp))
            Row {
                BackStat(t("順位", "Rank"), "#$rank", rarity.ink, Modifier.weight(1f))
                BackStat(t("再生回数", "Plays"), formatNumber(row.plays), rarity.ink, Modifier.weight(1f))
            }
            Spacer(Modifier.height(10.dp))
            Row {
                BackStat(t("再生時間の割合", "Share of time"), "${(share * 10).roundToInt() / 10f}%", rarity.ink, Modifier.weight(1f))
                BackStat(t("1日あたり", "Per day"), minutesText(perDay, en), rarity.ink, Modifier.weight(1f))
            }
            Spacer(Modifier.height(10.dp))
            BackStat(t("合計再生時間", "Total time"), minutesText(row.totalMs, en), rarity.ink)
            Spacer(Modifier.weight(1f))
            Text(
                t("レア度は、トップ5の再生時間に占める割合で決まります", "Rarity is based on its share of your top 5 listening time"),
                fontSize = 10.sp,
                color = Color.White.copy(alpha = 0.55f),
            )
            Spacer(Modifier.height(10.dp))
            Box(
                Modifier
                    .align(Alignment.CenterHorizontally)
                    .clip(CircleShape)
                    .background(Brush.linearGradient(rarity.frame))
                    .pressable(onClick = onOpen)
                    .padding(horizontal = 18.dp, vertical = 9.dp),
            ) {
                Text(t("アーティストを見る", "View artist"), style = MaterialTheme.typography.labelLarge, color = Color(0xFF15120A))
            }
        }
    }
}

@Composable
private fun BackStat(label: String, value: String, ink: Color, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(label, fontSize = 11.sp, color = Color.White.copy(alpha = 0.65f))
        Text(value, fontSize = 22.sp, fontWeight = FontWeight.Black, color = ink, maxLines = 1)
    }
}
