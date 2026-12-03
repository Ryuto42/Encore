package com.ryuto.encore.ui.compare

import androidx.compose.animation.AnimatedContent
import com.ryuto.encore.i18n.tr
import com.ryuto.encore.i18n.plural
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.ArrowDropUp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ryuto.encore.LocalAppContainer
import com.ryuto.encore.data.db.RankRow
import com.ryuto.encore.domain.compare.CompareCategory
import com.ryuto.encore.domain.compare.CompareLists
import com.ryuto.encore.domain.compare.ComparePreset
import com.ryuto.encore.domain.compare.CompareSummary
import com.ryuto.encore.domain.compare.Mover
import com.ryuto.encore.domain.detail.DetailTarget
import com.ryuto.encore.ui.components.Artwork
import com.ryuto.encore.ui.components.ArtworkStyle
import com.ryuto.encore.ui.components.LargeTitleList
import com.ryuto.encore.ui.components.ListSectionHeader
import com.ryuto.encore.ui.components.MediaRow
import com.ryuto.encore.ui.components.SegmentedControl
import com.ryuto.encore.ui.components.formatCount
import com.ryuto.encore.ui.components.formatDuration
import com.ryuto.encore.ui.components.formatNumber
import com.ryuto.encore.ui.components.pressable
import com.ryuto.encore.ui.theme.EncoreColors
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToLong

@Composable
fun CompareScreen(
    onBack: () -> Unit,
    onOpenDetail: (DetailTarget, String?) -> Unit = { _, _ -> },
) {
    val container = LocalAppContainer.current
    val vm = viewModel { CompareViewModel(container.compareRepository, container.statsRepository.playCount) }
    val state by vm.state.collectAsStateWithLifecycle()
    var picking by rememberSaveable { mutableStateOf<String?>(null) }

    LargeTitleList(title = tr("期間比較", "Compare"), onBack = onBack, bottomPadding = 0.dp) {
        item(key = "presets") {
            PresetChips(state.preset) { preset ->
                vm.selectPreset(preset)
                if (preset == ComparePreset.CUSTOM) picking = "A"
            }
        }
        item(key = "periods") {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PeriodCard(state.labelA, rangeLabel(state.rangeA), ColorA, state.preset == ComparePreset.CUSTOM, Modifier.weight(1f)) { picking = "A" }
                PeriodCard(state.labelB, rangeLabel(state.rangeB), ColorB, state.preset == ComparePreset.CUSTOM, Modifier.weight(1f)) { picking = "B" }
            }
        }

        val result = state.result
        if (result == null) {
            item(key = "loading") {
                Box(Modifier.fillMaxWidth().padding(vertical = 64.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = EncoreColors.Green, strokeWidth = 3.dp, modifier = Modifier.size(28.dp))
                }
            }
            return@LargeTitleList
        }

        item(key = "metrics") {
            Column(Modifier.alpha(if (state.loading) 0.6f else 1f)) {
                MetricsGrid(result.a, result.b, state.labelB)
            }
        }
        item(key = "category") {
            SegmentedControl(
                items = CompareCategory.entries.map { it.label },
                selectedIndex = state.category.ordinal,
                onSelect = { vm.selectCategory(CompareCategory.entries[it]) },
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 20.dp),
            )
        }
        val lists = if (state.category == CompareCategory.ARTISTS) result.artists else result.tracks
        listSections(lists, state.category, state.labelA, state.labelB, onOpenDetail)

        if (result.hoursA.any { it > 0 } || result.hoursB.any { it > 0 }) {
            item(key = "hours_header") { ListSectionHeader(tr("時間帯", "Time of day")) }
            item(key = "hours") { HourlyOverlayChart(result.hoursA, result.hoursB, state.labelA, state.labelB) }
        }
    }

    when (picking) {
        "A" -> RangePickerDialog(tr("${state.labelA}を選択", "Select ${state.labelA.lowercase(java.util.Locale.US)}"), onDismiss = { picking = null }) {
            picking = null
            vm.setRangeA(it)
        }
        "B" -> RangePickerDialog(tr("${state.labelB}を選択", "Select ${state.labelB.lowercase(java.util.Locale.US)}"), onDismiss = { picking = null }) {
            picking = null
            vm.setRangeB(it)
        }
    }
}

@Composable
private fun PresetChips(selected: ComparePreset, onSelect: (ComparePreset) -> Unit) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(ComparePreset.entries, key = { it.name }) { preset ->
            val isSelected = preset == selected
            val bg by animateColorAsState(if (isSelected) EncoreColors.Green else EncoreColors.SurfaceHigh, label = "chipBg")
            val fg by animateColorAsState(if (isSelected) Color.Black else EncoreColors.TextPrimary, label = "chipFg")
            Box(
                Modifier
                    .clip(CircleShape)
                    .background(bg)
                    .semantics { this.selected = isSelected }
                    .pressable(onClick = { onSelect(preset) }, haptic = true, role = Role.Tab)
                    .padding(horizontal = 14.dp, vertical = 8.dp),
            ) {
                Text(preset.label, color = fg, style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

@Composable
private fun PeriodCard(label: String, range: String, color: Color, editable: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier
            .clip(RoundedCornerShape(12.dp))
            .background(EncoreColors.Surface)
            .pressable(onClick = onClick, enabled = editable, pressedScale = 0.97f, role = Role.Button)
            .padding(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Dot(color)
            Spacer(Modifier.width(6.dp))
            Text(label, style = MaterialTheme.typography.labelLarge, color = EncoreColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.height(2.dp))
        AnimatedContent(range, transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(150)) }, label = "range") {
            Text(
                it,
                style = MaterialTheme.typography.bodySmall,
                color = if (editable) EncoreColors.Green else EncoreColors.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

private class MetricSpec(val label: String, val a: Double, val b: Double, val format: (Double) -> String)

@Composable
private fun MetricsGrid(a: CompareSummary, b: CompareSummary, labelB: String) {
    val count: (Double) -> String = { formatNumber(it.roundToLong()) }
    val hero = MetricSpec(tr("総再生時間", "Total listening time"), a.ms.toDouble(), b.ms.toDouble()) { formatDuration(it.toLong()) }
    val specs = listOf(
        MetricSpec(tr("再生回数", "Plays"), a.plays.toDouble(), b.plays.toDouble()) { formatCount(it.roundToLong().toInt()) },
        MetricSpec(tr("曲数", "Tracks"), a.tracks.toDouble(), b.tracks.toDouble()) { tr(count(it) + "曲", count(it) + " " + plural(it.roundToLong(), "track", "tracks")) },
        MetricSpec(tr("アーティスト数", "Artists"), a.artists.toDouble(), b.artists.toDouble()) { tr(count(it) + "組", count(it) + " " + plural(it.roundToLong(), "artist", "artists")) },
        MetricSpec(tr("新しく聴いたアーティスト", "New artists"), a.newArtists.toDouble(), b.newArtists.toDouble()) { tr(count(it) + "組", count(it) + " " + plural(it.roundToLong(), "artist", "artists")) },
    )
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        MetricTile(hero, labelB, large = true, modifier = Modifier.fillMaxWidth())
        specs.chunked(2).forEach { pair ->
            Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                pair.forEach { MetricTile(it, labelB, large = false, modifier = Modifier.weight(1f).fillMaxHeight()) }
            }
        }
    }
}

@Composable
private fun MetricTile(spec: MetricSpec, labelB: String, large: Boolean, modifier: Modifier) {
    Column(
        modifier
            .clip(RoundedCornerShape(12.dp))
            .background(EncoreColors.Surface)
            .padding(14.dp),
    ) {
        Text(spec.label, style = MaterialTheme.typography.labelMedium, color = EncoreColors.TextSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.weight(1f))
        Spacer(Modifier.height(4.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            CountUpText(
                value = spec.a,
                format = spec.format,
                style = if (large) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.titleLarge,
                color = EncoreColors.TextPrimary,
            )
            DeltaBadge(spec.a, spec.b)
        }
        Spacer(Modifier.height(2.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("$labelB ", style = MaterialTheme.typography.bodySmall, color = EncoreColors.TextTertiary)
            CountUpText(spec.b, spec.format, MaterialTheme.typography.bodySmall, EncoreColors.TextTertiary)
        }
    }
}

@Composable
private fun DeltaBadge(a: Double, b: Double) {
    val (text, color, up) = when {
        a == b -> Triple("±0%", EncoreColors.TextSecondary, null)
        b == 0.0 -> Triple(tr("新規", "New"), EncoreColors.Up, true)
        else -> {
            val pct = (a - b) / b * 100
            val shown = String.format(Locale.US, if (abs(pct) >= 10) "%,.0f%%" else "%.1f%%", abs(pct))
            Triple(shown, if (pct > 0) EncoreColors.Up else EncoreColors.Down, pct > 0)
        }
    }
    Row(
        Modifier.clip(RoundedCornerShape(6.dp)).background(color.copy(alpha = 0.14f)).padding(start = 2.dp, end = 6.dp, top = 2.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        when (up) {
            true -> Icon(Icons.Rounded.ArrowDropUp, contentDescription = tr("増加", "Increase"), tint = color, modifier = Modifier.size(18.dp))
            false -> Icon(Icons.Rounded.ArrowDropDown, contentDescription = tr("減少", "Decrease"), tint = color, modifier = Modifier.size(18.dp))
            null -> Spacer(Modifier.width(4.dp))
        }
        Text(text, style = MaterialTheme.typography.labelMedium, color = color, fontWeight = FontWeight.SemiBold)
    }
}

private fun LazyListScope.listSections(
    lists: CompareLists,
    category: CompareCategory,
    labelA: String,
    labelB: String,
    onOpenDetail: (DetailTarget, String?) -> Unit,
) {
    val prefix = category.name
    item(key = "$prefix:top_header") { ListSectionHeader(tr("トップ${category.label}", "Top ${category.label.lowercase(java.util.Locale.US)}")) }
    item(key = "$prefix:top") {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TopColumn(labelA, ColorA, lists.topA, category, onOpenDetail, Modifier.weight(1f))
            TopColumn(labelB, ColorB, lists.topB, category, onOpenDetail, Modifier.weight(1f))
        }
    }

    if (lists.risers.isNotEmpty()) {
        item(key = "$prefix:up_header") { ListSectionHeader(tr("順位が上がった", "Moved up")) }
        lists.risers.forEach { mover -> item(key = "$prefix:up:${mover.row.id}") { MoverRow(mover, category, onOpenDetail) } }
    }
    if (lists.fallers.isNotEmpty()) {
        item(key = "$prefix:down_header") { ListSectionHeader(tr("順位が下がった", "Moved down")) }
        lists.fallers.forEach { mover -> item(key = "$prefix:down:${mover.row.id}") { MoverRow(mover, category, onOpenDetail) } }
    }
    if (lists.onlyA.isNotEmpty()) {
        item(key = "$prefix:onlyA_header") { ListSectionHeader(tr("${labelA}だけ", "Only in ${labelA.lowercase(java.util.Locale.US)}")) }
        lists.onlyA.forEach { row -> item(key = "$prefix:onlyA:${row.id}") { OnlyRow(row, category, onOpenDetail) } }
    }
    if (lists.onlyB.isNotEmpty()) {
        item(key = "$prefix:onlyB_header") { ListSectionHeader(tr("${labelB}だけ", "Only in ${labelB.lowercase(java.util.Locale.US)}")) }
        lists.onlyB.forEach { row -> item(key = "$prefix:onlyB:${row.id}") { OnlyRow(row, category, onOpenDetail) } }
    }
}

private fun targetOf(row: RankRow, category: CompareCategory): DetailTarget = when (category) {
    CompareCategory.ARTISTS -> DetailTarget.Artist(row.id)
    CompareCategory.TRACKS -> DetailTarget.Track(row.id)
}

private fun styleOf(category: CompareCategory) = if (category == CompareCategory.ARTISTS) ArtworkStyle.Circle else ArtworkStyle.Square

@Composable
private fun TopColumn(
    label: String,
    color: Color,
    rows: List<RankRow>,
    category: CompareCategory,
    onOpenDetail: (DetailTarget, String?) -> Unit,
    modifier: Modifier,
) {
    Column(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Dot(color)
            Spacer(Modifier.width(6.dp))
            Text(label, style = MaterialTheme.typography.labelLarge, color = EncoreColors.TextSecondary)
        }
        Spacer(Modifier.height(6.dp))
        if (rows.isEmpty()) {
            Text(tr("再生なし", "No plays"), style = MaterialTheme.typography.bodySmall, color = EncoreColors.TextTertiary)
        }
        rows.forEachIndexed { i, row ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .pressable(onClick = { onOpenDetail(targetOf(row, category), null) }, pressedScale = 0.97f)
                    .padding(vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("${i + 1}", style = MaterialTheme.typography.labelMedium, color = EncoreColors.TextTertiary, maxLines = 1, modifier = Modifier.widthIn(min = 16.dp))
                Artwork(seed = row.id, label = row.title, size = 36.dp, style = styleOf(category), imageUrl = row.imageUrl)
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Text(row.title, style = MaterialTheme.typography.bodySmall, color = EncoreColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(formatCount(row.plays), style = MaterialTheme.typography.labelSmall, color = EncoreColors.TextTertiary, maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun MoverRow(mover: Mover, category: CompareCategory, onOpenDetail: (DetailTarget, String?) -> Unit) {
    val row = mover.row
    val up = mover.delta > 0
    MediaRow(
        title = AnnotatedString(row.title),
        subtitle = listOfNotNull(row.subtitle, tr("${mover.rankB}位 → ${mover.rankA}位", "#${mover.rankB} → #${mover.rankA}")).joinToString(" · "),
        seed = row.id,
        imageUrl = row.imageUrl,
        style = styleOf(category),
        onClick = { onOpenDetail(targetOf(row, category), null) },
        trailingContent = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    if (up) Icons.Rounded.ArrowDropUp else Icons.Rounded.ArrowDropDown,
                    contentDescription = if (up) tr("上昇", "Moved up") else tr("下降", "Moved down"),
                    tint = if (up) EncoreColors.Up else EncoreColors.Down,
                )
                Text(
                    "${abs(mover.delta)}",
                    style = MaterialTheme.typography.labelLarge,
                    color = if (up) EncoreColors.Up else EncoreColors.Down,
                )
            }
        },
    )
}

@Composable
private fun OnlyRow(row: RankRow, category: CompareCategory, onOpenDetail: (DetailTarget, String?) -> Unit) {
    MediaRow(
        title = row.title,
        subtitle = row.subtitle,
        seed = row.id,
        imageUrl = row.imageUrl,
        style = styleOf(category),
        trailing = formatCount(row.plays),
        onClick = { onOpenDetail(targetOf(row, category), null) },
    )
}
