package com.geobasinas.cartscan

import org.junit.Assert.assertEquals
import org.junit.Test

class LabelParserTest {
    @Test fun greekNameWithWeightAndCommaPrice() {
        assertEquals(ParsedLabel("Γιαούρτι στραγγιστό 200g", 245), LabelParser.parse("Γιαούρτι στραγγιστό 200g\n2,45 €"))
    }

    @Test fun englishNameAndDotPriceWithCurrencyPrefix() {
        assertEquals(ParsedLabel("Orange Juice 500ml", 129), LabelParser.parse("Orange Juice 500ml\nEUR 1.29"))
    }

    @Test fun mixedScriptMultiLineNameAndInlinePrice() {
        assertEquals(ParsedLabel("Φρέσκο Γάλα Fresh Milk 1L", 199), LabelParser.parse("Φρέσκο Γάλα\nFresh Milk 1L 1,99€"))
    }

    @Test fun filtersUnitPricesBeforeAndAfterMainPrice() {
        for (unit in listOf("kg", "κιλό", "L", "λ")) {
            assertEquals(ParsedLabel("Product", 275), LabelParser.parse("Product\n9,99 €/$unit\n2,75"))
            assertEquals(ParsedLabel("Product", 275), LabelParser.parse("Product\n2,75 € 9,99 €/$unit"))
            assertEquals(ParsedLabel("Product", 275), LabelParser.parse("Product\n€/$unit: 9,99\n2,75"))
        }
    }

    @Test fun ignoresBarcodeDigitOnlyLinesAndDecimalWeights() {
        assertEquals(ParsedLabel("Πορτοκάλια 1.25 kg", 199), LabelParser.parse("5201234567890\nΠορτοκάλια 1.25 kg\n42\n1.99\n01234567"))
    }

    @Test fun acceptsWholePricesOnlyWithCurrency() {
        assertEquals(ParsedLabel("Bread", 300), LabelParser.parse("3 EUR\nBread\n1234"))
    }

    @Test fun missingAndInvalidCandidatesStayUnfilled() {
        assertEquals(ParsedLabel("", null), LabelParser.parse(" \n "))
        assertEquals(ParsedLabel("", null), LabelParser.parse("5201234567890"))
        assertEquals(ParsedLabel("Coffee", null), LabelParser.parse("Coffee\n2,999\n4.50 €/kg"))
        assertEquals(ParsedLabel("", 299), LabelParser.parse("2,99"))
    }
}
