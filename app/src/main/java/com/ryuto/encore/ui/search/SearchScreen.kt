package com.ryuto.encore.ui.search

import com.ryuto.encore.i18n.tr
import com.ryuto.encore.i18n.plural
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SearchOff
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ryuto.encore.LocalAppContainer
import com.ryuto.encore.data.db.RankRow
import com.ryuto.encore.data.spotify.CatalogResults
import com.ryuto.encore.data.spotify.CatalogStatus
import com.ryuto.encore.domain.detail.DetailTarget
import com.ryuto.encore.domain.search.RecentSearch
import com.ryuto.encore.domain.search.SearchResults
import com.ryuto.encore.ui.components.AccountButton
import com.ryuto.encore.ui.components.Artwork
import com.ryuto.encore.ui.components.ArtworkStyle
import com.ryuto.encore.ui.components.EmptyState
import com.ryuto.encore.ui.components.ListSectionHeader
import com.ryuto.encore.ui.components.MediaRow
import com.ryuto.encore.ui.components.TabBarHeight
import com.ryuto.encore.ui.components.formatCount
import com.ryuto.encore.ui.components.formatNumber
import com.ryuto.encore.ui.components.horizontalSafePadding
import com.ryuto.encore.ui.components.openInSpotify
import com.ryuto.encore.ui.components.openSpotifySearch
import com.ryuto.encore.ui.components.pressable
import com.ryuto.encore.ui.components.reveal
import com.ryuto.encore.ui.components.seed
import com.ryuto.encore.ui.theme.EncoreColors
import kotlinx.coroutines.delay

private const val KEY_PREFIX = "search"
private const val AUTO_FOCUS_DELAY_MS = 120L

@Composable
fun SearchScreen(
    onOpenSettings: () -> Unit,
    onOpenDetail: (DetailTarget, String?) -> Unit = { _, _ -> },
    focusSignal: Int = 0,
) {
    val container = LocalAppContainer.current
    val vm: SearchViewModel = viewModel {
        SearchViewModel(
            container.searchRepository,
            container.statsRepository.playCount,
            container.spotifyCatalog,
            container.networkPolicy,
            container.networkConsent,
        )
    }
    val recent by vm.recent.collectAsStateWithLifecycle()
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val focusRequester = remember { FocusRequester() }
    var focused by remember { mutableStateOf(false) }
    val active = focused || vm.query.isNotEmpty()
    val seen = remember { mutableSetOf<String>() }

    val cancel: () -> Unit = {
        vm.updateQuery("")
        focusManager.clearFocus()
        keyboard?.hide()
    }
    BackHandler(enabled = active, onBack = cancel)

    // 検索ボタンを押したときだけ、すぐ入力できるようにフォーカスしてキーボードを出す
    // （詳細から戻ったときは出さないよう、処理済みの合図を覚えておく）
    var handledSignal by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(focusSignal) {
        if (focusSignal == handledSignal) return@LaunchedEffect
        handledSignal = focusSignal
        delay(AUTO_FOCUS_DELAY_MS)
        runCatching { focusRequester.requestFocus() }
        keyboard?.show()
    }

    val dismissKeyboard = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput && available.y != 0f) {
                    keyboard?.hide()
                    focusManager.clearFocus()
                }
                return Offset.Zero
            }
        }
    }
    val open: (DetailTarget, String, String?, String?, String) -> Unit = { target, title, subtitle, imageUrl, sharedKey ->
        vm.remember(RecentSearch.of(target, title, subtitle, imageUrl))
        focusManager.clearFocus()
        keyboard?.hide()
        onOpenDetail(target, sharedKey)
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(EncoreColors.Background)
            .statusBarsPadding()
            .horizontalSafePadding(),
    ) {
        AnimatedVisibility(
            visible = !active,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut(),
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 12.dp, top = 48.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    tr("検索", "Search"),
                    style = MaterialTheme.typography.displaySmall,
                    color = EncoreColors.TextPrimary,
                    modifier = Modifier.weight(1f),
                )
                AccountButton(onOpenSettings)
            }
        }
        Spacer(Modifier.height(8.dp))
        SearchField(
            query = vm.query,
            active = active,
            onQueryChange = vm::updateQuery,
            onFocusChange = { focused = it },
            onSubmit = {
                vm.submit()
                keyboard?.hide()
            },
            onCancel = cancel,
            focusRequester = focusRequester,
        )
        AnimatedVisibility(
            visible = vm.query.isNotBlank(),
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut(),
        ) {
            FilterChips(selected = vm.filter, onSelect = vm::selectFilter)
        }
        Spacer(Modifier.height(4.dp))

        // キーボードが出ている間は、結果の最後までキーボードの上へスクロールできるようにする
        val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        val imeBottom = WindowInsets.ime.asPaddingValues().calculateBottomPadding()
        val contentPadding = PaddingValues(bottom = max(TabBarHeight + navBottom, imeBottom) + 24.dp)
        Crossfade(
            targetState = vm.query.isBlank(),
            label = "searchContent",
            modifier = Modifier.weight(1f).nestedScroll(dismissKeyboard),
        ) { blank ->
            if (blank) {
                LazyColumn(Modifier.fillMaxSize(), contentPadding = contentPadding) {
                    recentSection(
                        recent = recent,
                        onQuery = { vm.updateQuery(it) },
                        onOpen = { item, target ->
                            vm.remember(item)
                            onOpenDetail(target, null)
                        },
                        onRemove = vm::removeRecent,
                        onClear = vm::clearRecent,
                    )
                    topArtistsSection(vm.topArtists, seen) { row, sharedKey ->
                        open(DetailTarget.Artist(row.id), row.title, tr("アーティスト", "Artist"), row.imageUrl, sharedKey)
                    }
                }
            } else {
                val results = vm.results
                val context = LocalContext.current
                LazyColumn(Modifier.fillMaxSize(), contentPadding = contentPadding) {
                    when {
                        results == null -> item(key = "loading") { Loading() }
                        results.isEmpty -> item(key = "none") {
                            EmptyState(
                                icon = Icons.Rounded.SearchOff,
                                title = tr("見つかりませんでした", "No results"),
                                message = tr("「${results.query}」を聴いた記録はありません。", "You haven't played anything matching \"${results.query}\"."),
                                modifier = Modifier.animateItem(),
                            )
                        }
                        else -> resultSections(
                            results = results,
                            filter = vm.filter,
                            seen = seen,
                            onShowAll = vm::selectFilter,
                            onOpen = open,
                        )
                    }
                    if (results != null) {
                        catalogSection(vm.catalogResults, vm.filter, seen) { uri, webUrl ->
                            vm.submit()
                            openInSpotify(context, uri, webUrl)
                        }
                    }
                    if (results != null && vm.catalogOnRequest && vm.filter != SearchFilter.SHOWS) {
                        item(key = "catalog:on-request") {
                            CatalogOnRequestRow(Modifier.animateItem(), vm::searchCatalogOnMobile)
                        }
                    }
                    item(key = "spotify") {
                        SpotifySearchRow(vm.query.trim(), Modifier.animateItem()) {
                            vm.submit()
                            openSpotifySearch(context, vm.query.trim())
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchField(
    query: String,
    active: Boolean,
    onQueryChange: (String) -> Unit,
    onFocusChange: (Boolean) -> Unit,
    onSubmit: () -> Unit,
    onCancel: () -> Unit,
    focusRequester: FocusRequester,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier
                .weight(1f)
                .heightIn(min = 38.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(EncoreColors.SurfaceHigh)
                .pressable(onClick = { focusRequester.requestFocus() }, pressedScale = 1f)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.Search, contentDescription = null, tint = EncoreColors.TextSecondary, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(6.dp))
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                if (query.isEmpty()) {
                    Text(
                        tr("アーティスト、曲、アルバムなど", "Artists, songs, albums, and more"),
                        style = MaterialTheme.typography.bodyLarge,
                        color = EncoreColors.TextTertiary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                BasicTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = EncoreColors.TextPrimary),
                    cursorBrush = SolidColor(EncoreColors.Green),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { onSubmit() }),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester)
                        .onFocusChanged { onFocusChange(it.isFocused) },
                )
            }
            AnimatedVisibility(visible = query.isNotEmpty(), enter = fadeIn() + scaleIn(), exit = fadeOut() + scaleOut()) {
                // 入力欄そのものもタップできるので、消去ボタンは押せる範囲を図柄より広く取る
                Box(
                    Modifier
                        .size(32.dp)
                        .pressable(onClick = {
                            onQueryChange("")
                            focusRequester.requestFocus()
                        }, pressedScale = 0.85f, role = Role.Button),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Rounded.Cancel, contentDescription = tr("クリア", "Clear"), tint = EncoreColors.TextTertiary, modifier = Modifier.size(18.dp))
                }
            }
        }
        AnimatedVisibility(
            visible = active,
            enter = expandHorizontally() + slideInHorizontally { it } + fadeIn(),
            exit = shrinkHorizontally() + slideOutHorizontally { it } + fadeOut(),
        ) {
            Text(
                tr("キャンセル", "Cancel"),
                style = MaterialTheme.typography.bodyLarge,
                color = EncoreColors.Green,
                maxLines = 1,
                modifier = Modifier
                    .padding(start = 12.dp)
                    .pressable(onClick = onCancel, pressedScale = 0.92f),
            )
        }
    }
}

@Composable
private fun FilterChips(selected: SearchFilter, onSelect: (SearchFilter) -> Unit) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.padding(top = 12.dp),
    ) {
        items(SearchFilter.entries, key = { it.name }) { filter ->
            val isSelected = filter == selected
            val bg by animateColorAsState(if (isSelected) EncoreColors.Green else EncoreColors.SurfaceHigh, label = "chipBg")
            val fg by animateColorAsState(if (isSelected) Color.Black else EncoreColors.TextPrimary, label = "chipFg")
            Box(
                Modifier
                    .clip(CircleShape)
                    .background(bg)
                    .semantics { this.selected = isSelected }
                    .pressable(onClick = { onSelect(filter) }, pressedScale = 0.94f, haptic = true, role = Role.Tab)
                    .padding(horizontal = 16.dp, vertical = 7.dp),
            ) {
                Text(filter.label, color = fg, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

private fun LazyListScope.recentSection(
    recent: List<RecentSearch>,
    onQuery: (String) -> Unit,
    onOpen: (RecentSearch, DetailTarget) -> Unit,
    onRemove: (RecentSearch) -> Unit,
    onClear: () -> Unit,
) {
    if (recent.isEmpty()) return
    item(key = "recent:header") {
        ListSectionHeader(tr("最近の検索", "Recent searches"), Modifier.animateItem(), actionLabel = tr("消去", "Clear"), onAction = onClear)
    }
    items(recent, key = { "recent:${it.kind}:${it.extra}:${it.key}" }) { item ->
        val target = item.target
        val removeButton: @Composable () -> Unit = {
            Box(
                Modifier
                    .padding(start = 4.dp)
                    .size(36.dp)
                    .pressable(onClick = { onRemove(item) }, pressedScale = 0.85f, role = Role.Button),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.Close, contentDescription = tr("「${item.title}」を削除", "Remove \"${item.title}\""), tint = EncoreColors.TextTertiary, modifier = Modifier.size(20.dp))
            }
        }
        if (target == null) {
            MediaRow(
                title = AnnotatedString(item.title),
                subtitle = null,
                seed = item.key,
                onClick = { onQuery(item.title) },
                modifier = Modifier.animateItem(),
                artwork = {
                    Box(
                        Modifier
                            .size(48.dp)
                            .background(EncoreColors.SurfaceHigh, RoundedCornerShape(8.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Rounded.Search, contentDescription = null, tint = EncoreColors.TextSecondary, modifier = Modifier.size(22.dp))
                    }
                },
                trailingContent = removeButton,
            )
        } else {
            MediaRow(
                title = AnnotatedString(item.title),
                subtitle = item.subtitle,
                seed = target.seed,
                onClick = { onOpen(item, target) },
                modifier = Modifier.animateItem(),
                imageUrl = item.imageUrl,
                style = if (target is DetailTarget.Artist) ArtworkStyle.Circle else ArtworkStyle.Square,
                trailingContent = removeButton,
            )
        }
    }
}

private fun LazyListScope.topArtistsSection(
    artists: List<RankRow>?,
    seen: MutableSet<String>,
    onOpen: (RankRow, String) -> Unit,
) {
    if (artists.isNullOrEmpty()) return
    item(key = "top:header") { ListSectionHeader(tr("よく聴くアーティスト", "Top artists"), Modifier.animateItem()) }
    val rows = artists.chunked(3)
    itemsIndexed(rows, key = { index, _ -> "top:row:$index" }) { rowIndex, chunk ->
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
        ) {
            chunk.forEachIndexed { index, artist ->
                val sharedKey = "$KEY_PREFIX-top|${DetailTarget.Artist(artist.id).key}"
                Column(
                    Modifier
                        .weight(1f)
                        .reveal(seen, "top:${artist.id}", delayMillis = (rowIndex * 3 + index) * 40)
                        .pressable(onClick = { onOpen(artist, sharedKey) }, pressedScale = 0.95f)
                        .padding(vertical = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Artwork(
                        seed = artist.id,
                        label = artist.title,
                        size = 96.dp,
                        style = ArtworkStyle.Circle,
                        imageUrl = artist.imageUrl,
                        sharedKey = sharedKey,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        artist.title,
                        style = MaterialTheme.typography.labelLarge,
                        color = EncoreColors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                    Text(formatCount(artist.plays), style = MaterialTheme.typography.labelSmall, color = EncoreColors.TextTertiary)
                }
            }
            repeat(3 - chunk.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

private enum class Kind(val filter: SearchFilter, private val ja: String, private val en: String, val preview: Int) {
    Tracks(SearchFilter.TRACKS, "曲", "Songs", 4),
    Artists(SearchFilter.ARTISTS, "アーティスト", "Artists", 3),
    Albums(SearchFilter.ALBUMS, "アルバム", "Albums", 4),
    Shows(SearchFilter.SHOWS, "ポッドキャスト", "Podcasts", 3);

    val label: String get() = tr(ja, en)
}

private fun SearchResults.rows(kind: Kind) = when (kind) {
    Kind.Tracks -> tracks
    Kind.Artists -> artists
    Kind.Albums -> albums
    Kind.Shows -> shows
}

private fun LazyListScope.resultSections(
    results: SearchResults,
    filter: SearchFilter,
    seen: MutableSet<String>,
    onShowAll: (SearchFilter) -> Unit,
    onOpen: (DetailTarget, String, String?, String?, String) -> Unit,
) {
    val kinds = if (filter == SearchFilter.ALL) Kind.entries else Kind.entries.filter { it.filter == filter }
    var anything = false
    kinds.forEach { kind ->
        val rows = results.rows(kind)
        if (rows.isEmpty()) return@forEach
        anything = true
        val shown = if (filter == SearchFilter.ALL) rows.take(kind.preview) else rows
        if (filter == SearchFilter.ALL) {
            item(key = "h:${kind.name}") {
                ListSectionHeader(
                    kind.label,
                    Modifier.animateItem(),
                    actionLabel = if (rows.size > kind.preview) tr("すべて表示", "Show all") else null,
                    onAction = { onShowAll(kind.filter) },
                )
            }
        }
        items(shown, key = { "r:${kind.name}:${it.id}" }) { row ->
            ResultRow(row, kind, results.query, seen, onOpen, Modifier.animateItem())
        }
    }
    if (!anything) {
        item(key = "none:${filter.name}") {
            EmptyState(
                icon = Icons.Rounded.SearchOff,
                title = tr("見つかりませんでした", "No results"),
                message = tr("${filter.label}に「${results.query}」を含むものはありません。", "No ${filter.label.lowercase(java.util.Locale.US)} matching \"${results.query}\"."),
                modifier = Modifier.animateItem(),
            )
        }
    }
}

@Composable
private fun ResultRow(
    row: RankRow,
    kind: Kind,
    query: String,
    seen: MutableSet<String>,
    onOpen: (DetailTarget, String, String?, String?, String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val target = when (kind) {
        Kind.Tracks -> DetailTarget.Track(row.id)
        Kind.Artists -> DetailTarget.Artist(row.id)
        Kind.Albums -> DetailTarget.Album(row.subtitle.orEmpty(), row.title)
        Kind.Shows -> DetailTarget.Show(row.id)
    }
    val subtitle = when (kind) {
        Kind.Tracks -> listOfNotNull(tr("曲", "Song"), row.subtitle).joinToString(" · ")
        Kind.Artists -> tr("アーティスト · ${formatNumber(row.extra)}曲", "Artist · ${formatNumber(row.extra)} ${plural(row.extra, "song", "songs")}")
        Kind.Albums -> listOfNotNull(tr("アルバム", "Album"), row.subtitle).joinToString(" · ")
        Kind.Shows -> row.subtitle?.let { tr("エピソード · $it", "Episode · $it") } ?: tr("ポッドキャスト · ${formatNumber(row.extra)}エピソード", "Podcast · ${formatNumber(row.extra)} ${plural(row.extra, "episode", "episodes")}")
    }
    val sharedKey = "$KEY_PREFIX|${target.key}"
    MediaRow(
        title = highlight(row.title, query),
        subtitle = subtitle,
        seed = row.id,
        onClick = { onOpen(target, row.title, subtitle, row.imageUrl, sharedKey) },
        modifier = modifier.reveal(seen, "r:${kind.name}:${row.id}"),
        imageUrl = row.imageUrl,
        style = if (kind == Kind.Artists) ArtworkStyle.Circle else ArtworkStyle.Square,
        sharedKey = sharedKey,
        trailing = formatCount(row.plays),
    )
}

private fun highlight(text: String, query: String): AnnotatedString {
    val start = if (query.isEmpty()) -1 else text.indexOf(query, ignoreCase = true)
    if (start < 0) return AnnotatedString(text)
    return buildAnnotatedString {
        append(text.substring(0, start))
        withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(text.substring(start, start + query.length)) }
        append(text.substring(start + query.length))
    }
}

private fun LazyListScope.catalogSection(
    catalog: CatalogResults?,
    filter: SearchFilter,
    seen: MutableSet<String>,
    onOpen: (uri: String, webUrl: String) -> Unit,
) {
    if (catalog == null || catalog.status != CatalogStatus.OK) return
    val all = filter == SearchFilter.ALL
    // 同じ ID が重なると LazyColumn のキーが衝突して落ちるので、念のため取り除く
    val artists = if (all || filter == SearchFilter.ARTISTS) catalog.artists.distinctBy { it.id }.take(if (all) 3 else 10) else emptyList()
    val tracks = if (all || filter == SearchFilter.TRACKS) catalog.tracks.distinctBy { it.id }.take(if (all) 5 else 10) else emptyList()
    val albums = if (all || filter == SearchFilter.ALBUMS) catalog.albums.distinctBy { it.id }.take(if (all) 3 else 10) else emptyList()
    if (artists.isEmpty() && tracks.isEmpty() && albums.isEmpty()) return

    item(key = "catalog:header") { ListSectionHeader(tr("Spotify で見つかった項目", "Found on Spotify"), Modifier.animateItem()) }
    items(artists, key = { "catalog:artist:${it.id}" }) { artist ->
        MediaRow(
            title = artist.name,
            subtitle = tr("アーティスト", "Artist"),
            seed = artist.name,
            imageUrl = artist.imageUrl,
            style = ArtworkStyle.Circle,
            onClick = { onOpen(artist.uri, "https://open.spotify.com/artist/${artist.id}") },
            modifier = Modifier.animateItem().reveal(seen, "catalog:artist:${artist.id}"),
        )
    }
    items(tracks, key = { "catalog:track:${it.id}" }) { track ->
        MediaRow(
            title = track.name,
            subtitle = listOfNotNull(tr("曲", "Song"), track.artistName).joinToString(" · "),
            seed = track.uri,
            imageUrl = track.imageUrl,
            onClick = { onOpen(track.uri, "https://open.spotify.com/track/${track.id}") },
            modifier = Modifier.animateItem().reveal(seen, "catalog:track:${track.id}"),
        )
    }
    items(albums, key = { "catalog:album:${it.id}" }) { album ->
        MediaRow(
            title = album.name,
            subtitle = listOfNotNull(tr("アルバム", "Album"), album.artistName, album.releaseDate?.take(4)).joinToString(" · "),
            seed = "${album.artistName}\u0001${album.name}",
            imageUrl = album.imageUrl,
            onClick = { onOpen(album.uri, "https://open.spotify.com/album/${album.id}") },
            modifier = Modifier.animateItem().reveal(seen, "catalog:album:${album.id}"),
        )
    }
}

@Composable
private fun CatalogOnRequestRow(modifier: Modifier = Modifier, onClick: () -> Unit) {
    MediaRow(
        title = AnnotatedString(tr("Spotify でも検索（モバイル通信）", "Search Spotify too (mobile data)")),
        subtitle = tr("Wi‑Fi に接続していないため、自動では検索していません", "Not searched automatically because you're not on Wi‑Fi"),
        seed = "catalog",
        onClick = onClick,
        modifier = modifier.padding(top = 8.dp),
        artwork = {
            Box(
                Modifier
                    .size(48.dp)
                    .background(EncoreColors.SurfaceHigh, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.Search, contentDescription = null, tint = EncoreColors.Green, modifier = Modifier.size(24.dp))
            }
        },
    )
}

@Composable
private fun SpotifySearchRow(query: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    MediaRow(
        title = buildAnnotatedString {
            append(tr("Spotify で “", "Search Spotify for “"))
            withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(query) }
            append(tr("” を検索", "”"))
        },
        subtitle = tr("まだ聴いていない曲を探す", "Find songs you haven't played yet"),
        seed = "spotify",
        onClick = onClick,
        modifier = modifier.padding(top = 8.dp),
        artwork = {
            Box(
                Modifier
                    .size(48.dp)
                    .background(EncoreColors.Green, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.Search, contentDescription = null, tint = Color.Black, modifier = Modifier.size(24.dp))
            }
        },
    )
}

@Composable
private fun Loading() {
    Box(Modifier.fillMaxWidth().padding(vertical = 48.dp), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(color = EncoreColors.Green, strokeWidth = 3.dp, modifier = Modifier.size(28.dp))
    }
}
