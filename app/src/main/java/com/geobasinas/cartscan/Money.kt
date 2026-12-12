package com.geobasinas.cartscan

import java.util.Locale

private val editablePrice = Regex("""\d{1,7}(?:[,.]\d{1,2})?""")

internal fun parseCents(text: String): Int? {
    val price = text.trim()
    if (!editablePrice.matches(price)) return null
    return price.replace(',', '.').toBigDecimal().movePointRight(2).toInt()
}

internal fun formatPriceInput(cents: Int): String =
    String.format(Locale.ROOT, "%d,%02d", cents / 100, cents % 100)

internal fun formatEuros(cents: Long): String =
    String.format(Locale.ROOT, "%d,%02d €", cents / 100, cents % 100)
