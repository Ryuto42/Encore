package com.ryuto.encore.ui.components

import com.ryuto.encore.i18n.Lang
import com.ryuto.encore.i18n.plural
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val dateFormatterJa = DateTimeFormatter.ofPattern("yyyy年M月d日", Locale.JAPAN)
private val dateFormatterEn = DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.US)
private val shortDateFormatterJa = DateTimeFormatter.ofPattern("yyyy/M/d", Locale.JAPAN)
private val shortDateFormatterEn = DateTimeFormatter.ofPattern("M/d/yyyy", Locale.US)

fun formatCount(count: Int): String =
    if (Lang.isEnglish) "${formatNumber(count)} ${plural(count, "play", "plays")}" else String.format(Locale.JAPAN, "%,d回", count)

fun formatNumber(value: Number): String = String.format(Locale.US, "%,d", value.toLong())

fun formatDuration(ms: Long): String {
    val minutes = ms / 60_000
    val en = Lang.isEnglish
    return when {
        minutes >= 600 -> if (en) "${formatNumber(minutes / 60)} hr" else String.format(Locale.JAPAN, "%,d時間", minutes / 60)
        minutes >= 60 -> if (en) "${minutes / 60} hr ${minutes % 60} min" else "${minutes / 60}時間${minutes % 60}分"
        else -> if (en) "$minutes min" else "${minutes}分"
    }
}

fun formatDate(epochMs: Long): String =
    Instant.ofEpochMilli(epochMs).atZone(ZoneId.systemDefault()).format(if (Lang.isEnglish) dateFormatterEn else dateFormatterJa)

fun formatShortDate(epochMs: Long): String =
    Instant.ofEpochMilli(epochMs).atZone(ZoneId.systemDefault()).format(if (Lang.isEnglish) shortDateFormatterEn else shortDateFormatterJa)
