package com.ryuto.encore.domain.insight

import com.ryuto.encore.i18n.Lang
import com.ryuto.encore.i18n.tr
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

enum class InsightLayout { HERO, TRACK, RANKING, TIMELINE }

enum class InsightType(val id: String, private val labelJa: String, val labelEn: String, val layout: InsightLayout) {
    FIRST_PLAY("first_play", "はじまり", "Where It Began", InsightLayout.TRACK),
    YEAR_FIRST("year_first", "その年の1曲目", "First Song of the Year", InsightLayout.TRACK),
    BIGGEST_DAY("biggest_day", "いちばん聴いた日", "Your Biggest Day", InsightLayout.HERO),
    STREAK("streak", "連続記録", "Streak", InsightLayout.HERO),
    OBSESSION("obsession", "ハマった日", "On Repeat", InsightLayout.TRACK),
    MILESTONE("milestone", "マイルストーン", "Milestone", InsightLayout.TRACK),
    TOTAL_TIME("total_time", "累計時間", "Total Listening", InsightLayout.HERO),
    NIGHT_OWL("night_owl", "夜ふかし", "Night Owl", InsightLayout.HERO),
    SEASON("season", "季節の定番", "Seasonal Staples", InsightLayout.RANKING),
    COMEBACK("comeback", "カムバック", "Comeback", InsightLayout.TRACK),
    LOYAL_ARTIST("loyal_artist", "長いつきあい", "Longtime Favorite", InsightLayout.HERO),
    NEW_ARTISTS("new_artists", "新しい出会い", "New Discoveries", InsightLayout.TIMELINE),
    SESSION("session", "最長リスニング", "Longest Session", InsightLayout.HERO),
    TRAVEL("travel", "旅先の音楽", "Travel Soundtrack", InsightLayout.TRACK),
    DEVICES("devices", "端末の歩み", "Your Devices", InsightLayout.TIMELINE),
    SKIP_KING("skip_king", "スキップ王", "Most Skipped", InsightLayout.TRACK),
    SHUFFLE("shuffle", "シャッフル率", "Shuffle Rate", InsightLayout.TIMELINE),
    ON_THIS_DAY("on_this_day", "今日の歴史", "On This Day", InsightLayout.TIMELINE),
    ANNIVERSARY("anniversary", "出会いの記念日", "Anniversary", InsightLayout.HERO),
    YEAR_TOP("year_top", "その年の定番", "Top of the Year", InsightLayout.RANKING),
    MONTH_TOP("month_top", "あの月の定番", "Top of the Month", InsightLayout.RANKING),
    ARTIST_STORY("artist_story", "アーティストとの歩み", "You & This Artist", InsightLayout.HERO),
    TRACK_STORY("track_story", "この曲との歩み", "You & This Song", InsightLayout.TRACK);

    val label: String get() = tr(labelJa, labelEn)

    companion object {
        private val byId = entries.associateBy { it.id }
        fun of(id: String): InsightType? = byId[id]
    }
}

@Serializable
data class CardRow(
    val label: String,
    val title: String,
    val subtitle: String? = null,
    val value: String? = null,
    val ratio: Float? = null,
    val trackUri: String? = null,
    val artistName: String? = null,
)

@Serializable
data class CardData(
    val eyebrow: String? = null,
    val hero: String? = null,
    val heroUnit: String? = null,
    val caption: String? = null,
    val trackUri: String? = null,
    val trackName: String? = null,
    val artistName: String? = null,
    val rows: List<CardRow> = emptyList(),
)

/**
 * sheet は文面生成に渡す事実（日本語キー → 整形済みの値）。
 * required は文面に一字一句含まれていなければならない値（AI 出力の検証に使う）。
 */
@Serializable
data class StoredFacts(
    val type: String,
    val data: CardData,
    val sheet: Map<String, String>,
    val required: List<String>,
    val lang: String? = null,
) {
    val isEnglish: Boolean get() = lang == "en"
}

data class InsightFact(
    val type: InsightType,
    val key: String,
    val priority: Int,
    val data: CardData,
    val sheet: Map<String, String>,
    val required: List<String>,
) {
    val id: String get() = cardId(type, key)

    fun stored() = StoredFacts(type.id, data, sheet, required, if (Lang.isEnglish) "en" else "ja")
}

fun cardId(type: InsightType, key: String) = "${type.id}:$key"

val InsightJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = false
}

fun decodeFacts(json: String): StoredFacts? = runCatching { InsightJson.decodeFromString<StoredFacts>(json) }.getOrNull()
