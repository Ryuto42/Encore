package com.ryuto.encore.ui.recap

import com.ryuto.encore.ui.components.EncoreLogoLabel
import com.ryuto.encore.i18n.tr
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil3.compose.AsyncImage
import com.ryuto.encore.ui.components.rememberImageEpoch
import androidx.compose.runtime.key
import com.ryuto.encore.LocalAppContainer
import com.ryuto.encore.domain.recap.RecapMonth
import com.ryuto.encore.domain.recap.RecapYear
import com.ryuto.encore.ui.components.EmptyState
import com.ryuto.encore.ui.components.LargeTitleList
import com.ryuto.encore.ui.components.formatCount
import com.ryuto.encore.ui.components.formatNumber
import com.ryuto.encore.ui.components.pressable
import com.ryuto.encore.ui.components.seedColors
import com.ryuto.encore.ui.theme.EncoreColors
import kotlinx.coroutines.launch
import kotlin.math.absoluteValue

@Composable
fun RecapHubScreen(
    onBack: () -> Unit,
    onOpenRecap: (year: Int, month: Int?) -> Unit,
) {
    val container = LocalAppContainer.current
    val vm: RecapHubViewModel = viewModel { RecapHubViewModel(container.recapRepository) }
    val state by vm.years.collectAsStateWithLifecycle()

    LargeTitleList(title = tr("リキャップ", "Recap"), onBack = onBack) {
        when (val s = state) {
            Loadable.Loading -> item(key = "loading") {
                Box(Modifier.fillMaxWidth().padding(vertical = 96.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = EncoreColors.Green, strokeWidth = 3.dp, modifier = Modifier.size(28.dp))
                }
            }
            Loadable.Failed -> item(key = "failed") {
                EmptyState(Icons.Rounded.AutoAwesome, tr("リキャップを作成できませんでした", "Couldn't create your recap"), tr("時間をおいてもう一度開いてください。", "Please try again in a little while."))
            }
            is Loadable.Ready -> if (s.value.isEmpty()) {
                item(key = "empty") {
                    EmptyState(Icons.Rounded.AutoAwesome, tr("再生履歴がありません", "No listening history"), tr("履歴を読み込むと、年ごと・月ごとのリキャップが作られます。", "Import your history to get yearly and monthly recaps."))
                }
            } else {
                item(key = "hub") { RecapHub(s.value, onOpenRecap) }
            }
        }
    }
}

@Composable
private fun RecapHub(years: List<RecapYear>, onOpenRecap: (Int, Int?) -> Unit) {
    val pager = rememberPagerState { years.size }
    val scope = rememberCoroutineScope()
    val selected = years[pager.currentPage.coerceIn(years.indices)]

    Column {
        HorizontalPager(
            state = pager,
            contentPadding = PaddingValues(horizontal = 28.dp),
            pageSpacing = 12.dp,
            key = { years[it].year },
        ) { page ->
            val year = years[page]
            // 横向きでカードが画面より高くならないよう幅を抑えて中央に置く
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                YearCard(
                    year = year,
                    onClick = { onOpenRecap(year.year, null) },
                    modifier = Modifier.widthIn(max = 360.dp).graphicsLayer {
                        val offset = ((pager.currentPage - page) + pager.currentPageOffsetFraction).absoluteValue.coerceIn(0f, 1f)
                        val scale = lerp(1f, 0.9f, offset)
                        scaleX = scale
                        scaleY = scale
                        alpha = lerp(1f, 0.6f, offset)
                    },
                )
            }
        }

        Spacer(Modifier.height(28.dp))
        AnimatedContent(
            targetState = selected,
            transitionSpec = { (fadeIn() + slideInHorizontally { it / 8 }) togetherWith fadeOut() },
            contentKey = { it.year },
            label = "months",
        ) { year ->
            Column {
                SectionTitle(tr("${year.year}年の月別リキャップ", "${year.year} monthly recaps"))
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(year.months.reversed(), key = { it.month }) { month ->
                        MonthCard(month, onClick = { onOpenRecap(month.year, month.month) })
                    }
                }
            }
        }

        Spacer(Modifier.height(32.dp))
        SectionTitle(tr("年ごとの再生時間", "Listening time by year"))
        val maxMs = remember(years) { years.maxOf { it.totalMs }.coerceAtLeast(1) }
        years.forEachIndexed { i, year ->
            YearBar(
                year = year,
                fraction = year.totalMs.toFloat() / maxMs,
                selected = year.year == selected.year,
                onClick = { scope.launch { pager.animateScrollToPage(i) } },
            )
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.headlineSmall,
        color = EncoreColors.TextPrimary,
        modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 12.dp),
    )
}

@Composable
private fun CoverBackground(seed: String, imageUrl: String?) {
    val (top, bottom) = remember(seed) { seedColors(seed) }
    Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(top, bottom))))
    if (imageUrl != null) {
        key(rememberImageEpoch()) {
            AsyncImage(model = imageUrl, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
    }
    Box(
        Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.35f), Color.Transparent, Color.Black.copy(alpha = 0.8f)))),
    )
}

@Composable
private fun YearCard(year: RecapYear, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(0.82f)
            .pressable(onClick = onClick, pressedScale = 0.97f, haptic = true, role = Role.Button)
            .clip(RoundedCornerShape(26.dp)),
    ) {
        CoverBackground(year.topArtist ?: year.year.toString(), year.topArtistImage)
        Column(Modifier.padding(20.dp)) {
            EncoreLogoLabel(tr("リキャップ", "Recap"), style = MaterialTheme.typography.labelLarge)
            Text(
                year.year.toString(),
                fontSize = 68.sp,
                lineHeight = 70.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = (-2).sp,
                color = Color.White,
            )
        }
        Row(
            Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(20.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            Column(Modifier.weight(1f)) {
                year.topArtist?.let {
                    Text(tr("トップアーティスト", "Top artist"), style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.75f))
                    Text(
                        it,
                        style = MaterialTheme.typography.headlineSmall,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(4.dp))
                }
                Text(
                    tr("${formatNumber(year.totalMs / 3_600_000)}時間 ・ ${formatNumber(year.plays)}回", "${formatNumber(year.totalMs / 3_600_000)} hr · ${formatCount(year.plays)}"),
                    style = MaterialTheme.typography.titleSmall,
                    color = Color.White.copy(alpha = 0.85f),
                )
            }
            Spacer(Modifier.width(12.dp))
            Box(
                Modifier.size(50.dp).background(EncoreColors.Green, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = tr("再生", "Play"), tint = Color.Black, modifier = Modifier.size(30.dp))
            }
        }
    }
}

@Composable
private fun MonthCard(month: RecapMonth, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .width(136.dp)
            .height(184.dp)
            .pressable(onClick = onClick, pressedScale = 0.95f, role = Role.Button)
            .clip(RoundedCornerShape(18.dp)),
    ) {
        CoverBackground(month.topArtist ?: "${month.year}-${month.month}", month.topArtistImage)
        Text(
            tr("${month.month}月", java.time.Month.of(month.month).getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.US)),
            fontSize = 30.sp,
            fontWeight = FontWeight.Black,
            color = Color.White,
            modifier = Modifier.padding(14.dp),
        )
        Column(Modifier.align(Alignment.BottomStart).padding(14.dp)) {
            Text(
                formatMonthTime(month.totalMs),
                style = MaterialTheme.typography.titleMedium,
                color = Color.White,
            )
            month.topArtist?.let {
                Text(it, style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.8f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

private fun formatMonthTime(ms: Long): String =
    if (ms >= 3_600_000) tr("${formatNumber(ms / 3_600_000)}時間", "${formatNumber(ms / 3_600_000)} hr") else tr("${ms / 60_000}分", "${ms / 60_000} min")

@Composable
private fun YearBar(year: RecapYear, fraction: Float, selected: Boolean, onClick: () -> Unit) {
    val color by animateColorAsState(
        if (selected) EncoreColors.Green else EncoreColors.SurfaceHighest,
        label = "yearBar",
    )
    val width by animateFloatAsState(fraction.coerceIn(0.02f, 1f), label = "yearBarWidth")
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .pressable(onClick = onClick, pressedScale = 0.98f)
            .padding(horizontal = 20.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            year.year.toString(),
            style = MaterialTheme.typography.titleSmall,
            color = if (selected) EncoreColors.TextPrimary else EncoreColors.TextSecondary,
            maxLines = 1,
            modifier = Modifier.widthIn(min = 52.dp).padding(end = 4.dp),
        )
        Box(Modifier.weight(1f).height(22.dp)) {
            Box(
                Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(width)
                    .clip(RoundedCornerShape(6.dp))
                    .background(color),
            )
        }
        Text(
            tr("${formatNumber(year.totalMs / 3_600_000)}時間", "${formatNumber(year.totalMs / 3_600_000)} hr"),
            style = MaterialTheme.typography.labelMedium,
            color = EncoreColors.TextSecondary,
            maxLines = 1,
            modifier = Modifier.widthIn(min = 76.dp).padding(start = 10.dp),
        )
    }
}
