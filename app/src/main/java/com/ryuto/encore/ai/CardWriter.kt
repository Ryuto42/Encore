package com.ryuto.encore.ai

import com.ryuto.encore.domain.insight.StoredFacts
import java.text.Normalizer

data class CardText(val title: String, val body: String, val ai: Boolean)

interface CardWriter {
    suspend fun write(facts: StoredFacts): CardText?
}

class FallbackCardWriter(
    val gemini: GeminiNanoWriter,
    private val template: TemplateCardWriter = TemplateCardWriter(),
) {
    suspend fun write(facts: StoredFacts, allowAi: Boolean = true): CardText =
        (if (allowAi) gemini.write(facts) else null) ?: template.write(facts)

    suspend fun writeWithAiOnly(facts: StoredFacts): CardText? = gemini.write(facts)
}

object FactChecker {
    private val number = Regex("""\d+(?:\.\d+)?""")
    private val ignorable = Regex("""[\s,，、。・「」『』"'“”‘’（）()\[\]【】!！?？〜~\-—–]""")

    const val MAX_TITLE = 24
    const val MAX_BODY = 110
    const val MAX_TITLE_EN = 60
    const val MAX_BODY_EN = 230

    private fun nfkc(s: String) = Normalizer.normalize(s, Normalizer.Form.NFKC)

    fun normalize(s: String): String = nfkc(s).lowercase().replace(ignorable, "")

    fun numbersIn(s: String): Set<String> = number.findAll(nfkc(s).replace(",", "")).map { it.value.trimStart('0').ifEmpty { "0" } }.toSet()

    fun verify(text: CardText, facts: StoredFacts): Boolean {
        if (text.title.isBlank() || text.body.isBlank()) return false
        val (maxTitle, maxBody) = if (facts.isEnglish) MAX_TITLE_EN to MAX_BODY_EN else MAX_TITLE to MAX_BODY
        if (text.title.length > maxTitle || text.body.length > maxBody) return false
        val all = text.title + text.body
        val flat = normalize(all)
        if (facts.required.any { normalize(it) !in flat }) return false
        val allowed = buildSet {
            (facts.sheet.values + facts.required).forEach { addAll(numbersIn(it)) }
            add("0"); add("1")
        }
        return numbersIn(all).all { it in allowed }
    }
}
