package com.geobasinas.cartscan

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OcrSelectionTest {
    @Test fun cleanMixedLanguageLabelsDoNotNeedAFallback() {
        assertTrue(OcrSelection.isComplete(ParsedLabel("Φρέσκο Γάλα Fresh Milk 1L", 199)))
        assertFalse(OcrSelection.isComplete(ParsedLabel("Φρέσκο Γάλα", null)))
        assertFalse(OcrSelection.isComplete(ParsedLabel("ΓἨΦΥΜΤΑ ΘΠΑΝΟΙΑΣ 4ΡΑΤΖΟΛΑ", 350)))
        assertFalse(OcrSelection.isComplete(ParsedLabel("ΦΙΛΕΤΟ FANON ΤΩΣΤ YOANTHE ΚΑΠΗ 4 ENNADAZ.", 199)))
    }

    @Test fun choosesACleanerCompleteResultButKeepsAnExistingPriceOnConflict() {
        val noisy = ParsedLabel("ΓἨΦΥΜΤΑ", 350)
        val clean = ParsedLabel("ΓΚΟΥΝΤΑ", 350)
        assertEquals(clean, OcrSelection.choose(noisy, clean))
        assertEquals(noisy, OcrSelection.choose(noisy, clean.copy(priceCents = 590)))
        assertEquals(clean, OcrSelection.choose(noisy, clean.copy(priceCents = null)))
    }

    @Test fun acceptsTheNeuralResultWhenThereWasNoPrimaryPrice() {
        val neural = ParsedLabel("ΓΚΟΥΝΤΑ", 350)
        assertEquals(neural, OcrSelection.choose(ParsedLabel("", null), neural))
        assertEquals(neural, OcrSelection.choose(null, neural))
        assertEquals(ParsedLabel("Milk", null), OcrSelection.choose(ParsedLabel("Milk", null), ParsedLabel("", null)))
    }
}
