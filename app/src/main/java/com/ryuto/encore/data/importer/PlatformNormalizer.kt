package com.ryuto.encore.data.importer

// 例: "Android OS 11 API 30 (samsung, SCG01)" -> "samsung SCG01"
//     "Partner android_tv SHARP;AQUOS-TVJ19;..." -> "SHARP AQUOS-TVJ19"
object PlatformNormalizer {

    private val vendorModel = Regex("""\(([^,()]+),\s*([^)]+)\)""")

    fun normalize(raw: String): String {
        val p = raw.trim()
        val lower = p.lowercase()
        vendorModel.find(p)?.let { m ->
            val (vendor, model) = m.destructured
            return "${vendor.trim()} ${model.trim()}"
        }
        return when {
            lower.startsWith("partner ") -> p.removePrefix("Partner ").substringAfter(' ')
                .split(';').take(2).filter { it.isNotBlank() }.joinToString(" ")
                .ifBlank { "パートナーデバイス" }
            lower == "android" || lower.startsWith("android") -> "Android"
            lower == "ios" || lower.startsWith("ios") -> "iPhone / iPad"
            lower.startsWith("windows") -> "Windows"
            lower.startsWith("os x") || lower.startsWith("macos") -> "Mac"
            lower.contains("web_player") || lower.startsWith("web") -> "Web Player"
            lower.contains("cast") -> "Cast"
            lower.contains("playstation") || lower.startsWith("ps") -> "PlayStation"
            else -> p.substringBefore(' ').ifBlank { "不明" }
        }
    }
}
