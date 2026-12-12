package com.geobasinas.cartscan

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtLoggingLevel
import ai.onnxruntime.OrtSession
import ai.onnxruntime.TensorInfo
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import androidx.core.graphics.createBitmap
import androidx.core.graphics.scale
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.roundToInt

internal object PaddleOcrEngine {
    private const val ASSETS = "paddleocr"
    private const val DETECTION_LIMIT = 960
    private const val REC_HEIGHT = 48
    private val detectionMean = floatArrayOf(0.485f, 0.456f, 0.406f)
    private val detectionStd = floatArrayOf(0.229f, 0.224f, 0.225f)
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val environment by lazy { OrtEnvironment.getEnvironment() }
    private var loaded: Models? = null

    fun readText(context: Context, bitmap: Bitmap): String {
        val models = models(context)
        val scale = minOf(1f, DETECTION_LIMIT.toFloat() / maxOf(bitmap.width, bitmap.height))
        val inputW = multipleOf32(bitmap.width * scale)
        val inputH = multipleOf32(bitmap.height * scale)
        val resized = bitmap.scale(inputW, inputH)
        val boxes = try {
            run(models.det, resized, inputW, detection = true) { output, info ->
                val shape = info.shape
                check(shape.size == 4 && shape[0] == 1L && shape[1] == 1L)
                val width = shape[3].toInt()
                val height = shape[2].toInt()
                val sx = bitmap.width.toFloat() / width
                val sy = bitmap.height.toFloat() / height
                PaddleOcrPostprocess.boxes(output.floatBuffer, width, height).map { box ->
                    val text = recognize(models, bitmap, box.corners(sx, sy))
                    PaddleOcrPostprocess.Fragment(box, text)
                }
            }
        } finally {
            if (resized !== bitmap) resized.recycle()
        }
        return PaddleOcrPostprocess.lines(boxes)
    }

    private fun recognize(models: Models, bitmap: Bitmap, source: FloatArray): String {
        val width = hypot(source[2] - source[0], source[3] - source[1])
        val height = hypot(source[6] - source[0], source[7] - source[1])
        val contentW = ceil(REC_HEIGHT * width / height).toInt().coerceIn(8, 1024)
        val inputW = maxOf(320, (contentW + 31) / 32 * 32)
        val dest = floatArrayOf(0f, 0f, contentW.toFloat(), 0f, contentW.toFloat(), REC_HEIGHT.toFloat(), 0f, REC_HEIGHT.toFloat())
        val matrix = Matrix()
        if (!matrix.setPolyToPoly(source, 0, dest, 0, 4)) return ""
        val crop = createBitmap(contentW, REC_HEIGHT)
        try {
            Canvas(crop).apply {
                drawColor(Color.WHITE)
                drawBitmap(bitmap, matrix, paint)
            }
            return run(models.rec, crop, inputW, detection = false) { output, info ->
                val shape = info.shape
                check(shape.size == 3 && shape[0] == 1L && shape[2] == models.dictionary.size + 1L)
                PaddleOcrPostprocess.decode(output.floatBuffer, shape[1].toInt(), models.dictionary)
            }
        } finally {
            crop.recycle()
        }
    }

    private inline fun <T> run(
        session: OrtSession,
        bitmap: Bitmap,
        inputW: Int,
        detection: Boolean,
        read: (OnnxTensor, TensorInfo) -> T,
    ): T {
        val inputH = bitmap.height
        val size = inputW * inputH
        val pixels = IntArray(bitmap.width * inputH)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, inputH)
        val tensor = ByteBuffer.allocateDirect(3 * size * Float.SIZE_BYTES).order(ByteOrder.nativeOrder()).asFloatBuffer()
        for (channel in 0..2) {
            val shift = channel * 8
            for (row in 0 until inputH) {
                for (column in 0 until bitmap.width) {
                    val color = pixels[row * bitmap.width + column] shr shift and 255
                    val value = if (detection) {
                        (color / 255f - detectionMean[channel]) / detectionStd[channel]
                    } else {
                        color / 127.5f - 1f
                    }
                    tensor.put(channel * size + row * inputW + column, value)
                }
            }
        }
        val shape = longArrayOf(1, 3, inputH.toLong(), inputW.toLong())
        OnnxTensor.createTensor(environment, tensor, shape).use { input ->
            session.run(mapOf(session.inputNames.single() to input)).use { output ->
                val result = output[0] as OnnxTensor
                return read(result, result.info)
            }
        }
    }

    @Synchronized
    private fun models(context: Context): Models {
        loaded?.let { return it }
        val assets = context.assets
        val dictionary = assets.open("$ASSETS/el_dict.txt").bufferedReader().use { it.readLines() } + " "
        return OrtSession.SessionOptions().use { options ->
            options.setIntraOpNumThreads(2)
            options.setInterOpNumThreads(1)
            options.setSessionLogLevel(OrtLoggingLevel.ORT_LOGGING_LEVEL_ERROR)
            val det = environment.createSession(assets.open("$ASSETS/det.onnx").use { it.readBytes() }, options)
            try {
                val rec = environment.createSession(assets.open("$ASSETS/rec.onnx").use { it.readBytes() }, options)
                Models(det, rec, dictionary).also { loaded = it }
            } catch (error: Exception) {
                det.close()
                throw error
            }
        }
    }

    private fun multipleOf32(size: Float): Int = (size / 32).roundToInt().coerceAtLeast(1) * 32

    private data class Models(val det: OrtSession, val rec: OrtSession, val dictionary: List<String>)
}
