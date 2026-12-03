package com.ryuto.encore.ui.recap

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import com.ryuto.encore.domain.recap.DayPart
import com.ryuto.encore.domain.recap.Recap
import com.ryuto.encore.ui.components.formatNumber
import java.time.LocalDate
import java.time.Month
import java.util.Locale
import kotlin.random.Random
import java.time.format.TextStyle as JavaTextStyle

@Immutable
internal data class Swatch(val colors: List<Color>, val accent: Color, val soft: Color) {
    val dark: Color get() = colors.last()

    companion object {
        val Prism = Swatch(
            listOf(Color(0xFF7DF9E9), Color(0xFF2BD15A), Color(0xFFFF4D6D), Color(0xFF8C6CFF), Color(0xFF14321F)),
            accent = Color(0xFFB8F35C), soft = Color(0xFFE8FFD0),
        )
        val Ultraviolet = Swatch(
            listOf(Color(0xFF6C3BFF), Color(0xFFB070FF), Color(0xFF3DDC97), Color(0xFFFF6FB5), Color(0xFF1C1150)),
            accent = Color(0xFFB79CFF), soft = Color(0xFFEDE4FF),
        )
        val Sunset = Swatch(
            listOf(Color(0xFFFF7A59), Color(0xFFFFC857), Color(0xFFE83F6F), Color(0xFF7B3FD1), Color(0xFF3A1230)),
            accent = Color(0xFFFFB36B), soft = Color(0xFFFFE9D6),
        )
        val Lime = Swatch(
            listOf(Color(0xFFC6F35E), Color(0xFF1ED760), Color(0xFF3D7BFF), Color(0xFFFF5C8A), Color(0xFF0E2E24)),
            accent = Color(0xFFD7FF6B), soft = Color(0xFFF2FFD9),
        )
        val Candy = Swatch(
            listOf(Color(0xFFFF8FB1), Color(0xFF9AD0FF), Color(0xFFFFE27A), Color(0xFF7A5CFF), Color(0xFF34163F)),
            accent = Color(0xFFFF9EC0), soft = Color(0xFFFFE6EF),
        )
        val Ocean = Swatch(
            listOf(Color(0xFF4FE3FF), Color(0xFF2F6BFF), Color(0xFF7CFFB2), Color(0xFFB45CFF), Color(0xFF0A1E3C)),
            accent = Color(0xFF7FE9FF), soft = Color(0xFFDDF8FF),
        )
        val All = listOf(Prism, Ultraviolet, Sunset, Lime, Candy, Ocean)
    }
}

internal enum class BackdropStyle { Liquid, Rings, Swirl, Aurora, Streaks }

internal enum class SlideTransition { FadeZoom, Rise, Drop, Push }

/**
 * リキャップを開くたびに変わる演出。seed から決まるので、同じ seed なら回転などで作り直しても同じ見た目になる。
 */
@Immutable
internal class RecapMood(val seed: Long, slides: List<SlideKind>) {
    val swatches: List<Swatch>
    val backdrops: List<BackdropStyle>
    val transitions: List<SlideTransition>

    init {
        val rnd = Random(seed)
        val pool = Swatch.All.shuffled(rnd)
        swatches = slides.indices.map { pool[it % pool.size] }
        val styles = listOf(BackdropStyle.Liquid, BackdropStyle.Rings, BackdropStyle.Swirl)
        var last: BackdropStyle? = null
        backdrops = slides.map { kind ->
            val style = when (kind) {
                SlideKind.Interlude -> BackdropStyle.Streaks
                SlideKind.TotalTime -> BackdropStyle.Liquid
                else -> styles.filter { it != last }.random(rnd)
            }
            last = style
            style
        }
        transitions = slides.map { SlideTransition.entries.random(rnd) }
    }

    fun <T> pick(key: String, options: List<T>): T = options[Random(seed xor key.hashCode().toLong()).nextInt(options.size)]
}

internal val LocalRecapMood = staticCompositionLocalOf { RecapMood(0L, emptyList()) }
internal val LocalSwatch = staticCompositionLocalOf { Swatch.Prism }

internal val LocalSlideDone = staticCompositionLocalOf<() -> Unit> { {} }

internal val LocalRecapEnglish = staticCompositionLocalOf { false }

@Composable
@ReadOnlyComposable
internal fun t(ja: String, en: String): String = if (LocalRecapEnglish.current) en else ja

@Composable
@ReadOnlyComposable
internal fun isEnglish(): Boolean = LocalRecapEnglish.current

internal fun periodLabel(r: Recap, en: Boolean): String = if (!en) {
    r.period.label
} else {
    r.period.month?.let { "${Month.of(it).getDisplayName(JavaTextStyle.FULL, Locale.ENGLISH)} ${r.period.year}" } ?: "${r.period.year}"
}

internal fun periodWord(r: Recap, en: Boolean): String = when {
    en -> if (r.period.isYear) "this year" else "this month"
    else -> r.period.month?.let { "${it}月" } ?: "${r.period.year}年"
}

internal fun minutesText(ms: Long, en: Boolean): String {
    val minutes = ms / 60_000
    return when {
        minutes >= 600 -> if (en) "${formatNumber(minutes / 60)} hr" else "${formatNumber(minutes / 60)}時間"
        minutes >= 60 -> if (en) "${minutes / 60} hr ${minutes % 60} min" else "${minutes / 60}時間${minutes % 60}分"
        else -> if (en) "$minutes min" else "${minutes}分"
    }
}

internal fun dayPartLabel(part: DayPart, en: Boolean): String = if (!en) part.label else when (part) {
    DayPart.MORNING -> "Morning"
    DayPart.DAYTIME -> "Daytime"
    DayPart.NIGHT -> "Evening"
    DayPart.LATE_NIGHT -> "Late night"
}

internal fun monthDay(date: LocalDate, en: Boolean): String = if (en) {
    "${date.month.getDisplayName(JavaTextStyle.SHORT, Locale.ENGLISH)} ${date.dayOfMonth}"
} else {
    "${date.monthValue}月${date.dayOfMonth}日"
}

private fun Recap.span(en: Boolean): String = if (en) (if (period.isYear) "year" else "month") else (if (period.isYear) "1年" else "1か月")

internal fun openingLines(r: Recap, en: Boolean): List<Pair<String, String>> = if (en) listOf(
    "What a ${r.span(true)}\nfull of music" to "We kept count of all of it.",
    "So much happened\nbehind your headphones" to "Let's play it all back.",
    "${periodLabel(r, true)},\nwrapped up" to "Here's everything your ears remember.",
    "Remember how many times\nyou hit play?" to "Don't worry. We counted.",
    "Your ${r.span(true)},\nreplayed in sound" to "Ready?",
) else listOf(
    "今年もたくさんの音楽に\nあふれた${r.span(false)}でしたね" to "ちゃんと数えておきました。",
    "イヤホンの向こうで\nいろんなことがありましたね" to "その全部を、ふり返ってみましょう。",
    "${r.period.label}、\nおつかれさまでした" to "あなたの耳が覚えていること、まとめました。",
    "再生ボタンを押した回数、\n覚えていますか？" to "こちらで全部、数えておきました。",
    "あなたの${r.span(false)}を\n音で再生します" to "準備はいいですか？",
)

internal fun escalationPhrases(en: Boolean): List<List<String>> = if (en) listOf(
    listOf("Nice start", "Look at you!", "Bravo!", "Incredible!", "Out of this world!", "No way?!"),
    listOf("Warming up", "Oh?", "Unstoppable!", "Wild…", "Legendary!", "This is you"),
    listOf("Sound check", "Getting into it!", "Speeding up!", "Full volume!", "Off the charts!", "We bow down"),
    listOf("Just the beginning", "Good pace!", "Still climbing!", "Unreal!", "New record!", "Well played"),
) else listOf(
    listOf("いい感じ", "さすがです！", "ブラボー！", "圧巻です！", "もはや異次元！", "嘘でしょ？"),
    listOf("まだまだ", "おっ？", "止まらない！", "すごすぎる…", "伝説級！", "これが、あなたです"),
    listOf("ウォームアップ", "ノってきた！", "加速中！", "フルボリューム！", "限界突破！", "参りました"),
    listOf("はじまり", "いいペース！", "まだ伸びる！", "とんでもない！", "記録更新！", "お見事です"),
)

internal fun artistIntroLines(en: Boolean, count: Int, top: Int): List<Triple<String, String, String>> = if (en) listOf(
    Triple("You listened to", "${formatNumber(count)} artists", "Your top $top are in here somewhere."),
    Triple("Your ears met", "${formatNumber(count)} artists", "We turned $top of them into cards."),
    Triple("This period you played", "${formatNumber(count)} artists", "Let's open the pack."),
) else listOf(
    Triple("あなたが聴いたアーティストは", "${formatNumber(count)}組でした", "あなたのトップ${top}が、この中にいます。"),
    Triple("出会ったアーティストは", "${formatNumber(count)}組", "そのなかの${top}組を、カードにしました。"),
    Triple("あなたの耳を通ったアーティストは", "${formatNumber(count)}組", "パックを開けてみましょう。"),
)

internal fun interludeLines(en: Boolean): List<String> = if (en) listOf(
    "And now,\none more thing!",
    "Oh, and\nthere's more",
    "Thanks for\nwatching so far",
    "We're not done yet!",
) else listOf(
    "そして、最後に\nもうひとつ！",
    "おまけに、\nこんなものを",
    "ここまで\n見てくれてありがとう",
    "まだ終わりません！",
)

internal fun personaIntroLines(en: Boolean): List<String> = if (en) listOf(
    "So, what's your listening status?",
    "Your listening style, in a word…",
    "The data says you are",
) else listOf(
    "さて、あなたの音楽ステータスは？",
    "あなたの聴き方を、ひとことで言うと…",
    "データが導き出した、あなたのタイプは",
)

internal enum class PersonaKind { Devoted, Explorer, Repeater, Connoisseur }

internal data class Persona(val title: String, val description: String, val kind: PersonaKind, val part: DayPart)

internal fun dominantPart(hourly: List<Long>): DayPart =
    DayPart.entries.maxBy { part -> part.hours.sumOf { hourly.getOrElse(it) { 0L } } }

internal fun personaOf(r: Recap, en: Boolean): Persona {
    val part = dominantPart(r.hourlyMs)
    val plays = r.totals.plays.coerceAtLeast(1)
    val topShare = (r.topArtists.firstOrNull()?.plays ?: 0) / plays.toFloat()
    val diversity = r.totals.artists / plays.toFloat()
    val repeat = r.totals.tracks / plays.toFloat()
    val kind = when {
        topShare >= 0.18f -> PersonaKind.Devoted
        diversity >= 0.22f -> PersonaKind.Explorer
        repeat <= 0.12f -> PersonaKind.Repeater
        else -> PersonaKind.Connoisseur
    }
    val topName = r.topArtists.firstOrNull()?.title
    return if (en) {
        val prefix = when (part) {
            DayPart.MORNING -> "Sunrise"
            DayPart.DAYTIME -> "Afternoon"
            DayPart.NIGHT -> "Night Owl"
            DayPart.LATE_NIGHT -> "Midnight"
        }
        val (noun, description) = when (kind) {
            PersonaKind.Devoted -> "Superfan" to "Your love for ${topName ?: "your favorite"} shows in the numbers."
            PersonaKind.Explorer -> "Explorer" to "You hopped between ${formatNumber(r.totals.artists)} different artists."
            PersonaKind.Repeater -> "Replayer" to "When you love a song, you play it again. And again."
            PersonaKind.Connoisseur -> "Connoisseur" to "A perfect balance of classics and discoveries."
        }
        Persona("$prefix $noun", description, kind, part)
    } else {
        val prefix = when (part) {
            DayPart.MORNING -> "朝焼けの"
            DayPart.DAYTIME -> "昼下がりの"
            DayPart.NIGHT -> "夜ふかしの"
            DayPart.LATE_NIGHT -> "真夜中の"
        }
        val (noun, description) = when (kind) {
            PersonaKind.Devoted -> "一途なファン" to "${topName ?: "推し"}への愛が、数字にあらわれています。"
            PersonaKind.Explorer -> "冒険家" to "${formatNumber(r.totals.artists)}組ものアーティストを渡り歩きました。"
            PersonaKind.Repeater -> "リピーター" to "お気に入りは、何度でも。好きな曲をとことん聴き込むタイプ。"
            PersonaKind.Connoisseur -> "音楽通" to "定番と新しさのバランスが絶妙。耳の肥えたリスナーです。"
        }
        Persona(prefix + noun, description, kind, part)
    }
}
