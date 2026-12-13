package com.geobasinas.cartscan

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import androidx.camera.core.ImageProxy
import androidx.core.graphics.createBitmap
import com.googlecode.tesseract.android.TessBaseAPI
import java.io.File
import kotlin.math.ceil
import kotlin.math.roundToInt

internal const val TARGET_WIDTH = 0.86f
internal const val TARGET_HEIGHT = 0.32f

internal object LabelOcr {
    fun recognize(context: Context, bitmap: Bitmap): LabelReading {
        val transcripts = mutableListOf<String>()
        return LabelReading(recognizeLocal(context, bitmap, transcripts), transcripts)
    }

    private fun recognizeLocal(context: Context, bitmap: Bitmap, transcripts: MutableList<String>): ParsedLabel {
        val prepared = deskew(bitmap)
        try {
            val tesseract = runCatching { recognizeTesseract(context, prepared, transcripts) }
            val primary = tesseract.getOrNull()
            if (primary != null && OcrSelection.isComplete(primary)) return primary
            val neural = try {
                val parsed = LabelParser.parse(PaddleOcrEngine.readText(context, prepared).also(transcripts::add))
                if (primary?.priceCents != null && parsed.priceCents != null && parsed.priceCents != primary.priceCents) {
                    val neutral = Bitmap.createBitmap(
                        grayscale(prepared, neutralInk = true).apply {
                            for (i in indices) this[i] = Color.rgb(this[i], this[i], this[i])
                        },
                        prepared.width, prepared.height, Bitmap.Config.ARGB_8888,
                    )
                    try {
                        LabelParser.parse(PaddleOcrEngine.readText(context, neutral).also(transcripts::add))
                    } finally {
                        neutral.recycle()
                    }
                } else parsed
            } catch (_: Exception) {
                return tesseract.getOrThrow()
            } catch (_: LinkageError) {
                return tesseract.getOrThrow()
            }
            return OcrSelection.choose(primary, neural)
        } finally {
            if (prepared !== bitmap) prepared.recycle()
        }
    }

    private fun recognizeTesseract(context: Context, prepared: Bitmap, transcripts: MutableList<String>): ParsedLabel {
        prepareModels(context)
        val tess = TessBaseAPI()
        try {
            check(tess.init(context.filesDir.absolutePath, "ell+eng", TessBaseAPI.OEM_LSTM_ONLY)) {
                "Could not initialize OCR"
            }
            val gray = LabelPixels.sharpen(grayscale(prepared), prepared.width, prepared.height)
            val primary = read(tess, prepared, LabelPixels.threshold(gray, prepared.width, prepared.height),
                TessBaseAPI.PageSegMode.PSM_AUTO, transcripts)
            if (primary.priceCents != null && primary.name.isNotBlank()) return primary

            val contrast = IntArray(gray.size) { i -> ((gray[i] - 128) * 5 / 4 + 128).coerceIn(0, 255) }
            val fallback = read(tess, prepared, contrast, TessBaseAPI.PageSegMode.PSM_SPARSE_TEXT, transcripts)
            if (fallback.priceCents != null && fallback.name.isNotBlank()) return fallback

            if (primary.priceCents == null && fallback.priceCents == null) {
                val amount = readPriceRegion(tess, prepared, transcripts)
                if (amount != null) {
                    val upper = readNameRegion(tess, prepared, transcripts)
                    return ParsedLabel(upper.ifBlank { primary.name.ifBlank { fallback.name } }, amount)
                }
            }
            return when {
                primary.priceCents != null -> primary
                fallback.priceCents != null -> fallback
                primary.name.isNotBlank() -> primary
                else -> fallback
            }
        } finally {
            tess.recycle()
        }
    }

    private fun read(
        tess: TessBaseAPI, source: Bitmap, gray: IntArray, pageMode: Int, transcripts: MutableList<String>,
    ): ParsedLabel {
        val pixels = IntArray(gray.size) { Color.rgb(gray[it], gray[it], gray[it]) }
        val bitmap = Bitmap.createBitmap(pixels, source.width, source.height, Bitmap.Config.ARGB_8888)
        try {
            tess.setPageSegMode(pageMode)
            tess.setImage(bitmap)
            return LabelParser.parse(tess.getUTF8Text().orEmpty().also(transcripts::add))
        } finally {
            bitmap.recycle()
        }
    }

    private fun readPriceRegion(tess: TessBaseAPI, prepared: Bitmap, transcripts: MutableList<String>): Int? {
        val left = prepared.width / 3
        val top = prepared.height * 11 / 20
        val region = crop(prepared, left, top, prepared.width * 8 / 15, prepared.height / 5)
        try {
            val neutral = grayscale(region, neutralInk = true)
            val sparse = read(tess, region, neutral, TessBaseAPI.PageSegMode.PSM_SPARSE_TEXT, transcripts)
            if (sparse.priceCents != null) return sparse.priceCents

            val fullMask = LabelPixels.threshold(grayscale(prepared, neutralInk = true), prepared.width, prepared.height)
            val mask = IntArray(region.width * region.height)
            for (y in 0 until region.height) {
                val start = (top + y) * prepared.width + left
                fullMask.copyInto(mask, y * region.width, start, start + region.width)
            }
            return read(tess, region, mask, TessBaseAPI.PageSegMode.PSM_SINGLE_BLOCK, transcripts).priceCents
        } finally {
            region.recycle()
        }
    }

    private fun readNameRegion(tess: TessBaseAPI, prepared: Bitmap, transcripts: MutableList<String>): String {
        val region = crop(prepared, prepared.width / 6, prepared.height / 4, prepared.width * 7 / 10, prepared.height / 4)
        try {
            return read(tess, region, grayscale(region, neutralInk = true), TessBaseAPI.PageSegMode.PSM_SINGLE_BLOCK, transcripts).name
        } finally {
            region.recycle()
        }
    }

    private fun crop(bitmap: Bitmap, x: Int, y: Int, width: Int, height: Int): Bitmap {
        val w = width.coerceIn(1, bitmap.width - x)
        val h = height.coerceIn(1, bitmap.height - y)
        val region = Bitmap.createBitmap(bitmap, x, y, w, h)
        return if (region === bitmap) bitmap.copy(Bitmap.Config.ARGB_8888, false) else region
    }

    private fun grayscale(bitmap: Bitmap, neutralInk: Boolean = false): IntArray {
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        for (i in pixels.indices) {
            val red = Color.red(pixels[i])
            val green = Color.green(pixels[i])
            val blue = Color.blue(pixels[i])
            val luminance = (red * 3 + green * 6 + blue) / 10
            val darkest = minOf(red, green, blue)
            pixels[i] = if (neutralInk) {
                (luminance + 3 * (maxOf(red, green, blue) - darkest)).coerceAtMost(255)
            } else {
                (luminance + darkest) / 2
            }
        }
        return pixels
    }

    private fun resized(bitmap: Bitmap, factor: Float): Bitmap = Bitmap.createScaledBitmap(
        bitmap,
        (bitmap.width * factor).roundToInt().coerceAtLeast(1),
        (bitmap.height * factor).roundToInt().coerceAtLeast(1),
        true,
    )

    private fun deskew(bitmap: Bitmap): Bitmap {
        val longest = maxOf(bitmap.width, bitmap.height)
        val small = resized(bitmap, minOf(1f, 384f / longest))
        val angle = try {
            LabelPixels.deskewAngle(
                LabelPixels.threshold(grayscale(small), small.width, small.height), small.width, small.height,
            )
        } finally {
            if (small !== bitmap) small.recycle()
        }
        val scale = (1500f / longest).coerceIn(0f, 2f).let { if (it in 1f..1.25f) 1f else it }
        val scaled = resized(bitmap, scale)
        if (angle == 0f) return scaled

        try {
            val rotate = Matrix().apply { setRotate(angle) }
            val bounds = RectF(0f, 0f, scaled.width.toFloat(), scaled.height.toFloat())
            rotate.mapRect(bounds)
            rotate.postTranslate(-bounds.left, -bounds.top)
            return createBitmap(ceil(bounds.width()).toInt(), ceil(bounds.height()).toInt()).apply {
                val canvas = Canvas(this)
                canvas.drawColor(Color.WHITE)
                canvas.drawBitmap(scaled, rotate, Paint(Paint.FILTER_BITMAP_FLAG))
            }
        } finally {
            if (scaled !== bitmap) scaled.recycle()
        }
    }

    @Synchronized
    private fun prepareModels(context: Context) {
        val folder = File(context.filesDir, "tessdata")
        check(folder.isDirectory || folder.mkdirs())
        for (language in listOf("ell", "eng")) {
            val asset = "$language.traineddata"
            val target = File(folder, asset)
            if (target.isFile && target.length() > 0) continue
            val temporary = File(folder, "$asset.tmp")
            try {
                context.assets.open("tessdata/$asset").use { input ->
                    temporary.outputStream().use { output -> input.copyTo(output) }
                }
                check(temporary.renameTo(target))
            } finally {
                temporary.delete()
            }
        }
    }
}

internal fun ImageProxy.scanBitmap(): Bitmap {
    val raw = toBitmap()
    try {
        val crop = cropRect
        val width = crop.width().coerceIn(1, raw.width)
        val height = crop.height().coerceIn(1, raw.height)
        val visible = Bitmap.createBitmap(
            raw,
            crop.left.coerceIn(0, raw.width - width),
            crop.top.coerceIn(0, raw.height - height),
            width,
            height,
            Matrix().apply { postRotate(imageInfo.rotationDegrees.toFloat()) },
            true,
        )
        try {
            val targetWidth = (visible.width * TARGET_WIDTH).toInt().coerceAtLeast(1)
            val targetHeight = (visible.height * TARGET_HEIGHT).toInt().coerceAtLeast(1)
            val result = createBitmap(targetWidth, targetHeight)
            Canvas(result).drawBitmap(visible, (targetWidth - visible.width) / 2f, (targetHeight - visible.height) / 2f, null)
            return result
        } finally {
            if (visible !== raw) visible.recycle()
        }
    } finally {
        raw.recycle()
    }
}
