package com.ryuto.encore.ai

import com.ryuto.encore.domain.insight.InsightType
import com.ryuto.encore.domain.insight.StoredFacts

private class Sheet(private val map: Map<String, String>, private val en: Boolean = false) {
    operator fun get(key: String): String = map[key].orEmpty()
    fun has(key: String) = !map[key].isNullOrBlank()
    fun q(key: String) = if (en) (if (has(key)) "“${get(key)}”" else "that song") else if (has(key)) "「${get(key)}」" else "あの曲"
    fun by(key: String) = if (has(key)) (if (en) " by ${get(key)}" else "（${get(key)}）") else ""
    fun firstMatching(suffix: String): Pair<String, String>? = map.entries.firstOrNull { it.key.endsWith(suffix) }?.toPair()
}

private typealias Template = (Sheet) -> Pair<String, String>

class TemplateCardWriter : CardWriter {

    override suspend fun write(facts: StoredFacts): CardText {
        val type = InsightType.of(facts.type)
        val en = facts.isEnglish
        val options = type?.let { (if (en) englishTemplates else templates)[it] }.orEmpty()
        val (title, body) = options.randomOrNull()?.invoke(Sheet(facts.sheet, en))
            ?: if (en) "Your music history" to facts.sheet.values.joinToString(" · ") else "あなたの音楽の歴史" to facts.sheet.values.joinToString("・")
        return CardText(title, body, ai = false)
    }

    private val templates: Map<InsightType, List<Template>> = mapOf(
        InsightType.FIRST_PLAY to listOf<Template>(
            { s -> "すべての始まり" to "${s["日付"]}、最初に流れたのは${s.q("曲名")}${s.by("アーティスト")}。ここからあなたの音楽の歴史が始まりました。" },
            { s -> "最初の1曲" to "${if (s.has("経過年数")) "${s["経過年数"]}前の" else ""}${s["日付"]} ${s["時刻"]}。${s.q("曲名")}から、Spotify との日々がスタートしました。" },
            { s -> "ここから始まった" to "記念すべき最初の再生は${s.q("曲名")}。${s["日付"]}のことでした。" },
        ),
        InsightType.YEAR_FIRST to listOf<Template>(
            { s -> "${s["年"]}の幕開け" to "${s["年"]}の最初の1曲は${s.q("曲名")}${s.by("アーティスト")}。${s["日時"]}、新しい1年がこの曲と始まりました。" },
            { s -> "${s["年"]}はこの曲から" to "${s["日時"]}に再生した${s.q("曲名")}が、${s["年"]}の1曲目でした。" },
        ),
        InsightType.BIGGEST_DAY to listOf<Template>(
            { s -> "いちばん音楽に浸った日" to "${s["日付"]}は${s["合計時間"]}も音楽を聴いた日。${if (s.has("その日いちばん聴いた曲")) "なかでも${s["その日いちばん聴いた曲"]}がよく流れていました。" else "人生でいちばん音楽に包まれた1日です。"}" },
            { s -> "${s["合計時間"]}の1日" to "${s["日付"]}、再生ボタンを押した回数は${s["再生回数"]}。あの日はずっと音楽がそばにありました。" },
        ),
        InsightType.STREAK to listOf<Template>(
            { s -> "${s["連続日数"]}、毎日音楽と" to "${s["開始日"]}から${s["終了日"]}まで、1日も欠かさず音楽を聴き続けました。" },
            { s -> "途切れなかった${s["連続日数"]}" to "毎日なにかを聴いていた最長記録は${s["連続日数"]}。${s["開始日"]}に始まった、音楽と過ごした日々です。" },
        ),
        InsightType.OBSESSION to listOf<Template>(
            { s -> "あの日のヘビロテ" to "${s["日付"]}、${s.q("曲名")}を1日で${s["その日の再生回数"]}。よほど心をつかまれたみたい。" },
            { s -> "${s["その日の再生回数"]}リピートした日" to "${s["日付"]}はひたすら${s.q("曲名")}${s.by("アーティスト")}。1日に同じ曲を聴いた最多記録です。" },
        ),
        InsightType.MILESTONE to listOf<Template>(
            { s -> "${s["節目"]}の再生" to "${s["日付"]}、${s["節目"]}の再生を飾ったのは${s.q("曲名")}${s.by("アーティスト")}でした。" },
            { s -> "記念すべき${s["節目"]}" to "積み重ねた再生が${s["節目"]}に届いた日は${s["日付"]}。そのとき流れていたのは${s.q("曲名")}です。" },
        ),
        InsightType.TOTAL_TIME to listOf<Template>(
            { s -> "${s["累計時間"]}の音楽" to "これまで聴いた時間は${s["累計時間"]}。東京↔新大阪の新幹線なら${s["東京↔新大阪の新幹線"]}、映画なら${s["映画"]}です。" },
            { s -> "${s["日数"]}を音楽と" to "累計${s["累計時間"]}。まるごと${s["日数"]}、ずっと音楽が流れていた計算になります。" },
        ),
        InsightType.NIGHT_OWL to listOf<Template>(
            { s -> "深夜の${s["深夜（0時〜5時）の割合"]}" to "再生の${s["深夜（0時〜5時）の割合"]}は0時〜5時。${if (s.has("深夜によく聴く曲")) "眠れない夜には${s.q("深夜によく聴く曲")}がそばにいました。" else "静かな夜にも音楽がありました。"}" },
            { s -> "夜ふかしの相棒" to "深夜に聴いた回数は${s["深夜の再生回数"]}。${if (s.has("深夜によく聴く曲")) "いちばんの相棒は${s.q("深夜によく聴く曲")}です。" else "夜の音楽時間、けっこう長いかも。"}" },
        ),
        InsightType.SEASON to listOf<Template>(
            { s -> "${s["季節"]}になると聴く曲" to "${s["季節"]}にいちばん聴いたのは${s["1位"]}。${s["1位の回数"]}も再生しています。" },
            { s -> "${s["季節"]}の定番" to "${s["季節"]}が来るたびに流れるのは${s["1位"]}。2位は${s["2位"]}でした。" },
        ),
        InsightType.COMEBACK to listOf<Template>(
            { s -> "${s["離れていた期間"]}ぶりの再会" to "${s["最後に聴いた日"]}を最後に離れていた${s.q("曲名")}。${s["再び聴いた日"]}に戻ってきて、それから${s["再会後の再生回数"]}聴いています。" },
            { s -> "おかえり、この曲" to "${s.q("曲名")}${s.by("アーティスト")}とは${s["離れていた期間"]}ぶりの再会。${s["再び聴いた日"]}からまた聴くようになりました。" },
        ),
        InsightType.LOYAL_ARTIST to listOf<Template>(
            { s -> "いちばん長いつきあい" to "${s["アーティスト"]}は${s["全期間の月数"]}のうち${s["聴いた月の数"]}で聴いた存在。ずっと隣にいてくれました。" },
            { s -> "ずっとそばにいる人" to "${s["最初に聴いた日"]}から${s["聴いた月の数"]}、${s["アーティスト"]}を聴かなかった月はほとんどありません。" },
        ),
        InsightType.NEW_ARTISTS to listOf<Template>(
            { s -> "出会いの多かった${s["いちばん多かった年"]}" to "これまで${s["出会ったアーティストの合計"]}のアーティストと出会い、${s["いちばん多かった年"]}は${s["その年の数"]}と最多でした。" },
            { s -> "${s["出会ったアーティストの合計"]}との出会い" to "${s["最新の年"]}に新しく出会ったアーティストは${s["最新の年の数"]}。好きな音楽は、まだまだ広がっています。" },
        ),
        InsightType.SESSION to listOf<Template>(
            { s -> "${s["続いた時間"]}ノンストップ" to "${s["日付"]}、${s["開始"]}から${s["終了"]}まで${s["曲数"]}を途切れず再生。いちばん長いリスニングです。" },
            { s -> "止まらなかった日" to "${s["日付"]}は${s["続いた時間"]}、ほとんど休まず音楽を流し続けました。" },
        ),
        InsightType.TRAVEL to listOf<Template>(
            { s -> "${s["国"]}で聴いた音楽" to "${s["期間"]}、${s["国"]}で${s["その国での再生回数"]}再生。いちばん流れていたのは${s.q("いちばん聴いた曲")}でした。" },
            { s -> "旅のサウンドトラック" to "${s["国"]}で過ごした日々のBGMは${s.q("いちばん聴いた曲")}${s.by("そのアーティスト")}。旅の記憶とともに。" },
        ),
        InsightType.DEVICES to listOf<Template>(
            { s -> "${s["端末の数"]}の端末とともに" to "${s["最初の端末"]}から始まり、いまは${s["最新の端末"]}。いちばん使ったのは${s["いちばん使った端末"]}でした。" },
            { s -> "端末の歩み" to "これまで${s["端末の数"]}の端末で音楽を聴いてきました。最多は${s["いちばん使った端末"]}の${s["その端末での再生回数"]}です。" },
        ),
        InsightType.SKIP_KING to listOf<Template>(
            { s -> "ついスキップする曲" to "${s.q("曲名")}は${s["再生しようとした回数"]}のうち${s["スキップ回数"]}スキップ。それでもまた再生してしまう、不思議な存在です。" },
            { s -> "スキップ率${s["スキップ率"]}" to "いちばんスキップされたのは${s.q("曲名")}${s.by("アーティスト")}。気分に合う日を待っているのかも。" },
        ),
        InsightType.SHUFFLE to listOf<Template>(
            { s -> "シャッフルの移り変わり" to "${s["最初の年"]}は${s["最初の年の割合"]}、${s["最新の年"]}は${s["最新の年の割合"]}。聴き方も少しずつ変わってきました。" },
            { s -> "シャッフル派？" to "シャッフル再生がいちばん多かったのは${s["いちばん高かった年"]}で${s["その年の割合"]}。${s["最新の年"]}は${s["最新の年の割合"]}です。" },
        ),
        InsightType.ON_THIS_DAY to listOf<Template>(
            { s ->
                val (k, v) = s.firstMatching("年前の今日に聴いた曲") ?: ("" to "")
                val ago = k.substringBefore("の今日")
                "${ago}の今日" to "${ago}の${s["今日"]}は、${v}を聴いていました。あの日のこと、覚えていますか？"
            },
            { s ->
                val (k, v) = s.firstMatching("年前の今日に聴いた曲") ?: ("" to "")
                "あの日の${s["今日"]}" to "${k.substringBefore("の今日")}の今日、流れていたのは${v}。${s["見つかった年数"]}の${s["今日"]}をふり返ってみましょう。"
            },
        ),
        InsightType.YEAR_TOP to listOf<Template>(
            { s -> "${s["年"]}の定番" to "${s["年"]}にいちばん聴いたのは${s["1位"]}。${s["1位の回数"]}も再生しました。2位は${s["2位"]}です。" },
            { s -> "${s["年"]}をふり返ると" to "${s["年"]}は${s["その年の再生回数"]}再生。その中心にいたのは${s["1位"]}でした。" },
        ),
        InsightType.MONTH_TOP to listOf<Template>(
            { s -> "${s["月"]}のヘビロテ" to "${s["月"]}によく流れていたのは${s["1位"]}。${s["1位の回数"]}再生しています。" },
            { s -> "あの${s["月"]}" to "${s["月"]}は${s["その月の再生回数"]}再生。1位は${s["1位"]}、2位は${s["2位"]}でした。" },
        ),
        InsightType.ARTIST_STORY to listOf<Template>(
            { s -> "${s["アーティスト"]}と${s["再生回数"]}" to "${s["出会った日"]}に出会ってから、${s["アーティスト"]}を${s["再生回数"]}聴いてきました。${if (s.has("いちばん聴いた曲")) "いちばんは${s.q("いちばん聴いた曲")}です。" else ""}" },
            { s -> "${s["アーティスト"]}との歩み" to "${if (s.has("いちばん聴いた年")) "いちばん聴いたのは${s["いちばん聴いた年"]}で${s["その年の回数"]}。" else ""}これまでに${s["再生回数"]}再生しています。" },
        ),
        InsightType.TRACK_STORY to listOf<Template>(
            { s -> "${s["再生回数"]}聴いた曲" to "${s["初めて聴いた日"]}に出会った${s.q("曲名")}${s.by("アーティスト")}。これまでに${s["再生回数"]}再生しています。" },
            { s -> "${s.q("曲名")}との日々" to "${if (s.has("いちばん聴いた月")) "${s["いちばん聴いた月"]}は${s["その月の回数"]}も聴いた${s.q("曲名")}。" else "${s.q("曲名")}は"}通算${s["再生回数"]}の大切な1曲です。" },
        ),
        InsightType.ANNIVERSARY to listOf<Template>(
            { s -> "出会って${s["年数"]}" to "${s["出会った日"]}、${s.q("最初に聴いた曲")}で${s["アーティスト"]}と出会ってから${s["年数"]}。これまで${s["これまでの再生回数"]}聴いてきました。" },
            { s -> "${s["年数"]}目の記念日" to "${s["記念日"]}は${s["アーティスト"]}と出会った記念日。${s["年数"]}で${s["これまでの再生回数"]}、たくさんの思い出があります。" },
        ),
    )

    private val englishTemplates: Map<InsightType, List<Template>> = mapOf(
        InsightType.FIRST_PLAY to listOf<Template>(
            { s -> "Where it all began" to "On ${s["日付"]}, the very first song you played was ${s.q("曲名")}${s.by("アーティスト")}. Your music story starts here." },
            { s -> "Your first song" to "${s["日付"]} at ${s["時刻"]}${if (s.has("経過年数")) ", ${s["経過年数"]} ago" else ""}. Your Spotify journey kicked off with ${s.q("曲名")}." },
            { s -> "It started here" to "Your first-ever play was ${s.q("曲名")}, back on ${s["日付"]}." },
        ),
        InsightType.YEAR_FIRST to listOf<Template>(
            { s -> "Kicking off ${s["年"]}" to "Your first song of ${s["年"]} was ${s.q("曲名")}${s.by("アーティスト")}, played on ${s["日時"]}." },
            { s -> "${s["年"]} started with this" to "${s.q("曲名")}, played on ${s["日時"]}, was your first song of ${s["年"]}." },
        ),
        InsightType.BIGGEST_DAY to listOf<Template>(
            { s -> "Your biggest listening day" to "On ${s["日付"]}, you listened for ${s["合計時間"]}. ${if (s.has("その日いちばん聴いた曲")) "${s["その日いちばん聴いた曲"]} was on heavy rotation." else "Your most music-filled day ever."}" },
            { s -> "A ${s["合計時間"]} day" to "On ${s["日付"]}, you racked up ${s["再生回数"]}. Music was with you all day." },
        ),
        InsightType.STREAK to listOf<Template>(
            { s -> "${s["連続日数"]} of music" to "From ${s["開始日"]} to ${s["終了日"]}, you didn't miss a single day of listening." },
            { s -> "An unbroken ${s["連続日数"]}" to "Your longest daily listening streak: ${s["連続日数"]}, starting ${s["開始日"]}." },
        ),
        InsightType.OBSESSION to listOf<Template>(
            { s -> "That day on repeat" to "On ${s["日付"]}, ${s.q("曲名")} got ${s["その日の再生回数"]} in a single day. It clearly had a hold on you." },
            { s -> "${s["その日の再生回数"]} in a day" to "${s["日付"]} was all about ${s.q("曲名")}${s.by("アーティスト")}. Your record for one song in a single day." },
        ),
        InsightType.MILESTONE to listOf<Template>(
            { s -> "Your ${s["節目"]}" to "On ${s["日付"]}, your ${s["節目"]} was ${s.q("曲名")}${s.by("アーティスト")}." },
            { s -> "A ${s["節目"]} milestone" to "You reached your ${s["節目"]} on ${s["日付"]}. The song playing was ${s.q("曲名")}." },
        ),
        InsightType.TOTAL_TIME to listOf<Template>(
            { s -> "${s["累計時間"]} of music" to "You've listened for ${s["累計時間"]} in total. That's ${s["東京↔新大阪の新幹線"]} on the Tokyo–Osaka bullet train, or ${s["映画"]}." },
            { s -> "${s["日数"]} of music" to "${s["累計時間"]} in total. That's ${s["日数"]} of nonstop music." },
        ),
        InsightType.NIGHT_OWL to listOf<Template>(
            { s -> "${s["深夜（0時〜5時）の割合"]} after midnight" to "${s["深夜（0時〜5時）の割合"]} of your plays happen between midnight and 5 AM. ${if (s.has("深夜によく聴く曲")) "On sleepless nights, ${s.q("深夜によく聴く曲")} kept you company." else "Even quiet nights had a soundtrack."}" },
            { s -> "Your late-night companion" to "You've racked up ${s["深夜の再生回数"]} after midnight. ${if (s.has("深夜によく聴く曲")) "Your go-to: ${s.q("深夜によく聴く曲")}." else "That's a lot of late-night listening."}" },
        ),
        InsightType.SEASON to listOf<Template>(
            { s -> "Your ${s["季節"]} song" to "Your most played song in ${s["季節"]} is ${s["1位"]}, with ${s["1位の回数"]}." },
            { s -> "${s["季節"]} staples" to "Every ${s["季節"]}, ${s["1位"]} comes back around. Runner-up: ${s["2位"]}." },
        ),
        InsightType.COMEBACK to listOf<Template>(
            { s -> "Back after ${s["離れていた期間"]}" to "You last played ${s.q("曲名")} on ${s["最後に聴いた日"]}. It came back on ${s["再び聴いた日"]}, and you've played it ${s["再会後の再生回数"]} since." },
            { s -> "Welcome back" to "You reunited with ${s.q("曲名")}${s.by("アーティスト")} after ${s["離れていた期間"]}, starting ${s["再び聴いた日"]}." },
        ),
        InsightType.LOYAL_ARTIST to listOf<Template>(
            { s -> "Your longest-running favorite" to "You've played ${s["アーティスト"]} in ${s["聴いた月の数"]} out of ${s["全期間の月数"]}. Always by your side." },
            { s -> "Always there" to "Since ${s["最初に聴いた日"]}, ${s["アーティスト"]} has shown up in ${s["聴いた月の数"]} of your listening." },
        ),
        InsightType.NEW_ARTISTS to listOf<Template>(
            { s -> "${s["いちばん多かった年"]}: a year of discovery" to "You've discovered ${s["出会ったアーティストの合計"]} so far. ${s["いちばん多かった年"]} brought the most, with ${s["その年の数"]}." },
            { s -> "${s["出会ったアーティストの合計"]} discovered" to "In ${s["最新の年"]}, you found ${s["最新の年の数"]} new to you. Your taste keeps growing." },
        ),
        InsightType.SESSION to listOf<Template>(
            { s -> "${s["続いた時間"]} nonstop" to "On ${s["日付"]}, you played ${s["曲数"]} straight from ${s["開始"]} to ${s["終了"]}. Your longest session ever." },
            { s -> "The day it didn't stop" to "On ${s["日付"]}, the music kept going for ${s["続いた時間"]} with barely a break." },
        ),
        InsightType.TRAVEL to listOf<Template>(
            { s -> "Your music in ${s["国"]}" to "${s["期間"]}: ${s["その国での再生回数"]} in ${s["国"]}. Top song: ${s.q("いちばん聴いた曲")}." },
            { s -> "Travel soundtrack" to "Your soundtrack in ${s["国"]} was ${s.q("いちばん聴いた曲")}${s.by("そのアーティスト")}. A song full of travel memories." },
        ),
        InsightType.DEVICES to listOf<Template>(
            { s -> "${s["端末の数"]} and counting" to "It started on ${s["最初の端末"]}, and now it's ${s["最新の端末"]}. Your most used: ${s["いちばん使った端末"]}." },
            { s -> "Your devices over time" to "You've listened on ${s["端末の数"]}. Top of the list: ${s["いちばん使った端末"]}, with ${s["その端末での再生回数"]}." },
        ),
        InsightType.SKIP_KING to listOf<Template>(
            { s -> "The song you keep skipping" to "${s.q("曲名")}: ${s["スキップ回数"]} out of ${s["再生しようとした回数"]}. And yet you keep coming back to it." },
            { s -> "${s["スキップ率"]} skip rate" to "Your most skipped song is ${s.q("曲名")}${s.by("アーティスト")}. Maybe it's waiting for the right mood." },
        ),
        InsightType.SHUFFLE to listOf<Template>(
            { s -> "How you shuffle" to "Shuffle was ${s["最初の年の割合"]} in ${s["最初の年"]} and ${s["最新の年の割合"]} in ${s["最新の年"]}. Your listening keeps evolving." },
            { s -> "Team shuffle?" to "Your shuffle peak was ${s["いちばん高かった年"]} at ${s["その年の割合"]}. In ${s["最新の年"]}, it's ${s["最新の年の割合"]}." },
        ),
        InsightType.ON_THIS_DAY to listOf<Template>(
            { s ->
                val (k, v) = s.firstMatching("年前の今日に聴いた曲") ?: ("" to "")
                val ago = k.substringBefore("年前").toIntOrNull()?.let { "$it ${if (it == 1) "year" else "years"} ago" }.orEmpty()
                "On this day, $ago" to "On ${s["今日"]}, $ago, you were listening to $v. Remember that day?"
            },
            { s ->
                val (k, v) = s.firstMatching("年前の今日に聴いた曲") ?: ("" to "")
                val ago = k.substringBefore("年前").toIntOrNull()?.let { "$it ${if (it == 1) "year" else "years"} ago" }.orEmpty()
                "${s["今日"]}, years ago" to "$ago today, $v was playing. Look back on ${s["見つかった年数"]} of ${s["今日"]}."
            },
        ),
        InsightType.YEAR_TOP to listOf<Template>(
            { s -> "Your ${s["年"]} anthem" to "Your top song of ${s["年"]} was ${s["1位"]}, with ${s["1位の回数"]}. Runner-up: ${s["2位"]}." },
            { s -> "Looking back on ${s["年"]}" to "You racked up ${s["その年の再生回数"]} in ${s["年"]}, and ${s["1位"]} was at the center of it all." },
        ),
        InsightType.MONTH_TOP to listOf<Template>(
            { s -> "${s["月"]} on repeat" to "In ${s["月"]}, ${s["1位"]} was your go-to, with ${s["1位の回数"]}." },
            { s -> "Back in ${s["月"]}" to "${s["その月の再生回数"]} in ${s["月"]}. #1 was ${s["1位"]}, #2 was ${s["2位"]}." },
        ),
        InsightType.ARTIST_STORY to listOf<Template>(
            { s -> "${s["アーティスト"]}: ${s["再生回数"]}" to "Since ${s["出会った日"]}, you've given ${s["アーティスト"]} ${s["再生回数"]}.${if (s.has("いちばん聴いた曲")) " Your favorite: ${s.q("いちばん聴いた曲")}." else ""}" },
            { s -> "You & ${s["アーティスト"]}" to "${if (s.has("いちばん聴いた年")) "Your peak was ${s["いちばん聴いた年"]}, with ${s["その年の回数"]}. " else ""}${s["再生回数"]} so far." },
        ),
        InsightType.TRACK_STORY to listOf<Template>(
            { s -> "A song with ${s["再生回数"]}" to "You first found ${s.q("曲名")}${s.by("アーティスト")} on ${s["初めて聴いた日"]}. ${s["再生回数"]} since." },
            { s -> "You & ${s.q("曲名")}" to "${if (s.has("いちばん聴いた月")) "In ${s["いちばん聴いた月"]}, ${s.q("曲名")} got ${s["その月の回数"]}. " else ""}${s["再生回数"]} in total. A real keeper." },
        ),
        InsightType.ANNIVERSARY to listOf<Template>(
            { s -> "${s["年数"]} together" to "You met ${s["アーティスト"]} through ${s.q("最初に聴いた曲")} on ${s["出会った日"]}. ${s["年数"]} and ${s["これまでの再生回数"]} later, here you are." },
            { s -> "Happy anniversary" to "${s["記念日"]} marks ${s["年数"]} since you found ${s["アーティスト"]}. ${s["これまでの再生回数"]} of memories." },
        ),
    )
}
