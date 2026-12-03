package com.ryuto.encore.i18n

import java.util.Locale

/** 言語が変わると Activity が作り直されるので、呼ぶたびに今の Locale を見ればよい。 */
object Lang {
    val isEnglish: Boolean get() = Locale.getDefault().language != "ja"

    val locale: Locale get() = if (isEnglish) Locale.US else Locale.JAPAN
}

fun tr(ja: String, en: String): String = if (Lang.isEnglish) en else ja

fun plural(count: Number, one: String, many: String): String = if (count.toLong() == 1L) one else many
