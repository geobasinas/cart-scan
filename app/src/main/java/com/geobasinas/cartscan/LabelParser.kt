package com.geobasinas.cartscan

import java.text.Normalizer
import kotlin.math.abs

data class ParsedLabel(val name: String, val priceCents: Int?)

object LabelParser {
    private const val currency = """(?:€|(?<!\p{L})(?:EUR|ΕUR|EΥR|[ΕE][ΥY][ΡP][ΩW])(?!\p{L}))"""
    private const val unit = """(?:KG|ΚΙΛ[ΑΟ]|GR|G|ΛΙΤΡΟ|ML|CL|L|Λ|100\s*G|ΤΕΜ\.?|ΤΜΧ\.?)(?![\p{L}\d])"""
    private const val kilo = """[ΤT][ΙI][ΜM][ΗH]\s+[ΚK][ΙI][ΛLΑA][ΟO][ΥY]"""
    private const val weight = """[ΒB][ΑA][ΡP][ΟO][ΣS]"""
    private const val total = """(?:[ΑA][ΞX][ΙI][ΑA]|[ΣS][ΥY][ΝN][ΟO][ΛL][ΟO])"""
    private val money = Regex(
        """(?<![\p{L}\d.,])($currency\s*)?(\d{1,7})(?:\s*[,.·:]\s*([\dOΟ]{1,3}))?(?:\.?(?:\s*($currency)))?(?![\d.,])""",
    )
    private val marker = Regex("""(?<!\p{L})($kilo|$weight|$total)(?!\p{L})""")
    private val totalMarker = Regex(total)
    private val kiloMarker = Regex(kilo)
    private val weightMarker = Regex(weight)
    private val currencyOnly = Regex("""$currency\s*[:=]?""")
    private val unitSuffix = Regex("""^\s*/\s*$unit""")
    private val unitPrefix = Regex("""$currency\s*/\s*$unit\s*[:=]?\s*$""")
    private val weightSuffix = Regex("""^\s*(?:$unit|ΚG|ΓΡ)(?![\p{L}\d])""")
    private val date = Regex("""(?<!\d)\d{1,4}\s*[-/.]\s*\d{1,2}\s*[-/.]\s*\d{2,4}(?!\d)""")
    private val codes = Regex("""(?<!\p{L})(?:[ΦFΡP]\s*[.·]?\s*[ΚK]\s*[.·]?|PLU)\s*[:#]?\s*(?:\d[\d\s]*)?""")
    private val unreadableCode = Regex("""(?<!\p{L})(?:[^\s]\s*[.·]\s*)*[ΚK]\s*[.·]\s*\d{6,}""")
    private val nameText = Regex("""\p{L}""")
    private val spacer = Regex("""\s+""")
    private val marks = Regex("""\p{M}+""")
    private val priceLabel = Regex("""^(?:(?:PRICE|ΤΙΜΗ|ΠΡΟΣΦΟΡΑ|OFFER|$currency)\s*[:=]?)$""")
    private val boilerplate = Regex(
        """(?<!\p{L})(?:ΣΚΛΑΒΕΝΙΤΗΣ|ΣΚΛΑΒΕΝΙΤHΣ|SUPERMARKET|ΤΟΣΟ ΦΘΗΝΑ|[ΑA][ΒB] ΒΑΣΙΛΟΠΟΥΛΟΣ|Μ[ΥY] ΜΑΡΚΕΤ|MY MARKET|ΜΑΣΟΥΤΗΣ|ΚΡΗΤΙΚΟΣ|ΓΑΛΑΞΙΑΣ|LIDL|ΑΝΑΚΥΚΛ\p{L}*|RECYCL\p{L}*|ΣΥΣΚΕΥΑΣΙΑ|ΔΙΑΤΗΡΕΙΤΑΙ)(?!\p{L})""",
    )

    fun parse(text: String): ParsedLabel {
        val lines = text.lineSequence().map { Normalizer.normalize(it.trim(), Normalizer.Form.NFC).replace(spacer, " ") }
            .filter { it.isNotEmpty() }.toList()
        val folded = lines.map(::fold)
        val markers = folded.map { marker.findAll(it).toList() }
        val numbers = folded.flatMapIndexed { index, original ->
            val line = codes.replace(date.replace(original) { " ".repeat(it.value.length) }) { " ".repeat(it.value.length) }
            val previous = markers.getOrNull(index - 1)?.singleOrNull()
                ?.takeIf { folded[index - 1].substring(it.range.last + 1).none(Char::isDigit) }
            val next = folded.getOrNull(index + 1)?.trim(':', ' ')
            val nextTotal = next?.let(totalMarker::matches) == true
            money.findAll(line).mapNotNull { match ->
                val whole = match.groupValues[2]
                val fraction = match.groupValues[3]
                val before = line.substring(0, match.range.first)
                val after = line.substring(match.range.last + 1)
                val standalone = before.isBlank() && after.isBlank()
                val explicit = match.groups[1] != null || match.groups[4] != null ||
                    standalone && next?.let(currencyOnly::matches) == true
                val inline = markers[index].lastOrNull { it.range.last < match.range.first }
                val field = (inline ?: previous?.takeIf { before.isBlank() })?.value?.let(::field)
                val perUnit = field == Field.KILO || unitSuffix.containsMatchIn(after) || unitPrefix.containsMatchIn(before)
                val start = inline?.range?.first ?: unitPrefix.find(before)?.range?.first ?: match.range.first
                if (before.endsWith('-') || (!explicit && after.firstOrNull()?.isLetter() == true &&
                        !weightSuffix.containsMatchIn(after))
                ) return@mapNotNull null
                if (weightSuffix.containsMatchIn(after) && !perUnit) return@mapNotNull null
                val corrected = fraction.replace('O', '0').replace('Ο', '0')
                if (corrected != fraction && !explicit && field == null && !nextTotal) return@mapNotNull null
                if (fraction.length == 3 || field == Field.WEIGHT) {
                    if (fraction.isEmpty()) return@mapNotNull null
                    return@mapNotNull Candidate(index, start, null, (whole + "." + corrected).toDouble(), false, 0)
                }
                val markedTotal = field == Field.TOTAL || (nextTotal && standalone)
                if (fraction.length < 2 && !explicit && !markedTotal && !perUnit) return@mapNotNull null
                val cents = parseCents(if (fraction.isEmpty()) whole else "$whole.$corrected") ?: return@mapNotNull null
                val rank = when {
                    perUnit -> 0
                    markedTotal && explicit -> 6
                    markedTotal -> 5
                    explicit -> 4
                    standalone -> 2
                    else -> 1
                }
                Candidate(index, start, cents, null, perUnit, rank)
            }.toList()
        }
        val prices = numbers.filter { it.cents != null && !it.perUnit }
        val best = prices.filter { it.rank >= 4 }.maxByOrNull { it.rank }
            ?: weighedTotal(numbers, prices)
            ?: prices.maxByOrNull { it.rank }
        val cutoffs = numbers.groupBy { it.line }.mapValues { (_, matches) -> matches.minOf { it.start } }
        val metadata = folded.map { line ->
            listOf(codes.find(line), unreadableCode.find(line), date.find(line))
                .mapNotNull { it?.range?.first }.minOrNull()
        }
        val nameLines = lines.mapIndexedNotNull { index, line ->
            val end = minOf(
                cutoffs[index] ?: line.length,
                markers[index].firstOrNull()?.range?.first ?: line.length,
                metadata[index] ?: line.length,
            )
            val candidate = line.take(end).trim(' ', ':', '-', '=', '|', '€')
            val key = fold(candidate)
            if (nameText.containsMatchIn(candidate) && !priceLabel.matches(key) && !boilerplate.containsMatchIn(key)) {
                index to candidate
            } else null
        }
        val beforePrice = nameLines.filter { best == null || it.first <= best.line }
        val candidates = beforePrice.ifEmpty { nameLines }
        val firstName = candidates.firstOrNull()?.first
        val endOfName = firstName?.let { start -> (start until metadata.size).firstOrNull { metadata[it] != null } }
        val name = candidates.takeWhile { endOfName == null || it.first <= endOfName }.joinToString(" ") { it.second }
        return ParsedLabel(name, best?.cents)
    }

    private fun weighedTotal(numbers: List<Candidate>, prices: List<Candidate>): Candidate? {
        val weights = numbers.mapNotNull { it.kilos }.filter { it in 0.001..50.0 }
        val rates = numbers.filter { it.cents != null }
        val matches = prices.filter { totalPrice ->
            rates.any { rate ->
                rate !== totalPrice &&
                    weights.any { kilos -> abs(rate.cents!! * kilos - totalPrice.cents!!) <= 1.0 }
            }
        }
        return matches.singleOrNull()
    }

    private fun fold(text: String): String =
        Normalizer.normalize(text, Normalizer.Form.NFD).replace(marks, "").map(Char::uppercaseChar).joinToString("")

    private fun field(marker: String): Field = when {
        kiloMarker.matches(marker) -> Field.KILO
        weightMarker.matches(marker) -> Field.WEIGHT
        else -> Field.TOTAL
    }

    private enum class Field { KILO, WEIGHT, TOTAL }
    private data class Candidate(
        val line: Int, val start: Int, val cents: Int?, val kilos: Double?, val perUnit: Boolean, val rank: Int,
    )
}
