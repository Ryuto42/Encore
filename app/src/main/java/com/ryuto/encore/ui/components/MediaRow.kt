package com.ryuto.encore.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ryuto.encore.domain.detail.DetailTarget
import com.ryuto.encore.ui.theme.EncoreColors

/** アートワークの色の種。ランキングや検索の RankRow.id と同じ形にして、どの画面でも同じ色になるようにする。 */
val DetailTarget.seed: String
    get() = when (this) {
        is DetailTarget.Track -> uri
        is DetailTarget.Artist -> name
        is DetailTarget.Album -> "$artist\u0001$album"
        is DetailTarget.Show -> name
    }

@Composable
fun MediaRow(
    title: AnnotatedString,
    subtitle: String?,
    seed: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    imageUrl: String? = null,
    style: ArtworkStyle = ArtworkStyle.Square,
    sharedKey: String? = null,
    artworkSize: Dp = 48.dp,
    trailing: String? = null,
    leading: (@Composable () -> Unit)? = null,
    artwork: (@Composable () -> Unit)? = null,
    trailingContent: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .pressable(onClick = onClick, pressedScale = 0.98f)
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        leading?.invoke()
        if (artwork != null) {
            artwork()
        } else {
            Artwork(seed = seed, label = title.text, size = artworkSize, style = style, imageUrl = imageUrl, sharedKey = sharedKey)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = EncoreColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (!subtitle.isNullOrEmpty()) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = EncoreColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (trailing != null) {
            Spacer(Modifier.width(8.dp))
            Text(trailing, style = MaterialTheme.typography.labelSmall, color = EncoreColors.TextTertiary)
        }
        trailingContent?.invoke()
    }
}

@Composable
fun MediaRow(
    title: String,
    subtitle: String?,
    seed: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    imageUrl: String? = null,
    style: ArtworkStyle = ArtworkStyle.Square,
    sharedKey: String? = null,
    artworkSize: Dp = 48.dp,
    trailing: String? = null,
    leading: (@Composable () -> Unit)? = null,
) = MediaRow(
    title = AnnotatedString(title),
    subtitle = subtitle,
    seed = seed,
    onClick = onClick,
    modifier = modifier,
    imageUrl = imageUrl,
    style = style,
    sharedKey = sharedKey,
    artworkSize = artworkSize,
    trailing = trailing,
    leading = leading,
)

@Composable
fun ListSectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 22.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = MaterialTheme.typography.titleLarge, color = EncoreColors.TextPrimary, modifier = Modifier.weight(1f))
        if (actionLabel != null && onAction != null) {
            Text(
                actionLabel,
                style = MaterialTheme.typography.bodyMedium,
                color = EncoreColors.Green,
                modifier = Modifier.pressable(onClick = onAction, pressedScale = 0.92f),
            )
        }
    }
}
