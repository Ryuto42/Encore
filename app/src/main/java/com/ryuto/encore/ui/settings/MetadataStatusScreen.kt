package com.ryuto.encore.ui.settings

import androidx.compose.animation.core.animateFloatAsState
import com.ryuto.encore.i18n.Lang
import com.ryuto.encore.i18n.tr
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ryuto.encore.AppContainer
import com.ryuto.encore.LocalAppContainer
import com.ryuto.encore.data.db.ArtistSourceRow
import com.ryuto.encore.data.db.MetaProgress
import com.ryuto.encore.data.db.MetaSource
import com.ryuto.encore.data.db.SourceCount
import com.ryuto.encore.data.spotify.MetadataWorkState
import com.ryuto.encore.ui.components.LargeTitleList
import com.ryuto.encore.ui.components.formatNumber
import com.ryuto.encore.ui.theme.EncoreColors
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.sample
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

data class SourceShare(val label: String, val count: Int, val color: Color)

data class MetadataStatusUi(
    val work: MetadataWorkState = MetadataWorkState.Idle,
    val blockedUntil: Long? = null,
    val catalogReady: Boolean = false,
    val tracks: MetaProgress? = null,
    val artists: MetaProgress? = null,
    val trackShares: List<SourceShare> = emptyList(),
    val artistShares: List<SourceShare> = emptyList(),
)

@OptIn(FlowPreview::class)
class MetadataStatusViewModel(private val container: AppContainer) : ViewModel() {
    private val dao = container.database.metadataDao()

    val state: StateFlow<MetadataStatusUi> = combine(
        combine(container.spotifySync.metadataState, container.spotifyStore.apiBlockedUntil, container.spotifyStore.catalogReady, ::Triple),
        dao.observeTrackProgress().sample(1_000),
        dao.observeArtistProgress().sample(1_000),
        dao.observeTrackSources().sample(1_000),
        dao.observeArtistSources().sample(1_000),
    ) { (work, blocked, ready), tracks, artists, trackSources, artistRows ->
        MetadataStatusUi(
            work = work,
            blockedUntil = blocked?.takeIf { it > System.currentTimeMillis() },
            catalogReady = ready,
            tracks = tracks,
            artists = artists,
            trackShares = trackShares(trackSources, tracks.total),
            artistShares = artistShares(artistRows, artists.total),
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MetadataStatusUi())

    private var fetchJob: Job? = null

    fun fetchNow() {
        if (fetchJob?.isActive == true) return
        fetchJob = viewModelScope.launch {
            if (container.networkConsent.ensureAllowed(tr("メタデータの取得", "fetching metadata"))) {
                container.spotifySync.enqueueMetadata(replace = true, allowMetered = !container.networkPolicy.isNotMeteredStrictly())
            }
        }
    }

    private fun trackShares(sources: List<SourceCount>, total: Int): List<SourceShare> {
        val by = sources.associate { it.source to it.count }
        val known = by.values.sum()
        return listOf(
            SourceShare("Spotify API", by[MetaSource.SPOTIFY] ?: 0, EncoreColors.Green),
            SourceShare("Spotify oEmbed", by[MetaSource.OEMBED] ?: 0, Color(0xFF7BE0A0)),
            SourceShare("iTunes", by[MetaSource.ITUNES] ?: 0, Color(0xFFFF6FA5)),
            SourceShare(tr("画像なし", "No image"), (by[MetaSource.NONE] ?: 0) + by.filterKeys { it !in TRACK_SOURCES }.values.sum(), EncoreColors.TextTertiary),
            SourceShare(PENDING, (total - known).coerceAtLeast(0), EncoreColors.SurfaceHighest),
        )
    }

    /** アーティストは名前ごとに一番良い取得元を数える（Spotify ＞ 公開ページ ＞ Deezer ＞ 画像なし）。 */
    private fun artistShares(rows: List<ArtistSourceRow>, total: Int): List<SourceShare> {
        val best = rows.groupBy { it.name }.mapValues { (_, list) ->
            when {
                list.any { it.hasImage && it.source == MetaSource.SPOTIFY } -> MetaSource.SPOTIFY
                list.any { it.hasImage && it.source == MetaSource.SPOTIFY_EMBED } -> MetaSource.SPOTIFY_EMBED
                list.any { it.hasImage && it.source == MetaSource.DEEZER } -> MetaSource.DEEZER
                list.any { it.hasImage } -> MetaSource.SPOTIFY
                else -> MetaSource.NONE
            }
        }
        val counts = best.values.groupingBy { it }.eachCount()
        return listOf(
            SourceShare("Spotify API", counts[MetaSource.SPOTIFY] ?: 0, EncoreColors.Green),
            SourceShare(tr("Spotify 公開ページ", "Spotify public page"), counts[MetaSource.SPOTIFY_EMBED] ?: 0, Color(0xFF7BE0A0)),
            SourceShare("Deezer", counts[MetaSource.DEEZER] ?: 0, Color(0xFFA78BFA)),
            SourceShare(tr("画像なし（ジャケットで代用）", "No image (album art used instead)"), counts[MetaSource.NONE] ?: 0, EncoreColors.TextTertiary),
            SourceShare(PENDING, (total - best.size).coerceAtLeast(0), EncoreColors.SurfaceHighest),
        )
    }

    private companion object {
        val TRACK_SOURCES = setOf(MetaSource.SPOTIFY, MetaSource.OEMBED, MetaSource.ITUNES, MetaSource.NONE)
    }
}

private val PENDING get() = tr("未取得", "Not fetched")

@Composable
fun MetadataStatusScreen(onBack: () -> Unit) {
    val container = LocalAppContainer.current
    val vm: MetadataStatusViewModel = viewModel { MetadataStatusViewModel(container) }
    val state by vm.state.collectAsStateWithLifecycle()

    LargeTitleList(title = tr("画像の取得状況", "Image fetch status"), onBack = onBack, bottomPadding = 0.dp) {
        item(key = "status_header") { SectionHeader(tr("状態", "Status"), info = STATUS_INFO) }
        item(key = "status") {
            SettingsGroup {
                SettingsRow(title = tr("いまの状態", "Current status"), value = statusText(state), valueColor = statusColor(state))
                state.blockedUntil?.let {
                    SettingsRow(title = "Spotify API", value = tr("制限中（${formatClock(it)} ごろ解除）", "Limited (lifts around ${formatClock(it)})"), valueColor = EncoreColors.Down)
                }
                SettingsRow(
                    title = if (state.work is MetadataWorkState.Running) tr("取得中…", "Fetching…") else tr("今すぐ取得", "Fetch now"),
                    titleColor = EncoreColors.Green,
                    enabled = state.catalogReady && state.work !is MetadataWorkState.Running,
                    divider = false,
                    onClick = vm::fetchNow,
                )
            }
        }

        item(key = "tracks_header") { SectionHeader(tr("曲のジャケット", "Album art")) }
        item(key = "tracks") { ShareCard(state.tracks, state.trackShares, unit = tr("曲", "tracks")) }

        item(key = "artists_header") { SectionHeader(tr("アーティスト写真", "Artist photos"), info = ARTISTS_INFO) }
        item(key = "artists") { ShareCard(state.artists, state.artistShares, unit = tr("人", "artists")) }
    }
}

@Composable
private fun ShareCard(progress: MetaProgress?, shares: List<SourceShare>, unit: String) {
    val total = progress?.total ?: 0
    val done = shares.filter { it.label != PENDING }.sumOf { it.count }.coerceAtMost(total)
    SettingsGroup {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            FlowRow(verticalArrangement = Arrangement.Bottom, itemVerticalAlignment = Alignment.Bottom) {
                Text(
                    if (total > 0) "${done * 100L / total}%" else "—",
                    style = MaterialTheme.typography.headlineMedium,
                    color = EncoreColors.TextPrimary,
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    "${formatNumber(done)} / ${formatNumber(total)} $unit",
                    style = MaterialTheme.typography.bodySmall,
                    color = EncoreColors.TextSecondary,
                    modifier = Modifier.padding(bottom = 4.dp),
                )
            }
            StackedBar(shares, total)
            shares.forEach { share -> ShareRow(share, total) }
        }
    }
}

@Composable
private fun StackedBar(shares: List<SourceShare>, total: Int) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(12.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(EncoreColors.SurfaceHighest),
    ) {
        if (total <= 0) return@Row
        shares.filter { it.count > 0 }.forEach { share ->
            key(share.label) {
                val fraction by animateFloatAsState(share.count.toFloat() / total, label = "share")
                if (fraction > 0f) Box(Modifier.weight(fraction).fillMaxHeight().background(share.color))
            }
        }
    }
}

@Composable
private fun ShareRow(share: SourceShare, total: Int) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(10.dp).background(share.color, CircleShape))
        Spacer(Modifier.width(10.dp))
        Text(share.label, style = MaterialTheme.typography.bodyMedium, color = EncoreColors.TextPrimary, modifier = Modifier.weight(1f))
        Text(
            formatNumber(share.count),
            style = MaterialTheme.typography.bodyMedium,
            color = EncoreColors.TextSecondary,
        )
        Spacer(Modifier.width(10.dp))
        Text(
            if (total > 0) String.format(Lang.locale, "%.1f%%", share.count * 100f / total) else "—",
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            color = EncoreColors.TextPrimary,
            textAlign = TextAlign.End,
            maxLines = 1,
            modifier = Modifier.widthIn(min = 56.dp),
        )
    }
}

private fun statusText(state: MetadataStatusUi): String = when {
    !state.catalogReady -> tr("Client ID・Secret が未設定", "Client ID / Secret not set")
    state.work is MetadataWorkState.Running -> tr("取得中", "Fetching")
    state.work is MetadataWorkState.Waiting -> tr("待機中（Wi‑Fi・制限の解除待ち）", "Waiting (for Wi‑Fi or rate limit to lift)")
    (state.tracks?.let { it.done >= it.total } == true) && (state.artistShares.firstOrNull { it.label == PENDING }?.count ?: 0) == 0 -> tr("完了", "Done")
    else -> tr("停止中", "Stopped")
}

private fun statusColor(state: MetadataStatusUi): Color = when (state.work) {
    is MetadataWorkState.Running -> EncoreColors.Green
    else -> EncoreColors.TextSecondary
}

private val clockFormatter = DateTimeFormatter.ofPattern("M/d H:mm", Lang.locale)

private fun formatClock(epochMs: Long): String =
    Instant.ofEpochMilli(epochMs).atZone(ZoneId.systemDefault()).format(clockFormatter)

private val STATUS_INFO get() = tr(
    "Wi‑Fi につながっている間に、よく聴いたものと最近よく聴いているものから順に取得します。Spotify API が制限中は、ほかの取得元に切り替えて止めずに続けます。",
    "While you're on Wi‑Fi, images are fetched starting with your most-played and recently played items. If the Spotify API is rate-limited, fetching continues from other sources without stopping.",
)

private val ARTISTS_INFO get() = tr(
    "同じ人が複数の取得元にあるときは、Spotify API ＞ Spotify 公開ページ ＞ Deezer の順に良いものを数えています。",
    "When the same artist is found in several sources, the best one is counted, in the order Spotify API > Spotify public page > Deezer.",
)
