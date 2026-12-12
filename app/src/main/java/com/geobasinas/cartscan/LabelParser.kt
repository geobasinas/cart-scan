package com.geobasinas.cartscan

data class ParsedLabel(val name: String, val priceCents: Int?)

object LabelParser {
    private const val currency = """(?:€|EUR\b)"""
    private const val unit = """(?:kg|κιλά|κιλό|κιλα|κιλο|gr|g|λίτρο|λιτρο|ml|cl|l|λ|100\s*g|τεμ\.?|τμχ\.?)(?![\p{L}\d])"""
    private val price = Regex(
        """(?<![\p{L}\d.,])($currency\s*)?(\d{1,7}(?:[,.]\d{2})?)(\s*$currency)?(?![\d.,])""",
        RegexOption.IGNORE_CASE,
    )
    private val unitSuffix = Regex("""^\s*(?:$currency\s*)?/\s*$unit""", RegexOption.IGNORE_CASE)
    private val unitPrefix = Regex("""$currency\s*/\s*$unit\s*[:=]?\s*$""", RegexOption.IGNORE_CASE)
    private val weightSuffix = Regex("""^\s*(?:kg|gr|g|ml|cl|l|λ|κg|γρ|κιλά|κιλό)\b""", RegexOption.IGNORE_CASE)
    private val nameText = Regex("""\p{L}""")
    private val spacer = Regex("""\s+""")
    private val priceLabel = Regex("""^(?:PRICE|ΤΙΜ[ΗΉ]|ΠΡΟΣΦΟΡ[ΑΆ]|OFFER)\s*[:=]?$""", RegexOption.IGNORE_CASE)

    fun parse(text: String): ParsedLabel {
        val lines = text.lineSequence().map { it.trim().replace(spacer, " ") }.filter { it.isNotEmpty() }.toList()
        val prices = lines.flatMapIndexed { index, line ->
            price.findAll(line).mapNotNull { match ->
                val amount = match.groupValues[2]
                val explicit = match.groups[1] != null || match.groups[3] != null
                val before = line.substring(0, match.range.first)
                val after = line.substring(match.range.last + 1)
                val perUnit = unitSuffix.containsMatchIn(after) || unitPrefix.containsMatchIn(before)
                if (perUnit) {
                    Candidate(index, unitPrefix.find(before)?.range?.first ?: match.range.first, null, 0)
                } else if ((!explicit && amount.none { it == ',' || it == '.' }) ||
                    weightSuffix.containsMatchIn(after) || (!explicit && after.firstOrNull()?.isLetter() == true)
                ) {
                    null
                } else {
                    val rank = if (explicit) 3 else if (before.isBlank() && after.isBlank()) 2 else 1
                    parseCents(amount)?.let { Candidate(index, match.range.first, it, rank) }
                }
            }.toList()
        }
        val best = prices.filter { it.cents != null }.maxByOrNull { it.rank }
        val cutoffs = prices.groupBy { it.line }.mapValues { (_, matches) -> matches.minOf { it.start } }
        val nameLines = lines.mapIndexedNotNull { index, line ->
            val candidate = line.take(cutoffs[index] ?: line.length).trim(' ', ':', '-', '=', '|', '€')
            if (nameText.containsMatchIn(candidate) && !priceLabel.matches(candidate)) index to candidate else null
        }
        val beforePrice = nameLines.filter { best == null || it.first <= best.line }
        val name = beforePrice.ifEmpty { nameLines }.joinToString(" ") { it.second }
        return ParsedLabel(name, best?.cents)
    }

    private data class Candidate(val line: Int, val start: Int, val cents: Int?, val rank: Int)
}
