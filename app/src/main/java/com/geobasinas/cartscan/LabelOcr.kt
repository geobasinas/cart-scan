package com.geobasinas.cartscan

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import androidx.camera.core.ImageProxy
import com.googlecode.tesseract.android.TessBaseAPI
import java.io.File

internal const val TARGET_WIDTH = 0.86f
internal const val TARGET_HEIGHT = 0.32f

internal object LabelOcr {
    fun recognize(context: Context, bitmap: Bitmap): ParsedLabel {
        prepareModels(context)
        val tess = TessBaseAPI()
        try {
            check(tess.init(context.filesDir.absolutePath, "ell+eng", TessBaseAPI.OEM_LSTM_ONLY)) {
                "Could not initialize OCR"
            }
            tess.setPageSegMode(TessBaseAPI.PageSegMode.PSM_SPARSE_TEXT)
            tess.setImage(bitmap)
            return LabelParser.parse(tess.getUTF8Text().orEmpty())
        } finally {
            tess.recycle()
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
            val result = Bitmap.createBitmap(targetWidth, targetHeight, Bitmap.Config.ARGB_8888)
            val contrast = 1.25f
            val offset = 128f * (1f - contrast)
            val matrix = ColorMatrix().apply {
                setSaturation(0f)
                postConcat(ColorMatrix(floatArrayOf(
                    contrast, 0f, 0f, 0f, offset,
                    0f, contrast, 0f, 0f, offset,
                    0f, 0f, contrast, 0f, offset,
                    0f, 0f, 0f, 1f, 0f,
                )))
            }
            val paint = Paint().apply { colorFilter = ColorMatrixColorFilter(matrix) }
            Canvas(result).drawBitmap(visible, (targetWidth - visible.width) / 2f, (targetHeight - visible.height) / 2f, paint)
            return result
        } finally {
            if (visible !== raw) visible.recycle()
        }
    } finally {
        raw.recycle()
    }
}
