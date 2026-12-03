package com.ryuto.encore.ui.navigation

import com.ryuto.encore.i18n.tr
import android.net.Uri
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Leaderboard
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.navigation.NamedNavArgument
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.NavOptionsBuilder
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.kyant.backdrop.Backdrop
import com.ryuto.encore.domain.detail.DetailTarget
import com.ryuto.encore.ui.calendar.CalendarHeatmapScreen
import com.ryuto.encore.ui.compare.CompareScreen
import com.ryuto.encore.ui.components.EncoreMotion
import com.ryuto.encore.ui.components.GlassCapsuleIndicator
import com.ryuto.encore.ui.components.GlassIconButton
import com.ryuto.encore.ui.components.GlassStyle
import com.ryuto.encore.ui.components.GlassSurface
import com.ryuto.encore.ui.components.LocalNavAnimatedScope
import com.ryuto.encore.ui.components.LocalSharedTransitionScope
import com.ryuto.encore.ui.components.ProvideGlassBackdrop
import com.ryuto.encore.ui.components.TabBarHeight
import com.ryuto.encore.ui.components.TabBarPillHeight
import com.ryuto.encore.ui.components.glassBackdropSource
import com.ryuto.encore.ui.components.pressable
import com.ryuto.encore.ui.components.rememberGlassBackdrop
import com.ryuto.encore.ui.detail.DetailScreen
import com.ryuto.encore.ui.history.HistoryScreen
import com.ryuto.encore.ui.home.HomeScreen
import com.ryuto.encore.ui.ranking.RankingScreen
import com.ryuto.encore.ui.recap.RecapHubScreen
import com.ryuto.encore.ui.recap.RecapScreen
import com.ryuto.encore.ui.search.SearchScreen
import com.ryuto.encore.ui.settings.MetadataStatusScreen
import com.ryuto.encore.ui.settings.SettingsScreen
import com.ryuto.encore.ui.theme.EncoreColors
import kotlin.math.roundToInt

private enum class Tab(val route: String, private val ja: String, private val en: String, val icon: ImageVector) {
    Home("home", "ホーム", "Home", Icons.Rounded.Home),
    Ranking("ranking", "ランキング", "Rankings", Icons.Rounded.Leaderboard),
    History("history", "ヒストリー", "History", Icons.Rounded.AutoAwesome),
    Search("search", "検索", "Search", Icons.Rounded.Search);

    val label: String get() = tr(ja, en)
}

private const val SETTINGS = "settings"
private const val TRACK = "track/{uri}?sk={sk}"
private const val ARTIST = "artist/{name}?sk={sk}"
private const val ALBUM = "album/{artist}/{album}?sk={sk}"
private const val SHOW = "show/{name}?sk={sk}"
private const val RECAPS = "recaps"
private const val RECAP = "recap/{year}?month={month}"
private const val CALENDAR = "calendar"
private const val COMPARE = "compare"
private const val METADATA = "metadata"

private fun recapRoute(year: Int, month: Int?) = if (month == null) "recap/$year" else "recap/$year?month=$month"
private fun hidesTabBar(route: String?) = route == SETTINGS || route == RECAP || route == METADATA

private const val PARALLAX = 0.3f
private const val DIM_ALPHA = 0.36f
private const val TAB_IN_MS = 200
private const val TAB_OUT_MS = 120
private val tabRoutes = Tab.entries.map { it.route }.toSet()
private val navSlide = tween<IntOffset>(EncoreMotion.NAV_MS, easing = EncoreMotion.IosEasing)

private fun detailRoute(target: DetailTarget, sharedKey: String? = null): String {
    val path = when (target) {
        is DetailTarget.Track -> "track/${Uri.encode(target.uri)}"
        is DetailTarget.Artist -> "artist/${Uri.encode(target.name)}"
        is DetailTarget.Album -> "album/${Uri.encode(target.artist)}/${Uri.encode(target.album)}"
        is DetailTarget.Show -> "show/${Uri.encode(target.name)}"
    }
    return if (sharedKey == null) path else "$path?sk=${Uri.encode(sharedKey)}"
}

private fun isPush(route: String?) = route != null && route !in tabRoutes
private fun isModal(route: String?) = route == RECAP

private fun tabFadeIn() = fadeIn(tween(TAB_IN_MS, easing = LinearOutSlowInEasing))
private fun tabFadeOut() = fadeOut(tween(TAB_OUT_MS, easing = LinearEasing))

private fun AnimatedContentTransitionScope<NavBackStackEntry>.enter(): EnterTransition {
    val route = targetState.destination.route
    return when {
        isModal(route) -> slideInVertically(navSlide) { it }
        isPush(route) -> slideInHorizontally(navSlide) { it }
        else -> tabFadeIn()
    }
}

private fun AnimatedContentTransitionScope<NavBackStackEntry>.exit(): ExitTransition {
    val route = targetState.destination.route
    return when {
        isModal(route) -> ExitTransition.KeepUntilTransitionsFinished
        isPush(route) -> slideOutHorizontally(navSlide) { -(it * PARALLAX).roundToInt() }
        else -> tabFadeOut()
    }
}

private fun AnimatedContentTransitionScope<NavBackStackEntry>.popEnter(): EnterTransition {
    val route = initialState.destination.route
    return when {
        isModal(route) -> EnterTransition.None
        isPush(route) -> slideInHorizontally(navSlide) { -(it * PARALLAX).roundToInt() }
        else -> tabFadeIn()
    }
}

private fun AnimatedContentTransitionScope<NavBackStackEntry>.popExit(): ExitTransition {
    val route = initialState.destination.route
    return when {
        isModal(route) -> slideOutVertically(navSlide) { it }
        isPush(route) -> slideOutHorizontally(navSlide) { it }
        else -> tabFadeOut()
    }
}

private fun NavGraphBuilder.screen(
    route: String,
    arguments: List<NamedNavArgument> = emptyList(),
    content: @Composable (NavBackStackEntry) -> Unit,
) {
    val pushed = isPush(route) && !isModal(route)
    composable(route, arguments) { entry ->
        CompositionLocalProvider(LocalNavAnimatedScope provides this) {
            if (pushed) PushedPage { content(entry) } else content(entry)
        }
    }
}

@Composable
private fun AnimatedVisibilityScope.PushedPage(content: @Composable () -> Unit) {
    val visibility = transition.animateFloat(
        transitionSpec = { tween(EncoreMotion.NAV_MS, easing = LinearEasing) },
        label = "pushedPage",
    ) { if (it == EnterExitState.Visible) 1f else 0f }
    val easing = EncoreMotion.IosEasing
    val entering = { transition.targetState == EnterExitState.Visible }
    Box(
        Modifier
            .fillMaxSize()
            .drawBehind {
                val v = visibility.value
                val covered = if (entering()) easing.transform(v) else 1f - easing.transform(1f - v)
                if (covered <= 0f || covered >= 1f) return@drawBehind
                drawRect(Color.Black.copy(alpha = DIM_ALPHA * covered), topLeft = Offset(-size.width, 0f), size = size)
                val shadow = EdgeShadowWidth.toPx()
                drawRect(
                    Brush.horizontalGradient(
                        0f to Color.Transparent,
                        1f to Color.Black.copy(alpha = 0.3f * (0.4f + 0.6f * covered)),
                        startX = -shadow,
                        endX = 0f,
                    ),
                    topLeft = Offset(-shadow, 0f),
                    size = Size(shadow, size.height),
                )
            },
    ) { content() }
}

private val EdgeShadowWidth = 14.dp

private val sharedKeyArg = navArgument("sk") {
    type = NavType.StringType
    nullable = true
    defaultValue = null
}

private fun NavBackStackEntry.arg(name: String): String = arguments?.getString(name).orEmpty()

// 遷移中（今の画面がまだ RESUMED でない間）の連打で、画面が二重に積まれたり 2 画面戻ったりしないようにする
private val NavHostController.isIdle: Boolean
    get() = currentBackStackEntry?.lifecycle?.currentState?.isAtLeast(Lifecycle.State.RESUMED) == true

private fun NavHostController.push(route: String, builder: NavOptionsBuilder.() -> Unit = {}) {
    if (isIdle) navigate(route, builder)
}

// タブは「ホーム ＋（ほかのタブ 1 つ）＋ push した画面」の順に積まれるので、ホーム以外のタブが積まれていればそれが選択中
private fun NavHostController.selectedTab(): Tab =
    Tab.entries.firstOrNull { it != Tab.Home && runCatching { getBackStackEntry(it.route) }.isSuccess } ?: Tab.Home

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun EncoreNavHost(navController: NavHostController = rememberNavController()) {
    val currentEntry by navController.currentBackStackEntryAsState()
    val currentRoute = currentEntry?.destination?.route
    val currentTab = remember(currentEntry) { navController.selectedTab().route }
    val openSettings = { navController.push(SETTINGS) { launchSingleTop = true } }
    val openDetail: (DetailTarget, String?) -> Unit = { target, sharedKey ->
        navController.push(detailRoute(target, sharedKey))
    }
    val back: () -> Unit = {
        if (navController.isIdle) navController.popBackStack()
    }
    val openRecap: (Int, Int?) -> Unit = { year, month -> navController.push(recapRoute(year, month)) }
    val openTab: (Tab) -> Unit = { tab ->
        navController.popBackStack(navController.selectedTab().route, inclusive = false)
        navController.navigate(tab.route) {
            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    val glassBackdrop = rememberGlassBackdrop()
    // 検索ボタンを押すたびに増やし、検索画面はそれを見て入力欄にフォーカスする
    var searchFocusSignal by rememberSaveable { mutableIntStateOf(0) }

    Box(Modifier.fillMaxSize().background(EncoreColors.Background)) {
        SharedTransitionLayout(Modifier.fillMaxSize().glassBackdropSource(glassBackdrop)) {
            CompositionLocalProvider(LocalSharedTransitionScope provides this) {
                NavHost(
                    navController = navController,
                    startDestination = Tab.Home.route,
                    enterTransition = { enter() },
                    exitTransition = { exit() },
                    popEnterTransition = { popEnter() },
                    popExitTransition = { popExit() },
                ) {
                    screen(Tab.Home.route) {
                        HomeScreen(
                            onOpenSettings = openSettings,
                            onOpenDetail = openDetail,
                            onOpenRecap = openRecap,
                            onOpenCalendar = { navController.push(CALENDAR) { launchSingleTop = true } },
                            onOpenCompare = { navController.push(COMPARE) { launchSingleTop = true } },
                            onOpenRanking = { openTab(Tab.Ranking) },
                            onOpenRecapHub = { navController.push(RECAPS) { launchSingleTop = true } },
                        )
                    }
                    screen(Tab.Ranking.route) { RankingScreen(onOpenSettings = openSettings, onOpenDetail = openDetail) }
                    screen(Tab.History.route) { HistoryScreen(onOpenSettings = openSettings, onOpenDetail = openDetail) }
                    screen(Tab.Search.route) { SearchScreen(onOpenSettings = openSettings, onOpenDetail = openDetail, focusSignal = searchFocusSignal) }
                    screen(SETTINGS) { SettingsScreen(onBack = back, onOpenMetadataStatus = { navController.push(METADATA) { launchSingleTop = true } }) }
                    screen(METADATA) { MetadataStatusScreen(onBack = back) }
                    screen(RECAPS) { RecapHubScreen(onBack = back, onOpenRecap = openRecap) }
                    screen(
                        RECAP,
                        listOf(
                            navArgument("year") { type = NavType.IntType },
                            navArgument("month") { type = NavType.IntType; defaultValue = 0 },
                        ),
                    ) { entry ->
                        val year = entry.arguments?.getInt("year") ?: 0
                        val month = entry.arguments?.getInt("month")?.takeIf { it in 1..12 }
                        RecapScreen(year = year, month = month, onClose = back, onOpenDetail = openDetail)
                    }
                    screen(CALENDAR) { CalendarHeatmapScreen(onBack = back) }
                    screen(COMPARE) { CompareScreen(onBack = back, onOpenDetail = openDetail) }

                    screen(TRACK, listOf(navArgument("uri") { type = NavType.StringType }, sharedKeyArg)) { entry ->
                        DetailScreen(DetailTarget.Track(entry.arg("uri")), entry, onBack = back, onOpenDetail = openDetail)
                    }
                    screen(ARTIST, listOf(navArgument("name") { type = NavType.StringType }, sharedKeyArg)) { entry ->
                        DetailScreen(DetailTarget.Artist(entry.arg("name")), entry, onBack = back, onOpenDetail = openDetail)
                    }
                    screen(
                        ALBUM,
                        listOf(
                            navArgument("artist") { type = NavType.StringType },
                            navArgument("album") { type = NavType.StringType },
                            sharedKeyArg,
                        ),
                    ) { entry ->
                        DetailScreen(DetailTarget.Album(entry.arg("artist"), entry.arg("album")), entry, onBack = back, onOpenDetail = openDetail)
                    }
                    screen(SHOW, listOf(navArgument("name") { type = NavType.StringType }, sharedKeyArg)) { entry ->
                        DetailScreen(DetailTarget.Show(entry.arg("name")), entry, onBack = back, onOpenDetail = openDetail)
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = !hidesTabBar(currentRoute),
            enter = slideInVertically(tween(EncoreMotion.NAV_MS, easing = EncoreMotion.IosEasing)) { it } + fadeIn(),
            exit = slideOutVertically(tween(EncoreMotion.NAV_MS, easing = EncoreMotion.IosEasing)) { it } + fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            TabBar(
                current = currentTab,
                atTabRoot = Tab.entries.any { it.route == currentRoute },
                backdrop = glassBackdrop,
                onSelect = { tab ->
                    if (tab == Tab.Search) searchFocusSignal++
                    if (tab.route == currentTab) {
                        navController.popBackStack(tab.route, inclusive = false)
                    } else {
                        openTab(tab)
                    }
                },
            )
        }
    }
}

@Composable
private fun TabBar(current: String?, atTabRoot: Boolean, backdrop: Backdrop, onSelect: (Tab) -> Unit) {
    val pillTabs = remember { Tab.entries.filter { it != Tab.Search } }
    val selectedIndex = pillTabs.indexOfFirst { it.route == current }
    var capsuleIndex by remember { mutableIntStateOf(selectedIndex.coerceAtLeast(0)) }
    LaunchedEffect(selectedIndex) { if (selectedIndex >= 0) capsuleIndex = selectedIndex }

    ProvideGlassBackdrop(backdrop) {
        Row(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(start = 16.dp, end = 16.dp, bottom = TabBarHeight - TabBarPillHeight)
                .height(TabBarPillHeight),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GlassSurface(
                shape = CircleShape,
                style = GlassStyle.Bar,
                modifier = Modifier.weight(1f).fillMaxHeight(),
            ) {
                GlassCapsuleIndicator(
                    selectedIndex = capsuleIndex,
                    count = pillTabs.size,
                    // 曲やアーティストの画面を開いている間は、押されたままに見えないよう消す
                    visible = selectedIndex >= 0 && atTabRoot,
                    tint = EncoreColors.Green.copy(alpha = 0.13f),
                )
                Row(Modifier.fillMaxSize().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    pillTabs.forEach { tab ->
                        val selected = tab.route == current
                        val highlighted = selected && atTabRoot
                        val tint by animateColorAsState(if (highlighted) EncoreColors.Green else EncoreColors.TextPrimary, label = "tabTint")
                        val scale by animateFloatAsState(if (highlighted) 1f else 0.94f, EncoreMotion.bouncy(), label = "tabScale")
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .semantics { this.selected = selected }
                                .pressable(onClick = { onSelect(tab) }, pressedScale = 0.9f, haptic = true, role = Role.Tab),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Icon(
                                tab.icon,
                                contentDescription = null,
                                tint = tint,
                                modifier = Modifier
                                    .size(24.dp)
                                    .graphicsLayer {
                                        scaleX = scale
                                        scaleY = scale
                                    },
                            )
                            Text(tab.label, color = tint, fontSize = 10.sp, fontWeight = FontWeight.Medium, maxLines = 1)
                        }
                    }
                }
            }
            GlassIconButton(
                icon = Tab.Search.icon,
                contentDescription = Tab.Search.label,
                onClick = { onSelect(Tab.Search) },
                size = TabBarPillHeight,
                iconSize = 26.dp,
                selected = current == Tab.Search.route && atTabRoot,
                style = GlassStyle.Bar,
                haptic = true,
            )
        }
    }
}
