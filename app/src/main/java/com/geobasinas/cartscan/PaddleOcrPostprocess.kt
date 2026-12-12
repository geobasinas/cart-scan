package com.geobasinas.cartscan

import java.nio.FloatBuffer
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

internal object PaddleOcrPostprocess {
    data class Box(
        val centerX: Float,
        val centerY: Float,
        val width: Float,
        val height: Float,
        val angle: Float = 0f,
    ) {
        fun corners(scaleX: Float, scaleY: Float): FloatArray {
            val cosine = cos(angle)
            val sine = sin(angle)
            val dx = width / 2
            val dy = height / 2
            val offsets = floatArrayOf(-dx, -dy, dx, -dy, dx, dy, -dx, dy)
            return FloatArray(8) { i ->
                val x = offsets[i / 2 * 2]
                val y = offsets[i / 2 * 2 + 1]
                if (i % 2 == 0) (centerX + x * cosine - y * sine) * scaleX
                else (centerY + x * sine + y * cosine) * scaleY
            }
        }
    }

    data class Fragment(val box: Box, val text: String)

    fun decode(scores: FloatBuffer, steps: Int, dictionary: List<String>): String {
        val classes = dictionary.size + 1
        require(steps >= 0 && scores.remaining().toLong() == steps.toLong() * classes)
        val start = scores.position()
        return buildString {
            var previous = 0
            repeat(steps) { step ->
                val offset = start + step * classes
                var best = 0
                for (index in 1 until classes) {
                    if (scores[offset + index] > scores[offset + best]) best = index
                }
                if (best != 0 && best != previous) append(dictionary[best - 1])
                previous = best
            }
        }.trim()
    }

    fun lines(fragments: List<Fragment>): String {
        val rows = mutableListOf<MutableList<Fragment>>()
        for (fragment in fragments.filter { it.text.isNotBlank() }.sortedBy { it.box.centerY }) {
            val row = rows.filter { line ->
                line.any {
                    abs(it.box.centerY - fragment.box.centerY) <= minOf(it.box.height, fragment.box.height) * 0.55f
                }
            }.minByOrNull { line -> abs(line.map { it.box.centerY }.average() - fragment.box.centerY) }
            if (row != null) row.add(fragment) else rows.add(mutableListOf(fragment))
        }
        return rows.joinToString("\n") { row -> row.sortedBy { it.box.centerX }.joinToString(" ") { it.text } }
    }

    fun boxes(probabilities: FloatBuffer, width: Int, height: Int): List<Box> {
        require(width > 0 && height > 0 && probabilities.remaining().toLong() == width.toLong() * height)
        val start = probabilities.position()
        val size = width * height
        val visited = BooleanArray(size)
        val queue = IntArray(size)
        val candidates = mutableListOf<Pair<Box, Float>>()
        for (seed in 0 until size) {
            if (visited[seed] || probabilities[start + seed] < 0.3f) continue
            visited[seed] = true
            queue[0] = seed
            var head = 0
            var tail = 1
            var score = 0.0
            var sumX = 0.0
            var sumY = 0.0
            var sumXX = 0.0
            var sumYY = 0.0
            var sumXY = 0.0
            while (head < tail) {
                val pixel = queue[head++]
                val x = pixel % width
                val y = pixel / width
                score += probabilities[start + pixel]
                sumX += x
                sumY += y
                sumXX += x.toDouble() * x
                sumYY += y.toDouble() * y
                sumXY += x.toDouble() * y
                for (row in maxOf(0, y - 1)..minOf(height - 1, y + 1)) {
                    for (column in maxOf(0, x - 1)..minOf(width - 1, x + 1)) {
                        val next = row * width + column
                        if (!visited[next] && probabilities[start + next] >= 0.3f) {
                            visited[next] = true
                            queue[tail++] = next
                        }
                    }
                }
            }
            if (tail < 12 || score / tail < 0.55) continue
            val meanX = sumX / tail
            val meanY = sumY / tail
            val covXY = sumXY / tail - meanX * meanY
            val covXX = sumXX / tail - meanX * meanX
            val covYY = sumYY / tail - meanY * meanY
            val orientation = atan2(2 * covXY, covXX - covYY) / 2
            val angle = if (abs(orientation) <= PI / 4) orientation else 0.0
            val cosine = cos(angle)
            val sine = sin(angle)
            var left = Double.POSITIVE_INFINITY
            var top = Double.POSITIVE_INFINITY
            var right = Double.NEGATIVE_INFINITY
            var bottom = Double.NEGATIVE_INFINITY
            for (i in 0 until tail) {
                val x = queue[i] % width
                val y = queue[i] / width
                val u = x * cosine + y * sine
                val v = y * cosine - x * sine
                left = minOf(left, u)
                right = maxOf(right, u)
                top = minOf(top, v)
                bottom = maxOf(bottom, v)
            }
            val w = right - left + 1
            val h = bottom - top + 1
            if (w < 4 || h < 3 || h > w * 2) continue
            val centerU = (left + right) / 2
            val centerV = (top + bottom) / 2
            val padding = 1.5 * w * h / (2 * (w + h))
            val box = Box(
                (centerU * cosine - centerV * sine).toFloat(),
                (centerU * sine + centerV * cosine).toFloat(),
                (w + 2 * padding).toFloat(),
                (h + 2 * padding).toFloat(),
                angle.toFloat(),
            )
            candidates.add(box to (score / tail).toFloat())
        }
        return candidates.sortedByDescending { it.second }.take(48).map { it.first }
    }
}
