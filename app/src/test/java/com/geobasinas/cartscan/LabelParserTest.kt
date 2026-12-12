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

    @Test fun extractsTheTotalsFromTheTwoWeighedStickerTranscriptions() {
        assertEquals(
            ParsedLabel("ΦΙΛΕΤΟ ΓΑΛΟΠ ΤΟΣΤ ΥΦΑΝΤΗΣ ΚΑΠΝ ΕΛΛΑΔΑΣ.", 199),
            LabelParser.parse("""
                ΦΙΛΕΤΟ ΓΑΛΟΠ ΤΟΣΤ ΥΦΑΝΤΗΣ ΚΑΠΝ
                ΕΛΛΑΔΑΣ.
                Φ. Κ. 1235708
                12-12-2026
                ΤΙΜΗ ΚΙΛΟΥ 10.15
                ΒΑΡΟΣ 0.196
                ΑΞΙΑ 1.99 EUR
                ΣΚΛΑΒΕΝΙΤΗΣ
            """.trimIndent()),
        )
        assertEquals(
            ParsedLabel("ΓΚΟΥΝΤΑ ΟΛΛΑΝΔΙΑΣ ΦΡΑΤΖΟΛΑ", 350),
            LabelParser.parse("""
                ΓΚΟΥΝΤΑ ΟΛΛΑΝΔΙΑΣ ΦΡΑΤΖΟΛΑ
                Φ. Κ. 1036187
                12-12-2026
                ΤΙΜΗ ΚΙΛΟΥ 5.90
                ΒΑΡΟΣ 0.594
                ΑΞΙΑ 3.50 EUR
                ΣΚΛΑΒΕΝΙΤΗΣ
            """.trimIndent()),
        )
    }

    @Test fun readsSplitAndNoisyPriceFieldsWithoutExtractingTheRateOrWeight() {
        assertEquals(
            ParsedLabel("ΦΙΛΕΤΟ ΓΑΛΟΠ ΤΟΣΤ ΥΦΑΝΤΗΣ ΚΑΠΝ ΕΛΛΑΔΑΣ.", 199),
            LabelParser.parse("ΦΙΛΕΤΟ ΓΑΛΟΠ ΤΟΣΤ ΥΦΑΝΤΗΣ ΚΑΠΝ\nΕΛΛΑΔΑΣ. F . K . 1235708\n" +
                "12 / 12 / 26\nTIMH KIΛOY\n10.15 EUR\nBAPOΣ 0 . 196\nAΞIA\n1 . 99\nEUR\nΣΚΛΑΒΕΝΙΤΗΣ"),
        )
        assertEquals(
            ParsedLabel("ΓΚΟΥΝΤΑ ΟΛΛΑΝΔΙΑΣ ΦΡΑΤΖΟΛΑ", 350),
            LabelParser.parse("supermarket\nΓΚΟΥΝΤΑ ΟΛΛΑΝΔΙΑΣ ΦΡΑΤΖΟΛΑ\n12-12-2026  Φ.Κ.1036187\n" +
                "ΤΙΜΗ ΚΙΛΟΥ 5,90 ΒΑΡΟΣ 0,594\nΣΥΝΟΛΟ: 3 ,5O ΕΥΡΏ\nΣΚΛΑΒΕΝΙΤΗΣ τόσο φθηνά"),
        )
        assertEquals(199, LabelParser.parse("1:99. EUR").priceCents)
        assertEquals(
            ParsedLabel("ΓΚΟΥΝΤΑ ΦΡΑΤΖΟΛΑ", 350),
            LabelParser.parse("ΓΚΟΥΝΤΑ ΦΡΑΤΖΟΛΑ\n4. κ. 1036187\nπι ττττ γττ τετ\n3.50 EUR"),
        )
    }

    @Test fun infersTheWeighedTotalIfTheFieldNamesAreIllegible() {
        assertEquals(ParsedLabel("ΦΙΛΕΤΟ", 199), LabelParser.parse("ΦΙΛΕΤΟ\n10.15 0.196\n1.99"))
        assertEquals(ParsedLabel("ΓΚΟΥΝΤΑ", 350), LabelParser.parse("ΓΚΟΥΝΤΑ\n5,90\n0,594\n3,50"))
        assertEquals(ParsedLabel("ΓΚΟΥΝΤΑ", 350), LabelParser.parse("ΓΚΟΥΝΤΑ\n3,50\n5,90\n0,594"))
    }

    @Test fun retainsExplicitTotalsAndDoesNotTreatMetadataAsProductsOrPrices() {
        assertEquals(ParsedLabel("Ζαμπόν", 799), LabelParser.parse("LIDL\nΖαμπόν\n4,30\nΣΥΝΟΛΟ\n7,99 EUR\nLIDL"))
        assertEquals(
            ParsedLabel("Τυρί", null),
            LabelParser.parse("Τυρί\nΤΙΜΗ ΚΙΛΟΥ 8,20 EUR\nΒΑΡΟΣ 0,20\n12/12/26\nΦ.Κ. 1036187\nPLU 1234"),
        )
        assertEquals(
            ParsedLabel("", null),
            LabelParser.parse("ΣΚΛΑΒΕΝΙΤΗΣ\nsupermarket\nτόσο φθηνά\nΑΒ ΒΑΣΙΛΟΠΟΥΛΟΣ\nΜΥ ΜΑΡΚΕΤ\n" +
                "ΜΑΣΟΥΤΗΣ\nΚΡΗΤΙΚΟΣ\nΓΑΛΑΞΙΑΣ\nLIDL\nΑνακυκλώστε τη συσκευασία"),
        )
    }
}
