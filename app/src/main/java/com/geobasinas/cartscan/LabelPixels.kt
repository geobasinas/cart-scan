package com.geobasinas.cartscan

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

internal object LabelPixels {
    fun threshold(gray: IntArray, width: Int, height: Int): IntArray {
        val stride = width + 1
        val sums = IntArray(stride * (height + 1))
        for (y in 0 until height) {
            var row = 0
            for (x in 0 until width) {
                row += gray[y * width + x]
                sums[(y + 1) * stride + x + 1] = sums[y * stride + x + 1] + row
            }
        }

        val radius = (minOf(width, height) / 24).coerceIn(4, 48)
        return IntArray(gray.size) { index ->
            val x = index % width
            val y = index / width
            val left = (x - radius).coerceAtLeast(0)
            val right = (x + radius + 1).coerceAtMost(width)
            val top = (y - radius).coerceAtLeast(0)
            val bottom = (y + radius + 1).coerceAtMost(height)
            val sum = sums[bottom * stride + right] - sums[bottom * stride + left] -
                sums[top * stride + right] + sums[top * stride + left]
            val mean = sum / ((right - left) * (bottom - top))
            if (gray[index] < mean - maxOf(7, mean / 12)) 0 else 255
        }
    }

    fun deskewAngle(mask: IntArray, width: Int, height: Int): Float {
        val glyphs = glyphCenters(mask, width, height)
        val ink = if (glyphs.size >= 20) glyphs else mask.indices.filter { mask[it] == 0 }.toIntArray()
        if (ink.size < 20 || ink.size > mask.size / 2) return 0f
        val centerX = (width - 1) / 2.0
        val centerY = (height - 1) / 2.0
        val x = DoubleArray(ink.size) { ink[it] % width - centerX }
        val y = DoubleArray(ink.size) { ink[it] / width - centerY }
        val offset = ceil(hypot(width.toDouble(), height.toDouble()) / 2).toInt()
        val bins = IntArray(2 * offset + 1)
        fun score(angle: Float): Long {
            val sine = sin(angle * PI / 180)
            val cosine = cos(angle * PI / 180)
            bins.fill(0)
            for (i in ink.indices) bins[offset + (x[i] * sine + y[i] * cosine).roundToInt()]++
            return (1 until bins.lastIndex).sumOf { i ->
                bins[i].toLong() * (bins[i] + bins[i - 1] + bins[i + 1])
            }
        }

        val baseline = score(0f)
        var best = baseline
        var angle = 0f
        fun consider(candidate: Float) {
            if (abs(candidate) > 40f) return
            val value = score(candidate)
            if (value > best) {
                angle = candidate
                best = value
            }
        }
        for (coarse in -40..40 step 4) consider(coarse.toFloat())
        val coarse = angle
        for (step in -3..3) consider(coarse + step)
        val fine = angle
        for (step in -3..3) consider(fine + step * 0.25f)
        return if (best > baseline * 1.06 && abs(angle) >= 1f) angle else 0f
    }

    private fun glyphCenters(mask: IntArray, width: Int, height: Int): IntArray {
        val seen = BooleanArray(mask.size)
        val queue = IntArray(mask.size)
        val centers = ArrayList<Int>()
        val maxExtent = maxOf(8, maxOf(width, height) / 11)
        for (start in mask.indices) {
            if (seen[start] || mask[start] != 0) continue
            seen[start] = true
            queue[0] = start
            var size = 1
            var head = 0
            var left = width
            var right = 0
            var top = height
            var bottom = 0
            while (head < size) {
                val index = queue[head++]
                val x = index % width
                val y = index / width
                left = minOf(left, x)
                right = maxOf(right, x)
                top = minOf(top, y)
                bottom = maxOf(bottom, y)
                for (row in maxOf(0, y - 1)..minOf(height - 1, y + 1)) {
                    for (column in maxOf(0, x - 1)..minOf(width - 1, x + 1)) {
                        val adjacent = row * width + column
                        if (!seen[adjacent] && mask[adjacent] == 0) {
                            seen[adjacent] = true
                            queue[size++] = adjacent
                        }
                    }
                }
            }
            val w = right - left + 1
            val h = bottom - top + 1
            if (size >= 5 && minOf(w, h) >= 2 && maxOf(w, h) <= maxExtent && maxOf(w, h) <= 4 * minOf(w, h)) {
                centers += ((top + bottom) / 2) * width + (left + right) / 2
            }
        }
        return centers.toIntArray()
    }

    fun sharpen(gray: IntArray, width: Int, height: Int): IntArray {
        val result = gray.copyOf()
        for (y in 1 until height - 1) {
            for (x in 1 until width - 1) {
                val i = y * width + x
                val neighbors = (gray[i - 1] + gray[i + 1] + gray[i - width] + gray[i + width]) / 4
                result[i] = (gray[i] + (gray[i] - neighbors) / 2).coerceIn(0, 255)
            }
        }
        return result
    }
}
