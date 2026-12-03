package com.ryuto.encore.domain.insight

import com.ryuto.encore.i18n.Lang
import com.ryuto.encore.i18n.plural
import com.ryuto.encore.i18n.tr
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

internal fun num(value: Number): String = String.format(Locale.US, "%,d", value.toLong())

internal fun dec1(value: Double): String = String.format(Locale.US, "%.1f", value)

private val fullEn = DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.US)
private val mdEn = DateTimeFormatter.ofPattern("MMM d", Locale.US)
private val ymEn = DateTimeFormatter.ofPattern("MMM yyyy", Locale.US)

internal fun LocalDate.jp(): String = if (Lang.isEnglish) format(fullEn) else "${year}年${monthValue}月${dayOfMonth}日"

internal fun LocalDate.md(): String = if (Lang.isEnglish) format(mdEn) else "${monthValue}月${dayOfMonth}日"

internal fun LocalDate.ym(): String = if (Lang.isEnglish) format(ymEn) else "${year}年${monthValue}月"

internal fun LocalDateTime.hm(): String = String.format(Locale.US, "%d:%02d", hour, minute)

internal fun trackLabel(name: String, artist: String?): String =
    if (artist.isNullOrBlank()) name else tr("$name（$artist）", "$name by $artist")

internal fun sheetOf(vararg pairs: Pair<String, String?>): Map<String, String> =
    linkedMapOf<String, String>().apply { pairs.forEach { (k, v) -> if (!v.isNullOrBlank()) put(k, v) } }

internal fun countryName(code: String): String =
    runCatching { Locale.Builder().setRegion(code).build().getDisplayCountry(Lang.locale) }.getOrNull()
        ?.ifBlank { null } ?: code

internal fun count(n: Number, ja: String, one: String, many: String): String =
    tr("${num(n)}$ja", "${num(n)} ${plural(n, one, many)}")

internal fun playsText(n: Number): String = count(n, "回", "play", "plays")

internal fun yearLabel(year: Any): String = tr("${year}年", "$year")

internal fun yearsAgo(n: Number): String = tr("${n}年前", "${n} ${plural(n, "year", "years")} ago")

internal fun unitFor(n: Number, ja: String, one: String, many: String): String = tr(ja, plural(n, one, many))
