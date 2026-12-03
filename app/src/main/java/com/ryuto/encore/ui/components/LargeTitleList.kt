package com.ryuto.encore.ui.components

import com.ryuto.encore.i18n.tr
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBackIosNew
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import com.ryuto.encore.ui.theme.EncoreColors

val TabBarPillHeight: Dp = 60.dp

val TabBarHeight: Dp = TabBarPillHeight + 30.dp

@Composable
fun Modifier.horizontalSafePadding(): Modifier =
    windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))

@Composable
fun LargeTitleList(
    title: String,
    modifier: Modifier = Modifier,
    state: LazyListState = rememberLazyListState(),
    onBack: (() -> Unit)? = null,
    backLabel: String = tr("戻る", "Back"),
    bottomPadding: Dp = TabBarHeight,
    actions: @Composable RowScope.() -> Unit = {},
    content: LazyListScope.() -> Unit,
) {
    val density = LocalDensity.current
    val threshold = with(density) { 36.dp.toPx() }
    val collapsed by remember {
        derivedStateOf { state.firstVisibleItemIndex > 0 || state.firstVisibleItemScrollOffset > threshold }
    }
    val barAlpha by animateFloatAsState(if (collapsed) 1f else 0f, label = "barAlpha")
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val topBarHeight = 44.dp

    val listBackdrop = rememberGlassBackdrop()

    Box(modifier.fillMaxSize().background(EncoreColors.Background).horizontalSafePadding()) {
        // リストの中のガラス部品に外側の背景記録が渡ると循環するので切る
        ProvideGlassBackdrop(null) {
            LazyColumn(
                state = state,
                contentPadding = PaddingValues(top = statusTop + topBarHeight, bottom = bottomPadding + navBottom + 24.dp),
                modifier = Modifier.fillMaxSize().glassBackdropSource(listBackdrop),
            ) {
                item(key = "__large_title") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 20.dp, end = 12.dp, top = 4.dp, bottom = 12.dp)
                            .graphicsLayer { alpha = 1f - barAlpha * 0.6f },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.displaySmall,
                            color = EncoreColors.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                content()
            }
        }

        Box(
            Modifier
                .fillMaxWidth()
                .height(statusTop + topBarHeight)
                .scrollEdgeFade(alpha = { barAlpha }),
        )
        Box(
            Modifier
                .padding(top = statusTop)
                .fillMaxWidth()
                .height(topBarHeight),
        ) {
            ProvideGlassBackdrop(listBackdrop) {
                Row(
                    modifier = Modifier.align(Alignment.CenterEnd).padding(end = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    content = actions,
                )
            }
            if (onBack != null) {
                GlassIconButton(
                    icon = Icons.Rounded.ArrowBackIosNew,
                    contentDescription = backLabel,
                    onClick = onBack,
                    backdrop = listBackdrop,
                    size = 38.dp,
                    iconSize = 18.dp,
                    iconOffset = DpOffset((-1).dp, 0.dp),
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .padding(start = 12.dp),
                )
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = EncoreColors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(horizontal = 64.dp)
                    .graphicsLayer { alpha = barAlpha },
            )
        }
    }
}
