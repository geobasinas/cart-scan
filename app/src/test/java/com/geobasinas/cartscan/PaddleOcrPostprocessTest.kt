package com.geobasinas.cartscan

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.FloatBuffer
import kotlin.math.abs

class PaddleOcrPostprocessTest {
    @Test fun ctcCollapsesRepeatsButKeepsARepeatSeparatedByBlank() {
        val dictionary = listOf("Α", "B", "3", ",", "€", " ")
        val tokens = intArrayOf(0, 1, 1, 0, 1, 2, 6, 3, 4, 3, 5, 5, 0)
        val classes = dictionary.size + 1
        val scores = FloatArray(tokens.size * classes) { i -> if (tokens[i / classes] == i % classes) 0.9f else 0.01f }
        assertEquals("ΑΑB 3,3€", PaddleOcrPostprocess.decode(FloatBuffer.wrap(scores), tokens.size, dictionary))
    }

    @Test fun ignoresBlankTextAndRestoresReadingOrderAcrossRows() {
        fun fragment(x: Float, y: Float, h: Float, text: String) =
            PaddleOcrPostprocess.Fragment(PaddleOcrPostprocess.Box(x, y, 20f, h), text)
        val text = PaddleOcrPostprocess.lines(listOf(
            fragment(90f, 47f, 10f, "3,50 €"),
            fragment(48f, 11f, 10f, "Milk"),
            fragment(8f, 20f, 6f, ""),
            fragment(10f, 49f, 14f, "ΑΞΙΑ"),
            fragment(10f, 14f, 9f, "ΓΑΛΑ"),
        ))
        assertEquals("ΓΑΛΑ Milk\nΑΞΙΑ 3,50 €", text)
    }

    @Test fun findsATiltedComponentWithoutPromotingLowProbabilityNoise() {
        val width = 64
        val height = 40
        val mask = FloatArray(width * height)
        for (x in 10..45) for (dy in 0..3) mask[(5 + x / 3 + dy) * width + x] = 0.9f
        for (x in 0..15) for (y in 31..37) mask[y * width + x] = 0.35f
        val box = PaddleOcrPostprocess.boxes(FloatBuffer.wrap(mask), width, height).single()
        assertTrue(box.width > box.height * 4)
        assertTrue(abs(box.angle - 0.32f) < 0.1f)
    }

    @Test fun blankScoresAndMasksReturnNoTextOrBoxes() {
        assertEquals("", PaddleOcrPostprocess.decode(FloatBuffer.wrap(floatArrayOf(1f, 0f)), 1, listOf("A")))
        assertEquals(emptyList<PaddleOcrPostprocess.Box>(), PaddleOcrPostprocess.boxes(FloatBuffer.allocate(16), 4, 4))
        assertEquals("", PaddleOcrPostprocess.lines(emptyList()))
    }

    @Test(expected = IllegalArgumentException::class)
    fun refusesScoresThatDoNotMatchTheDictionary() {
        PaddleOcrPostprocess.decode(FloatBuffer.wrap(floatArrayOf(0.1f, 0.8f)), 1, listOf("Α", "B"))
    }
}
