package com.geobasinas.cartscan

internal object OcrSelection {
    private val words = Regex("""[\p{L}\p{N}]+""")
    private val allowed = Regex("""[\p{L}\p{N}\s.,:()&\-+%'’/®™]""")

    fun isComplete(label: ParsedLabel): Boolean = label.priceCents != null && nameQuality(label.name) >= 3

    fun choose(primary: ParsedLabel?, neural: ParsedLabel): ParsedLabel {
        if (primary == null) return neural
        val primaryQuality = nameQuality(primary.name)
        val neuralQuality = nameQuality(neural.name)
        return when {
            neural.priceCents != null && primary.priceCents != null &&
                neural.priceCents != primary.priceCents -> primary
            neural.priceCents != null && primary.priceCents == null -> neural
            neuralQuality > primaryQuality -> ParsedLabel(neural.name, primary.priceCents ?: neural.priceCents)
            else -> primary
        }
    }

    private fun nameQuality(name: String): Int {
        if (name.isBlank()) return 0
        var penalties = name.count { !allowed.matches(it.toString()) || it in '\u1F00'..'\u1FFF' }
        var previousGreek: Boolean? = null
        var scriptChanges = 0
        for (word in words.findAll(name).map { it.value }) {
            val hasGreek = word.any { it in '\u0370'..'\u03FF' || it in '\u1F00'..'\u1FFF' }
            val hasLatin = word.any { it in 'A'..'Z' || it in 'a'..'z' }
            if (hasGreek && hasLatin || word.first().isDigit() && word.drop(1).any { it in '\u0370'..'\u03FF' }) {
                penalties++
            }
            if (hasGreek != hasLatin && word.none(Char::isDigit)) {
                if (previousGreek != null && previousGreek != hasGreek) scriptChanges++
                previousGreek = hasGreek
            }
        }
        penalties += (scriptChanges - 1).coerceAtLeast(0)
        return if (name.count(Char::isLetter) < 2) 1 else (3 - penalties).coerceAtLeast(1)
    }
}
