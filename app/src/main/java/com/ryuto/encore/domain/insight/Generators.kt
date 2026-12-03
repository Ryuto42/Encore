package com.ryuto.encore.domain.insight

import com.ryuto.encore.domain.str
import com.ryuto.encore.i18n.plural
import com.ryuto.encore.i18n.tr
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.abs
import kotlin.math.roundToInt

interface InsightGenerator {
    val type: InsightType

    val daily: Boolean get() = false

    val fixedKey: String? get() = null

    fun generate(ctx: InsightContext): List<InsightFact>
}

val AllGenerators: List<InsightGenerator> = listOf(
    OnThisDayGenerator, AnniversaryGenerator,
    FirstPlayGenerator, YearFirstGenerator, BiggestDayGenerator, StreakGenerator, ObsessionGenerator,
    MilestoneGenerator, TotalTimeGenerator, NightOwlGenerator, SeasonGenerator, ComebackGenerator,
    LoyalArtistGenerator, NewArtistsGenerator, SessionGenerator, TravelGenerator, DevicesGenerator,
    SkipKingGenerator, ShuffleGenerator,
    YearTopGenerator, MonthTopGenerator, ArtistStoryGenerator, TrackStoryGenerator,
)

private fun InsightGenerator.fact(
    key: String,
    priority: Int,
    data: CardData,
    sheet: Map<String, String>,
    vararg required: String?,
) = InsightFact(type, key, priority, data, sheet, required.filterNotNull().filter { it.isNotBlank() })

private fun InsightContext.firstTrackBetween(from: Long, to: Long): TrackHit? = q.one(
    """
    SELECT trackUri, trackName, artistName, ts FROM plays
    WHERE kind = 0 AND trackName IS NOT NULL AND msPlayed >= ? AND ts >= ? AND ts < ?
    ORDER BY ts LIMIT 1
    """,
    min, from, to,
) { TrackHit(it.str(0), it.getString(1), it.str(2), it.getLong(3)) }

private fun InsightContext.dayRange(day: LocalDate): Pair<Long, Long> = clock.startOf(day) to clock.startOf(day.plusDays(1))

object FirstPlayGenerator : InsightGenerator {
    override val type = InsightType.FIRST_PLAY
    override val fixedKey = "first"

    override fun generate(ctx: InsightContext): List<InsightFact> {
        val hit = ctx.q.one(
            "SELECT trackUri, trackName, artistName, ts FROM plays WHERE kind = 0 AND trackName IS NOT NULL ORDER BY ts LIMIT 1",
        ) { TrackHit(it.str(0), it.getString(1), it.str(2), it.getLong(3)) } ?: return emptyList()
        val day = ctx.clock.dayOf(hit.ts)
        val years = ChronoUnit.YEARS.between(day, ctx.clock.today)
        return listOf(
            fact(
                "first", 100,
                CardData(
                    eyebrow = day.jp(),
                    caption = if (years > 0) tr("${years}年前のこの曲から、すべてが始まった", "${years} ${plural(years, "year", "years")} ago, it all started with this song") else tr("すべてはこの曲から", "It all started with this song"),
                    trackUri = hit.uri, trackName = hit.name, artistName = hit.artist,
                ),
                sheetOf(
                    "日付" to day.jp(), "時刻" to ctx.clock.dateTimeOf(hit.ts).hm(),
                    "曲名" to hit.name, "アーティスト" to hit.artist, "経過年数" to if (years > 0) count(years, "年", "year", "years") else null,
                ),
                hit.name, day.year.toString(),
            ),
        )
    }
}

object YearFirstGenerator : InsightGenerator {
    override val type = InsightType.YEAR_FIRST

    override fun generate(ctx: InsightContext): List<InsightFact> {
        val firstTs = ctx.q.one("SELECT MIN(ts), MAX(ts) FROM plays WHERE kind = 0") { if (it.isNull(0)) null else it.getLong(0) to it.getLong(1) }
            ?: return emptyList()
        val firstYear = ctx.clock.dayOf(firstTs.first).year
        val lastYear = ctx.clock.dayOf(firstTs.second).year
        val year = ((firstYear + 1)..lastYear).shuffled().firstOrNull { !ctx.exists(type, it.toString()) } ?: return emptyList()
        val hit = ctx.firstTrackBetween(ctx.clock.startOfYear(year), ctx.clock.startOfYear(year + 1)) ?: return emptyList()
        val at = ctx.clock.dateTimeOf(hit.ts)
        val stamp = "${at.toLocalDate().md()} ${at.hm()}"
        return listOf(
            fact(
                year.toString(), 58,
                CardData(eyebrow = tr("${year}年の1曲目", "Your first song of $year"), caption = stamp, trackUri = hit.uri, trackName = hit.name, artistName = hit.artist),
                sheetOf("年" to yearLabel(year), "日時" to stamp, "曲名" to hit.name, "アーティスト" to hit.artist),
                hit.name, year.toString(),
            ),
        )
    }
}

object BiggestDayGenerator : InsightGenerator {
    override val type = InsightType.BIGGEST_DAY
    override val fixedKey = "top"

    override fun generate(ctx: InsightContext): List<InsightFact> {
        val (dayNum, ms, plays) = ctx.q.one(
            """
            SELECT (ts + ?) / 86400000 AS d, SUM(msPlayed) AS ms, SUM(msPlayed >= ?) AS n
            FROM plays GROUP BY d ORDER BY ms DESC LIMIT 1
            """,
            ctx.off, ctx.min,
        ) { Triple(it.getLong(0), it.getLong(1), it.getInt(2)) } ?: return emptyList()
        if (ms < 3_600_000L) return emptyList()
        val day = LocalDate.ofEpochDay(dayNum)
        val (from, to) = ctx.dayRange(day)
        val top = ctx.topTracks("ts >= ? AND ts < ?", from, to).firstOrNull()
        val hours = dec1(ms / 3_600_000.0)
        return listOf(
            fact(
                "top", 82,
                CardData(
                    eyebrow = day.jp(), hero = hours, heroUnit = tr("時間", "hours"), caption = playsText(plays),
                    trackUri = top?.uri, trackName = top?.name, artistName = top?.artist,
                ),
                sheetOf(
                    "日付" to day.jp(), "合計時間" to tr("${hours}時間", "$hours hours"), "再生回数" to playsText(plays),
                    "その日いちばん聴いた曲" to top?.let { trackLabel(it.name, it.artist) },
                    "その曲の回数" to top?.let { playsText(it.count) },
                ),
                hours,
            ),
        )
    }
}

object StreakGenerator : InsightGenerator {
    override val type = InsightType.STREAK
    override val fixedKey = "best"

    override fun generate(ctx: InsightContext): List<InsightFact> {
        val days = ctx.q.rows("SELECT DISTINCT (ts + ?) / 86400000 AS d FROM plays WHERE msPlayed >= ? ORDER BY d", ctx.off, ctx.min) { it.getLong(0) }
        if (days.isEmpty()) return emptyList()
        var bestStart = days[0]; var bestLen = 1
        var curStart = days[0]; var curLen = 1
        for (i in 1 until days.size) {
            if (days[i] == days[i - 1] + 1) curLen++ else { curStart = days[i]; curLen = 1 }
            if (curLen > bestLen) { bestLen = curLen; bestStart = curStart }
        }
        if (bestLen < 3) return emptyList()
        val start = LocalDate.ofEpochDay(bestStart)
        val end = start.plusDays(bestLen - 1L)
        return listOf(
            fact(
                "best", 74,
                CardData(eyebrow = tr("連続リスニング記録", "Longest listening streak"), hero = num(bestLen), heroUnit = tr("日連続", "days in a row"), caption = "${start.jp()} – ${end.jp()}"),
                sheetOf("連続日数" to count(bestLen, "日", "day", "days"), "開始日" to start.jp(), "終了日" to end.jp()),
                num(bestLen),
            ),
        )
    }
}

object ObsessionGenerator : InsightGenerator {
    override val type = InsightType.OBSESSION
    override val fixedKey = "top"

    override fun generate(ctx: InsightContext): List<InsightFact> {
        val row = ctx.q.one(
            """
            SELECT (ts + ?) / 86400000 AS d, trackUri, MAX(trackName), MAX(artistName), COUNT(*) AS c
            FROM plays WHERE kind = 0 AND trackName IS NOT NULL AND msPlayed >= ?
            GROUP BY d, trackUri ORDER BY c DESC LIMIT 1
            """,
            ctx.off, ctx.min,
        ) { LocalDate.ofEpochDay(it.getLong(0)) to TrackHit(it.str(1), it.getString(2), it.str(3), 0L, it.getInt(4)) } ?: return emptyList()
        val (day, hit) = row
        if (hit.count < 5) return emptyList()
        return listOf(
            fact(
                "top", 78,
                CardData(eyebrow = day.jp(), hero = num(hit.count), heroUnit = unitFor(hit.count, "回", "play", "plays"), caption = tr("1日で同じ曲を", "of the same song in one day"), trackUri = hit.uri, trackName = hit.name, artistName = hit.artist),
                sheetOf("日付" to day.jp(), "曲名" to hit.name, "アーティスト" to hit.artist, "その日の再生回数" to playsText(hit.count)),
                hit.name, num(hit.count),
            ),
        )
    }
}

object MilestoneGenerator : InsightGenerator {
    override val type = InsightType.MILESTONE
    private val milestones = listOf(1_000, 10_000, 50_000, 100_000, 150_000, 200_000, 250_000, 300_000)

    override fun generate(ctx: InsightContext): List<InsightFact> {
        val total = ctx.q.long("SELECT COUNT(*) FROM plays WHERE kind = 0 AND msPlayed >= ?", ctx.min)
        val target = milestones.lastOrNull { it <= total && !ctx.exists(type, it.toString()) } ?: return emptyList()
        val hit = ctx.q.one(
            "SELECT trackUri, trackName, artistName, ts FROM plays WHERE kind = 0 AND msPlayed >= ? ORDER BY ts LIMIT 1 OFFSET ?",
            ctx.min, target - 1,
        ) { TrackHit(it.str(0), it.str(1) ?: tr("不明な曲", "Unknown track"), it.str(2), it.getLong(3)) } ?: return emptyList()
        val day = ctx.clock.dayOf(hit.ts)
        return listOf(
            fact(
                target.toString(), 70,
                CardData(eyebrow = day.jp(), hero = num(target), heroUnit = tr("回目", "th play"), caption = tr("記念すべき再生", "A milestone play"), trackUri = hit.uri, trackName = hit.name, artistName = hit.artist),
                sheetOf("節目" to tr("${num(target)}回目", "${num(target)}th play"), "日付" to day.jp(), "曲名" to hit.name, "アーティスト" to hit.artist),
                hit.name, num(target),
            ),
        )
    }
}

object TotalTimeGenerator : InsightGenerator {
    override val type = InsightType.TOTAL_TIME

    override fun generate(ctx: InsightContext): List<InsightFact> {
        val ms = ctx.q.long("SELECT COALESCE(SUM(msPlayed), 0) FROM plays")
        val hours = ms / 3_600_000L
        if (hours < 10) return emptyList()
        val bucket = if (hours >= 1000) hours / 500 * 500 else hours / 50 * 50
        val key = bucket.toString()
        if (ctx.exists(type, key)) return emptyList()
        // のぞみ 東京↔新大阪 片道およそ2時間30分、映画1本2時間で換算
        val shinkansen = hours * 60 / 300
        val movies = hours / 2
        val days = hours / 24
        return listOf(
            fact(
                key, 72,
                CardData(
                    eyebrow = tr("これまでに聴いた時間", "Time spent listening"), hero = num(hours), heroUnit = tr("時間", "hours"),
                    rows = listOf(
                        CardRow(label = tr("新幹線", "Bullet train"), title = count(shinkansen, "往復", "round trip", "round trips"), subtitle = tr("東京↔新大阪", "Tokyo↔Osaka")),
                        CardRow(label = tr("映画", "Movies"), title = count(movies, "本分", "movie", "movies")),
                        CardRow(label = tr("日数", "Days"), title = count(days, "日分", "day", "days")),
                    ),
                ),
                sheetOf(
                    "累計時間" to count(hours, "時間", "hour", "hours"), "東京↔新大阪の新幹線" to count(shinkansen, "往復", "round trip", "round trips"),
                    "映画" to count(movies, "本分", "movie", "movies"), "日数" to count(days, "日分", "day", "days"),
                ),
                num(hours),
            ),
        )
    }
}

object NightOwlGenerator : InsightGenerator {
    override val type = InsightType.NIGHT_OWL
    override val fixedKey = "night"

    override fun generate(ctx: InsightContext): List<InsightFact> {
        val (total, night) = ctx.q.one(
            "SELECT COUNT(*), COALESCE(SUM(((ts + ?) % 86400000) / 3600000 < 5), 0) FROM plays WHERE msPlayed >= ?",
            ctx.off, ctx.min,
        ) { it.getLong(0) to it.getLong(1) } ?: return emptyList()
        if (total < 100 || night < 20) return emptyList()
        val pct = dec1(night * 100.0 / total)
        val top = ctx.topTracks("((ts + ?) % 86400000) / 3600000 < 5", ctx.off).firstOrNull()
        val caption = when {
            night * 100 / total >= 15 -> tr("なかなかの夜型リスナー", "A true night owl")
            night * 100 / total >= 5 -> tr("ときどき夜ふかし", "An occasional late night")
            else -> tr("夜はしっかり眠る派", "You sleep through the night")
        }
        return listOf(
            fact(
                "night", 56,
                CardData(eyebrow = tr("0時〜5時に聴いた割合", "Plays between midnight and 5 AM"), hero = pct, heroUnit = "%", caption = caption, trackUri = top?.uri, trackName = top?.name, artistName = top?.artist),
                sheetOf(
                    "深夜（0時〜5時）の割合" to "$pct%", "深夜の再生回数" to playsText(night),
                    "深夜によく聴く曲" to top?.name, "そのアーティスト" to top?.artist, "その曲の深夜の回数" to top?.let { playsText(it.count) },
                ),
                pct,
            ),
        )
    }
}

object SeasonGenerator : InsightGenerator {
    override val type = InsightType.SEASON

    private enum class Season(val key: String, private val ja: String, private val en: String, val months: List<Int>) {
        SPRING("spring", "春", "Spring", listOf(3, 4, 5)),
        SUMMER("summer", "夏", "Summer", listOf(6, 7, 8)),
        AUTUMN("autumn", "秋", "Fall", listOf(9, 10, 11)),
        WINTER("winter", "冬", "Winter", listOf(12, 1, 2));

        val label: String get() = tr(ja, en)
    }

    override fun generate(ctx: InsightContext): List<InsightFact> {
        val current = Season.entries.first { ctx.clock.today.monthValue in it.months }
        val season = (listOf(current) + Season.entries.shuffled()).firstOrNull { !ctx.exists(type, it.key) } ?: return emptyList()
        val (a, b, c) = season.months
        val top = ctx.topTracks(
            "CAST(strftime('%m', (ts + ?) / 1000, 'unixepoch') AS INTEGER) IN (?, ?, ?)",
            ctx.off, a, b, c, limit = 5,
        )
        if (top.size < 3) return emptyList()
        val rows = rankingRows(top)
        return listOf(
            fact(
                season.key, if (season == current) 76 else 50,
                CardData(eyebrow = tr("${season.label}によく聴く曲", "Your ${season.label} favorites"), trackUri = top[0].uri, trackName = top[0].name, artistName = top[0].artist, rows = rows),
                sheetOf(
                    "季節" to season.label,
                    "1位" to trackLabel(top[0].name, top[0].artist), "1位の回数" to playsText(top[0].count),
                    "2位" to trackLabel(top[1].name, top[1].artist), "3位" to trackLabel(top[2].name, top[2].artist),
                ),
                top[0].name,
            ),
        )
    }
}

object ComebackGenerator : InsightGenerator {
    override val type = InsightType.COMEBACK
    private const val GAP_MS = 365L * 86_400_000L

    override fun generate(ctx: InsightContext): List<InsightFact> {
        data class Gap(val uri: String, val name: String, val artist: String?, val back: Long, val prev: Long)
        val gaps = ctx.q.rows(
            """
            SELECT trackUri, trackName, artistName, ts, prevTs FROM (
                SELECT trackUri, trackName, artistName, ts,
                       LAG(ts) OVER (PARTITION BY trackUri ORDER BY ts) AS prevTs
                FROM plays WHERE kind = 0 AND trackUri IS NOT NULL AND trackName IS NOT NULL AND msPlayed >= ?
            )
            WHERE prevTs IS NOT NULL AND ts - prevTs >= ?
            ORDER BY ts - prevTs DESC LIMIT 300
            """,
            ctx.min, GAP_MS,
        ) { Gap(it.getString(0), it.getString(1), it.str(2), it.getLong(3), it.getLong(4)) }
        val best = gaps.asSequence()
            .distinctBy { it.uri }
            .filter { !ctx.exists(type, it.uri) }
            .take(40)
            .map { g -> g to ctx.q.long("SELECT COUNT(*) FROM plays WHERE trackUri = ? AND ts >= ? AND msPlayed >= ?", g.uri, g.back, ctx.min) }
            .filter { it.second >= 5 }
            .maxByOrNull { it.second }
            ?: return emptyList()
        val (g, after) = best
        val years = dec1((g.back - g.prev) / (365.25 * 86_400_000.0))
        val prevDay = ctx.clock.dayOf(g.prev)
        val backDay = ctx.clock.dayOf(g.back)
        return listOf(
            fact(
                g.uri, 62,
                CardData(eyebrow = tr("${backDay.jp()}に再会", "Reunited on ${backDay.jp()}"), hero = years, heroUnit = tr("年ぶり", "years later"), caption = tr("再会してから${num(after)}回", "${playsText(after)} since"), trackUri = g.uri, trackName = g.name, artistName = g.artist),
                sheetOf(
                    "曲名" to g.name, "アーティスト" to g.artist, "離れていた期間" to tr("${years}年", "$years years"),
                    "最後に聴いた日" to prevDay.jp(), "再び聴いた日" to backDay.jp(), "再会後の再生回数" to playsText(after),
                ),
                g.name, years,
            ),
        )
    }
}

object LoyalArtistGenerator : InsightGenerator {
    override val type = InsightType.LOYAL_ARTIST
    override val fixedKey = "top"

    override fun generate(ctx: InsightContext): List<InsightFact> {
        data class Row(val artist: String, val months: Int, val first: Long, val plays: Int)
        val row = ctx.q.one(
            """
            SELECT artistName, COUNT(DISTINCT strftime('%Y-%m', (ts + ?) / 1000, 'unixepoch')) AS months, MIN(ts), COUNT(*) AS n
            FROM plays WHERE kind = 0 AND artistName IS NOT NULL AND msPlayed >= ?
            GROUP BY artistName ORDER BY months DESC, n DESC LIMIT 1
            """,
            ctx.off, ctx.min,
        ) { Row(it.getString(0), it.getInt(1), it.getLong(2), it.getInt(3)) } ?: return emptyList()
        val totalMonths = ctx.q.long(
            "SELECT COUNT(DISTINCT strftime('%Y-%m', (ts + ?) / 1000, 'unixepoch')) FROM plays WHERE msPlayed >= ?",
            ctx.off, ctx.min,
        )
        if (row.months < 6) return emptyList()
        val first = ctx.clock.dayOf(row.first)
        return listOf(
            fact(
                "top", 68,
                CardData(eyebrow = row.artist, hero = num(row.months), heroUnit = unitFor(row.months, "か月", "month", "months"), caption = tr("聴いた月は全${num(totalMonths)}か月のうち", "out of ${count(totalMonths, "", "month", "months")}"), artistName = row.artist),
                sheetOf(
                    "アーティスト" to row.artist, "聴いた月の数" to count(row.months, "か月", "month", "months"), "全期間の月数" to count(totalMonths, "か月", "month", "months"),
                    "最初に聴いた日" to first.jp(), "再生回数" to playsText(row.plays),
                ),
                row.artist, num(row.months),
            ),
        )
    }
}

object NewArtistsGenerator : InsightGenerator {
    override val type = InsightType.NEW_ARTISTS

    override fun generate(ctx: InsightContext): List<InsightFact> {
        val years = ctx.q.rows(
            """
            SELECT strftime('%Y', (f + ?) / 1000, 'unixepoch') AS y, COUNT(*) FROM (
                SELECT MIN(ts) AS f FROM plays
                WHERE kind = 0 AND artistName IS NOT NULL AND msPlayed >= ?
                GROUP BY artistName
            ) GROUP BY y ORDER BY y
            """,
            ctx.off, ctx.min,
        ) { it.getString(0) to it.getInt(1) }
        if (years.size < 2) return emptyList()
        val key = years.last().first
        if (ctx.exists(type, key)) return emptyList()
        // 初年は「全員が初対面」になるので最多の年からは除く
        val peak = years.drop(1).maxBy { it.second }
        val max = years.maxOf { it.second }.toFloat()
        val total = years.sumOf { it.second }
        return listOf(
            fact(
                key, 52,
                CardData(
                    eyebrow = tr("毎年の新しい出会い", "New artists each year"), hero = num(total), heroUnit = unitFor(total, "組", "artist", "artists"),
                    caption = tr("${peak.first}年がいちばん多い年", "Most in ${peak.first}"),
                    rows = years.map { (y, n) -> CardRow(label = y, title = count(n, "組", "artist", "artists"), ratio = n / max) },
                ),
                sheetOf(
                    "出会ったアーティストの合計" to count(total, "組", "artist", "artists"), "いちばん多かった年" to yearLabel(peak.first),
                    "その年の数" to count(peak.second, "組", "artist", "artists"), "最新の年" to yearLabel(years.last().first), "最新の年の数" to count(years.last().second, "組", "artist", "artists"),
                ),
                peak.first, num(peak.second),
            ),
        )
    }
}

object SessionGenerator : InsightGenerator {
    override val type = InsightType.SESSION
    override val fixedKey = "top"
    private const val GAP_MS = 10 * 60_000L

    override fun generate(ctx: InsightContext): List<InsightFact> {
        var start = -1L; var end = -1L; var count = 0
        var bestStart = 0L; var bestEnd = 0L; var bestCount = 0
        ctx.q.forEach("SELECT ts, msPlayed FROM plays ORDER BY ts") { c ->
            val ts = c.getLong(0)
            val s = ts - c.getLong(1)
            if (start < 0 || s - end >= GAP_MS) { start = s; count = 0 }
            end = maxOf(end, ts); count++
            if (end - start > bestEnd - bestStart) { bestStart = start; bestEnd = end; bestCount = count }
        }
        val ms = bestEnd - bestStart
        if (ms < 2 * 3_600_000L) return emptyList()
        val hours = dec1(ms / 3_600_000.0)
        val from = ctx.clock.dateTimeOf(bestStart)
        val to = ctx.clock.dateTimeOf(bestEnd)
        val day = from.toLocalDate()
        val top = ctx.topTracks("ts >= ? AND ts <= ?", bestStart, bestEnd).firstOrNull()
        return listOf(
            fact(
                "top", 66,
                CardData(
                    eyebrow = day.jp(), hero = hours, heroUnit = tr("時間ノンストップ", "hours nonstop"),
                    caption = tr(
                        "${from.hm()} から ${if (to.toLocalDate() != day) "翌" else ""}${to.hm()} まで・${num(bestCount)}曲",
                        "${from.hm()} to ${to.hm()}${if (to.toLocalDate() != day) " the next day" else ""} · ${count(bestCount, "", "song", "songs")}",
                    ),
                    trackUri = top?.uri, trackName = top?.name, artistName = top?.artist,
                ),
                sheetOf(
                    "日付" to day.jp(), "続いた時間" to tr("${hours}時間", "$hours hours"), "開始" to from.hm(), "終了" to to.hm(),
                    "曲数" to count(bestCount, "曲", "song", "songs"), "その間よく聴いた曲" to top?.let { trackLabel(it.name, it.artist) },
                ),
                hours,
            ),
        )
    }
}

object TravelGenerator : InsightGenerator {
    override val type = InsightType.TRAVEL

    override fun generate(ctx: InsightContext): List<InsightFact> {
        val countries = ctx.q.rows(
            "SELECT country, COUNT(*) AS c FROM plays WHERE country IS NOT NULL AND country != '' AND msPlayed >= ? GROUP BY country ORDER BY c DESC",
            ctx.min,
        ) { it.getString(0) to it.getInt(1) }
        if (countries.size < 2) return emptyList()
        val (code, plays) = countries.drop(1).firstOrNull { it.second >= 15 && !ctx.exists(type, it.first) } ?: return emptyList()
        val (first, last) = ctx.q.one("SELECT MIN(ts), MAX(ts) FROM plays WHERE country = ? AND msPlayed >= ?", code, ctx.min) {
            it.getLong(0) to it.getLong(1)
        } ?: return emptyList()
        val top = ctx.topTracks("country = ?", code, limit = 3)
        if (top.isEmpty()) return emptyList()
        val name = countryName(code)
        val firstDay = ctx.clock.dayOf(first)
        val lastDay = ctx.clock.dayOf(last)
        val period = if (firstDay == lastDay) firstDay.jp() else tr("${firstDay.jp()} 〜 ${lastDay.jp()}", "${firstDay.jp()} – ${lastDay.jp()}")
        return listOf(
            fact(
                code, 64,
                CardData(
                    eyebrow = tr("${name}で聴いた音楽", "What you played in $name"), caption = period,
                    trackUri = top[0].uri, trackName = top[0].name, artistName = top[0].artist,
                    rows = top.drop(1).mapIndexed { i, t -> CardRow(label = "${i + 2}", title = t.name, subtitle = t.artist, value = playsText(t.count), trackUri = t.uri, artistName = t.artist) },
                ),
                sheetOf(
                    "国" to name, "期間" to period, "その国での再生回数" to playsText(plays),
                    "いちばん聴いた曲" to top[0].name, "そのアーティスト" to top[0].artist, "その曲の回数" to playsText(top[0].count),
                ),
                name, top[0].name,
            ),
        )
    }
}

object DevicesGenerator : InsightGenerator {
    override val type = InsightType.DEVICES

    override fun generate(ctx: InsightContext): List<InsightFact> {
        data class Device(val name: String, val first: Long, val last: Long, val count: Int)
        val devices = ctx.q.rows(
            "SELECT device, MIN(ts) AS f, MAX(ts), COUNT(*) AS c FROM plays WHERE msPlayed >= ? GROUP BY device HAVING c >= 30 ORDER BY f",
            ctx.min,
        ) { Device(it.getString(0), it.getLong(1), it.getLong(2), it.getInt(3)) }
        if (devices.size < 2) return emptyList()
        val key = "${devices.size}:${devices.last().name}"
        if (ctx.exists(type, key)) return emptyList()
        val most = devices.maxBy { it.count }
        val rows = devices.takeLast(8).map { d ->
            val f = ctx.clock.dayOf(d.first)
            val l = ctx.clock.dayOf(d.last)
            CardRow(label = f.year.toString(), title = d.name, subtitle = tr("${f.ym()} 〜 ${l.ym()}", "${f.ym()} – ${l.ym()}"), value = playsText(d.count))
        }
        return listOf(
            fact(
                key, 54,
                CardData(eyebrow = tr("音楽を聴いてきた端末", "Devices you've listened on"), hero = num(devices.size), heroUnit = unitFor(devices.size, "台", "device", "devices"), rows = rows),
                sheetOf(
                    "端末の数" to count(devices.size, "台", "device", "devices"), "最初の端末" to devices.first().name, "最新の端末" to devices.last().name,
                    "いちばん使った端末" to most.name, "その端末での再生回数" to playsText(most.count),
                ),
                num(devices.size),
            ),
        )
    }
}

object SkipKingGenerator : InsightGenerator {
    override val type = InsightType.SKIP_KING
    override val fixedKey = "top"

    override fun generate(ctx: InsightContext): List<InsightFact> {
        val row = ctx.q.one(
            """
            SELECT trackUri, MAX(trackName), MAX(artistName), COUNT(*) AS total,
                   COALESCE(SUM(skipped = 1 OR reasonEnd = 'fwdbtn'), 0) AS skips
            FROM plays WHERE kind = 0 AND trackUri IS NOT NULL AND trackName IS NOT NULL
            GROUP BY trackUri HAVING total >= 20
            ORDER BY skips * 1.0 / total DESC, total DESC LIMIT 1
            """,
        ) { TrackHit(it.str(0), it.getString(1), it.str(2), 0L, it.getInt(3)) to it.getInt(4) } ?: return emptyList()
        val (hit, skips) = row
        val pct = (skips * 100.0 / hit.count).roundToInt()
        if (pct < 30) return emptyList()
        return listOf(
            fact(
                "top", 48,
                CardData(eyebrow = tr("いちばんスキップした曲", "Your most skipped song"), hero = "$pct", heroUnit = "%", caption = tr("${num(hit.count)}回のうち${num(skips)}回スキップ", "Skipped ${num(skips)} of ${playsText(hit.count)}"), trackUri = hit.uri, trackName = hit.name, artistName = hit.artist),
                sheetOf(
                    "曲名" to hit.name, "アーティスト" to hit.artist, "スキップ率" to "$pct%",
                    "スキップ回数" to count(skips, "回", "skip", "skips"), "再生しようとした回数" to playsText(hit.count),
                ),
                hit.name, "$pct",
            ),
        )
    }
}

object ShuffleGenerator : InsightGenerator {
    override val type = InsightType.SHUFFLE

    override fun generate(ctx: InsightContext): List<InsightFact> {
        val years = ctx.q.rows(
            """
            SELECT strftime('%Y', (ts + ?) / 1000, 'unixepoch') AS y, AVG(shuffle) AS r, COUNT(*) AS c
            FROM plays WHERE kind = 0 AND shuffle IS NOT NULL
            GROUP BY y HAVING c >= 100 ORDER BY y
            """,
            ctx.off,
        ) { it.getString(0) to it.getDouble(1) }
        if (years.size < 2) return emptyList()
        val key = years.last().first
        if (ctx.exists(type, key)) return emptyList()
        fun pct(r: Double) = (r * 100).roundToInt()
        val first = years.first()
        val last = years.last()
        val peak = years.maxBy { it.second }
        val diff = pct(last.second) - pct(first.second)
        return listOf(
            fact(
                key, 46,
                CardData(
                    eyebrow = tr("シャッフル再生の割合", "Plays on shuffle"), hero = "${pct(last.second)}", heroUnit = "%",
                    caption = tr(
                        "${last.first}年・${first.first}年から${if (diff >= 0) "+" else "−"}${abs(diff)}ポイント",
                        "${last.first} · ${if (diff >= 0) "+" else "−"}${abs(diff)} ${plural(abs(diff), "point", "points")} since ${first.first}",
                    ),
                    rows = years.map { (y, r) -> CardRow(label = y, title = "${pct(r)}%", ratio = r.toFloat()) },
                ),
                sheetOf(
                    "最初の年" to yearLabel(first.first), "最初の年の割合" to "${pct(first.second)}%",
                    "最新の年" to yearLabel(last.first), "最新の年の割合" to "${pct(last.second)}%",
                    "いちばん高かった年" to yearLabel(peak.first), "その年の割合" to "${pct(peak.second)}%",
                ),
                "${pct(last.second)}",
            ),
        )
    }
}

object OnThisDayGenerator : InsightGenerator {
    override val type = InsightType.ON_THIS_DAY
    override val daily = true

    fun keyFor(today: LocalDate) = today.toString()

    override fun generate(ctx: InsightContext): List<InsightFact> {
        val today = ctx.clock.today
        val key = keyFor(today)
        if (ctx.exists(type, key)) return emptyList()
        val firstTs = ctx.q.one("SELECT MIN(ts) FROM plays") { if (it.isNull(0)) null else it.getLong(0) } ?: return emptyList()
        val firstYear = ctx.clock.dayOf(firstTs).year
        val hits = (today.year - 1 downTo firstYear).mapNotNull { y ->
            val day = runCatching { LocalDate.of(y, today.monthValue, today.dayOfMonth) }.getOrNull() ?: return@mapNotNull null
            val (from, to) = ctx.dayRange(day)
            ctx.topTracks("ts >= ? AND ts < ?", from, to).firstOrNull()?.let { today.year - y to it }
        }
        if (hits.isEmpty()) return emptyList()
        val rows = hits.map { (ago, t) ->
            CardRow(label = yearsAgo(ago), title = t.name, subtitle = t.artist, value = "${today.year - ago}", trackUri = t.uri, artistName = t.artist)
        }
        val (oldestAgo, oldest) = hits.last()
        val (latestAgo, latest) = hits.first()
        return listOf(
            fact(
                key, 95,
                CardData(eyebrow = tr("${today.md()}の音楽", "On ${today.md()}"), trackUri = latest.uri, trackName = latest.name, artistName = latest.artist, rows = rows),
                sheetOf(
                    "今日" to today.md(),
                    "${latestAgo}年前の今日に聴いた曲" to trackLabel(latest.name, latest.artist),
                    "${oldestAgo}年前の今日に聴いた曲" to if (oldestAgo != latestAgo) trackLabel(oldest.name, oldest.artist) else null,
                    "見つかった年数" to count(hits.size, "年分", "year", "years"),
                ),
                latest.name, yearsAgo(latestAgo),
            ),
        )
    }
}

object AnniversaryGenerator : InsightGenerator {
    override val type = InsightType.ANNIVERSARY
    override val daily = true
    private const val WINDOW_DAYS = 7

    override fun generate(ctx: InsightContext): List<InsightFact> {
        val today = ctx.clock.today
        val artists = ctx.q.rows(
            """
            SELECT artistName, MIN(ts), SUM(msPlayed >= ?) AS n FROM plays
            WHERE kind = 0 AND artistName IS NOT NULL
            GROUP BY artistName ORDER BY n DESC LIMIT 30
            """,
            ctx.min,
        ) { Triple(it.getString(0), it.getLong(1), it.getInt(2)) }
        return artists.withIndex().mapNotNull { (rank, a) ->
            val (artist, firstTs, plays) = a
            val met = ctx.clock.dayOf(firstTs)
            val years = today.year - met.year
            if (years < 1) return@mapNotNull null
            val anniversary = runCatching { met.withYear(today.year) }.getOrNull() ?: return@mapNotNull null
            if (abs(ChronoUnit.DAYS.between(anniversary, today)) > WINDOW_DAYS) return@mapNotNull null
            val key = "$artist:$years"
            if (ctx.exists(type, key)) return@mapNotNull null
            val first = ctx.q.one(
                "SELECT trackUri, trackName FROM plays WHERE kind = 0 AND artistName = ? AND trackName IS NOT NULL ORDER BY ts LIMIT 1",
                artist,
            ) { it.str(0) to it.getString(1) }
            val whenLabel = if (anniversary == today) "今日で" else "${anniversary.md()}で"
            val yearsText = count(years, "年", "year", "years")
            fact(
                key, 90 - rank,
                CardData(
                    eyebrow = artist, hero = "$years", heroUnit = unitFor(years, "年", "year", "years"),
                    caption = tr(
                        "${met.jp()}に出会ってから${whenLabel}${years}年",
                        "${if (anniversary == today) "$yearsText today" else "$yearsText on ${anniversary.md()}"} since you met on ${met.jp()}",
                    ),
                    trackUri = first?.first, trackName = first?.second, artistName = artist,
                ),
                sheetOf(
                    "アーティスト" to artist, "出会った日" to met.jp(), "記念日" to anniversary.md(), "年数" to yearsText,
                    "最初に聴いた曲" to first?.second, "これまでの再生回数" to playsText(plays), "ランキング" to tr("${rank + 1}位", "#${rank + 1}"),
                ),
                artist, "$years",
            )
        }.take(2)
    }
}

private fun <T> List<T>.pickFresh(window: Int = 12): T? = take(window).randomOrNull()

private fun rankingRows(top: List<TrackHit>) = top.mapIndexed { i, t ->
    CardRow(label = "${i + 1}", title = t.name, subtitle = t.artist, value = playsText(t.count), trackUri = t.uri, artistName = t.artist)
}

object YearTopGenerator : InsightGenerator {
    override val type = InsightType.YEAR_TOP

    override fun generate(ctx: InsightContext): List<InsightFact> {
        val years = ctx.q.rows(
            """
            SELECT CAST(strftime('%Y', (ts + ?) / 1000, 'unixepoch') AS INTEGER) AS y, COUNT(*) AS c
            FROM plays WHERE kind = 0 AND msPlayed >= ? GROUP BY y HAVING c >= 200
            """,
            ctx.off, ctx.min,
        ) { it.getInt(0) to it.getInt(1) }
        val (year, plays) = years.filter { !ctx.exists(type, it.first.toString()) }.shuffled().firstOrNull() ?: return emptyList()
        val top = ctx.topTracks("ts >= ? AND ts < ?", ctx.clock.startOfYear(year), ctx.clock.startOfYear(year + 1), limit = 5)
        if (top.size < 3) return emptyList()
        return listOf(
            fact(
                year.toString(), 60,
                CardData(eyebrow = tr("${year}年によく聴いた曲", "Your top songs of $year"), trackUri = top[0].uri, trackName = top[0].name, artistName = top[0].artist, rows = rankingRows(top)),
                sheetOf(
                    "年" to yearLabel(year), "その年の再生回数" to playsText(plays),
                    "1位" to trackLabel(top[0].name, top[0].artist), "1位の回数" to playsText(top[0].count),
                    "2位" to trackLabel(top[1].name, top[1].artist), "3位" to trackLabel(top[2].name, top[2].artist),
                ),
                top[0].name, year.toString(),
            ),
        )
    }
}

object MonthTopGenerator : InsightGenerator {
    override val type = InsightType.MONTH_TOP

    override fun generate(ctx: InsightContext): List<InsightFact> {
        val months = ctx.q.rows(
            """
            SELECT strftime('%Y-%m', (ts + ?) / 1000, 'unixepoch') AS m, COUNT(*) AS c
            FROM plays WHERE kind = 0 AND msPlayed >= ? GROUP BY m HAVING c >= 60
            """,
            ctx.off, ctx.min,
        ) { it.getString(0) to it.getInt(1) }
        val (key, plays) = months.filter { !ctx.exists(type, it.first) }.shuffled().firstOrNull() ?: return emptyList()
        val year = key.substringBefore('-').toInt()
        val month = key.substringAfter('-').toInt()
        val start = LocalDate.of(year, month, 1)
        val top = ctx.topTracks("ts >= ? AND ts < ?", ctx.clock.startOf(start), ctx.clock.startOf(start.plusMonths(1)), limit = 5)
        if (top.size < 3) return emptyList()
        val label = start.ym()
        return listOf(
            fact(
                key, 58,
                CardData(eyebrow = tr("${label}によく聴いた曲", "Your top songs of $label"), trackUri = top[0].uri, trackName = top[0].name, artistName = top[0].artist, rows = rankingRows(top)),
                sheetOf(
                    "月" to label, "その月の再生回数" to playsText(plays),
                    "1位" to trackLabel(top[0].name, top[0].artist), "1位の回数" to playsText(top[0].count),
                    "2位" to trackLabel(top[1].name, top[1].artist), "3位" to trackLabel(top[2].name, top[2].artist),
                ),
                top[0].name, label,
            ),
        )
    }
}

object ArtistStoryGenerator : InsightGenerator {
    override val type = InsightType.ARTIST_STORY

    override fun generate(ctx: InsightContext): List<InsightFact> {
        data class Row(val artist: String, val first: Long, val plays: Int)
        val artists = ctx.q.rows(
            """
            SELECT artistName, MIN(ts), COUNT(*) AS n FROM plays
            WHERE kind = 0 AND artistName IS NOT NULL AND msPlayed >= ?
            GROUP BY artistName HAVING n >= 30 ORDER BY n DESC LIMIT 200
            """,
            ctx.min,
        ) { Row(it.getString(0), it.getLong(1), it.getInt(2)) }
        val a = artists.filter { !ctx.exists(type, it.artist) }.pickFresh() ?: return emptyList()
        val top = ctx.topTracks("artistName = ?", a.artist).firstOrNull()
        val peak = ctx.q.one(
            """
            SELECT strftime('%Y', (ts + ?) / 1000, 'unixepoch') AS y, COUNT(*) AS c FROM plays
            WHERE kind = 0 AND artistName = ? AND msPlayed >= ? GROUP BY y ORDER BY c DESC LIMIT 1
            """,
            ctx.off, a.artist, ctx.min,
        ) { it.getString(0) to it.getInt(1) }
        val met = ctx.clock.dayOf(a.first)
        return listOf(
            fact(
                a.artist, 64,
                CardData(
                    eyebrow = a.artist, hero = num(a.plays), heroUnit = unitFor(a.plays, "回", "play", "plays"),
                    caption = tr(
                        "${met.jp()}に出会ってから${peak?.let { "・いちばん聴いたのは${it.first}年" }.orEmpty()}",
                        "Since ${met.jp()}${peak?.let { " · Most played in ${it.first}" }.orEmpty()}",
                    ),
                    trackUri = top?.uri, trackName = top?.name, artistName = a.artist,
                ),
                sheetOf(
                    "アーティスト" to a.artist, "再生回数" to playsText(a.plays), "出会った日" to met.jp(),
                    "いちばん聴いた曲" to top?.name, "その曲の回数" to top?.let { playsText(it.count) },
                    "いちばん聴いた年" to peak?.let { yearLabel(it.first) }, "その年の回数" to peak?.let { playsText(it.second) },
                ),
                a.artist, num(a.plays),
            ),
        )
    }
}

object TrackStoryGenerator : InsightGenerator {
    override val type = InsightType.TRACK_STORY

    override fun generate(ctx: InsightContext): List<InsightFact> {
        val tracks = ctx.topTracks("1 = 1", limit = 300).filter { it.uri != null && it.count >= 15 }
        val t = tracks.filter { !ctx.exists(type, it.uri!!) }.pickFresh() ?: return emptyList()
        val peak = ctx.q.one(
            """
            SELECT strftime('%Y-%m', (ts + ?) / 1000, 'unixepoch') AS m, COUNT(*) AS c FROM plays
            WHERE trackUri = ? AND msPlayed >= ? GROUP BY m ORDER BY c DESC LIMIT 1
            """,
            ctx.off, t.uri, ctx.min,
        ) { it.getString(0) to it.getInt(1) }
        val peakLabel = peak?.let { (m, _) -> LocalDate.of(m.substringBefore('-').toInt(), m.substringAfter('-').toInt(), 1).ym() }
        val met = ctx.clock.dayOf(t.ts)
        return listOf(
            fact(
                t.uri!!, 62,
                CardData(
                    eyebrow = tr("${met.jp()}に出会った曲", "First played ${met.jp()}"), hero = num(t.count), heroUnit = unitFor(t.count, "回", "play", "plays"),
                    caption = peakLabel?.let { tr("いちばん聴いたのは$it", "Most played in $it") },
                    trackUri = t.uri, trackName = t.name, artistName = t.artist,
                ),
                sheetOf(
                    "曲名" to t.name, "アーティスト" to t.artist, "再生回数" to playsText(t.count), "初めて聴いた日" to met.jp(),
                    "いちばん聴いた月" to peakLabel, "その月の回数" to peak?.let { playsText(it.second) },
                ),
                t.name, num(t.count),
            ),
        )
    }
}
