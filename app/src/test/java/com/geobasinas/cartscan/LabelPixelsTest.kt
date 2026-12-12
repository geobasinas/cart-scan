package com.geobasinas.cartscan

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Test

class LabelPixelsTest {
    @Test fun levelsPaperAcrossAUnevenlyLitLabelWithoutRemovingText() {
        val width = 120
        val height = 60
        val gray = IntArray(width * height) { index ->
            val x = index % width
            val y = index / width
            80 + x - if (y in 28..30 && x in 10..110) 34 else 0
        }
        val mask = LabelPixels.threshold(gray, width, height)
        for (x in listOf(20, 60, 100)) {
            assertEquals(0, mask[29 * width + x])
            assertEquals(255, mask[31 * width + x])
        }
    }

    @Test fun findsBothTiltsAndLeavesStraightTextUnchanged() {
        for (angle in listOf(-38, -20, 0, 22, 38)) {
            val mask = textAtAngle(angle)
            assertEquals(-angle.toDouble(), LabelPixels.deskewAngle(mask, 200, 200).toDouble(), 1.5)
        }
    }

    @Test fun leavesBlankAndTinyCapturesUnrotated() {
        assertEquals(0f, LabelPixels.deskewAngle(IntArray(100) { 255 }, 10, 10))
        assertEquals(255, LabelPixels.threshold(intArrayOf(42), 1, 1).single())
    }

    @Test fun sharpensDarkStrokesWithoutChangingTheBackgroundOrExceedingBounds() {
        val gray = intArrayOf(220, 220, 220, 220, 30, 220, 220, 220, 220)
        val sharpened = LabelPixels.sharpen(gray, 3, 3)
        assertEquals(0, sharpened[4])
        assertEquals(220, sharpened[0])
    }

    private fun textAtAngle(angle: Int): IntArray {
        val mask = IntArray(200 * 200) { 255 }
        val cosine = cos(angle * PI / 180)
        val sine = sin(angle * PI / 180)
        for (line in -40..40 step 16) {
            for (dy in 0..2) {
                for (x in -70..70) {
                    if ((x + 70) % 9 > 5) continue
                    val y = line + dy
                    val column = 100 + (x * cosine - y * sine).roundToInt()
                    val row = 100 + (x * sine + y * cosine).roundToInt()
                    mask[row * 200 + column] = 0
                }
            }
        }
        return mask
    }
}
