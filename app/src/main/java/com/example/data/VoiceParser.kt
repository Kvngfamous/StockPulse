package com.example.data

import kotlin.math.max
import kotlin.math.min

data class ParsedVoiceItem(
    val sku: SkuItem,
    val mode: String, // UNIT or BULK
    val qty: Int,
)

data class VoiceParseResult(
    val items: List<ParsedVoiceItem>,
    val detectedPayment: PaymentMethod?,
)

object VoiceParser {
    private val numMap = mapOf(
        "one" to 1, "won" to 1, "wan" to 1, "otu" to 1, "daya" to 1, "okan" to 1,
        "two" to 2, "tu" to 2, "to" to 2, "abuo" to 2, "biyu" to 2, "meji" to 2,
        "three" to 3, "tree" to 3, "tri" to 3, "ato" to 3, "uku" to 3, "meta" to 3,
        "four" to 4, "fo" to 4, "ano" to 4, "hudu" to 4, "merin" to 4,
        "five" to 5, "faiv" to 5, "ise" to 5, "biyar" to 5, "marun" to 5,
        "six" to 6, "sis" to 6,
        "seven" to 7,
        "eight" to 8, "ait" to 8,
        "nine" to 9,
        "ten" to 10,
        "dozen" to 12,
        "crate" to 1,
        "carton" to 1,
    )

    private val bulkWords = setOf(
        "carton", "cartons", "katon", "caton",
        "pack", "packs", "pak",
        "crate", "crates", "kret",
        "bag", "bags",
    )

    private val stopWords = setOf(
        "sell", "add", "give", "buy", "of", "the", "a", "an",
        "pieces", "pcs", "tin", "tins",
    )

    private val payWords = mapOf(
        "transfer" to PaymentMethod.TRANSFER,
        "tranfa" to PaymentMethod.TRANSFER,
        "cash" to PaymentMethod.CASH,
        "kash" to PaymentMethod.CASH,
        "pos" to PaymentMethod.POS,
        "card" to PaymentMethod.POS,
        "credit" to PaymentMethod.CREDIT,
        "owe" to PaymentMethod.CREDIT,
        "gbese" to PaymentMethod.CREDIT,
    )

    fun normPhonetic(input: String): String {
        return input.lowercase()
            .replace(Regex("[^a-z0-9\\s]"), " ")
            .replace("ph", "f")
            .replace("th", "t")
            .replace("gh", "g")
            .replace("ck", "k")
            .replace(Regex("c(?=[aou])"), "k")
            .replace("z", "s")
            .replace("sh", "s")
            .replace("ch", "s")
            .replace(Regex("ea|ee|ie"), "i")
            .replace(Regex("oo|ou"), "u")
            .replace(Regex("ai|ay|ei"), "e")
            .replace(Regex("(.)\\1+"), "$1")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun editDist(a: String, b: String): Int {
        val m = a.length
        val n = b.length
        val dp = Array(m + 1) { IntArray(n + 1) }
        for (i in 0..m) dp[i][0] = i
        for (j in 0..n) dp[0][j] = j
        for (i in 1..m) {
            for (j in 1..n) {
                dp[i][j] = if (a[i - 1] == b[j - 1]) {
                    dp[i - 1][j - 1]
                } else {
                    1 + min(dp[i - 1][j], min(dp[i][j - 1], dp[i - 1][j - 1]))
                }
            }
        }
        return dp[m][n]
    }

    fun fuzzyScore(spoken: String, sku: SkuItem): Double {
        val pSp = normPhonetic(spoken)
        val pNm = normPhonetic(sku.name)
        if (pSp.isEmpty()) return 0.0
        if (pNm.contains(pSp) || pSp.contains(pNm)) return 0.96
        val sw = pSp.split(" ")
        val nw = pNm.split(" ")
        var hits = 0.0
        for (w in sw) {
            if (w.length < 2) continue
            var bestW = 0.0
            for (tw in nw) {
                val denom = max(w.length, tw.length).coerceAtLeast(1)
                val sim = 1.0 - editDist(w, tw).toDouble() / denom
                bestW = if (tw.contains(w) || w.contains(tw)) max(bestW, 0.9) else max(bestW, sim)
            }
            if (bestW >= 0.56) hits += bestW
        }
        return hits / max(1, sw.size)
    }

    fun parse(raw: String, skus: List<SkuItem>): VoiceParseResult {
        if (skus.isEmpty()) return VoiceParseResult(emptyList(), null)
        var detectedPay: PaymentMethod? = null
        var cleaned = raw.lowercase()

        for ((pw, method) in payWords) {
            val regex = Regex("\\b$pw\\b", RegexOption.IGNORE_CASE)
            if (regex.containsMatchIn(cleaned)) {
                detectedPay = method
                cleaned = cleaned.replace(regex, "")
            }
        }

        val chunks = cleaned.split(Regex(",| and | plus | with |\\band\\b", RegexOption.IGNORE_CASE))
            .map { it.trim() }
            .filter { it.isNotEmpty() }

        val results = mutableListOf<ParsedVoiceItem>()
        for (ch in chunks) {
            val words = ch.split(Regex("\\s+"))
            val keep = mutableListOf<String>()
            var qty = 1
            var mode = "UNIT"
            for (w in words) {
                if (w.matches(Regex("^\\d+$"))) {
                    qty = w.toIntOrNull()?.coerceAtLeast(1) ?: 1
                    continue
                }
                val numVal = numMap[w]
                if (numVal != null && qty == 1) {
                    qty = numVal
                    if (w == "crate" || w == "carton") mode = "BULK"
                    continue
                }
                if (bulkWords.contains(w)) {
                    mode = "BULK"
                    continue
                }
                if (!stopWords.contains(w)) keep.add(w)
            }
            val query = keep.joinToString(" ").trim()
            if (query.isEmpty()) continue
            var best: SkuItem? = null
            var bestScore = 0.0
            for (s in skus) {
                val sc = fuzzyScore(query, s)
                if (sc > bestScore) {
                    bestScore = sc
                    best = s
                }
            }
            if (best != null && bestScore >= 0.45) {
                val finalMode = if (mode == "BULK" && best.packSize <= 1) "UNIT" else mode
                results.add(ParsedVoiceItem(best, finalMode, qty))
            }
        }
        return VoiceParseResult(results, detectedPay)
    }
}
