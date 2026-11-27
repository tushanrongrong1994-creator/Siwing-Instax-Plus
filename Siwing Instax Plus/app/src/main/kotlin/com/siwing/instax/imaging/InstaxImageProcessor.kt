package com.siwing.instax.imaging

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import androidx.exifinterface.media.ExifInterface
import com.siwing.instax.data.InstaxFormat
import java.io.ByteArrayInputStream
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.random.Random

data class InstaxCardGeometry(
    val format: InstaxFormat,
    val processWidth: Int,
    val processHeight: Int,
    val imageWidth: Int,
    val imageHeight: Int,
    val cardWidth: Int,
    val cardHeight: Int,
    val frameLeft: Int,
    val frameTop: Int
) {
    val photoAspect: Float get() = imageWidth.toFloat() / imageHeight.toFloat()
    val cardAspect: Float get() = cardWidth.toFloat() / cardHeight.toFloat()

    companion object {
        // Instax Mini: 54x86mm card, 46x62mm (3:4) ~2.02 MP photo area
        val MINI = InstaxCardGeometry(
            format = InstaxFormat.MINI,
            processWidth = 1230,
            processHeight = 1640,
            imageWidth = 1230,
            imageHeight = 1640,
            cardWidth = 1450,
            cardHeight = 2310,
            frameLeft = 110,
            frameTop = 115
        )

        // Instax SQUARE: 72x86mm card, 62x62mm (1:1) ~2.02 MP square photo area
        val SQUARE = InstaxCardGeometry(
            format = InstaxFormat.SQUARE,
            processWidth = 1420,
            processHeight = 1420,
            imageWidth = 1420,
            imageHeight = 1420,
            cardWidth = 1650,
            cardHeight = 1970,
            frameLeft = 115,
            frameTop = 115
        )

        // Instax Wide: 108x86mm card, 99x62mm (16:10) ~2.01 MP wide photo area
        val WIDE = InstaxCardGeometry(
            format = InstaxFormat.WIDE,
            processWidth = 1792,
            processHeight = 1120,
            imageWidth = 1792,
            imageHeight = 1120,
            cardWidth = 1956,
            cardHeight = 1558,
            frameLeft = 82,
            frameTop = 100
        )

        fun forFormat(format: InstaxFormat): InstaxCardGeometry = when (format) {
            InstaxFormat.MINI -> MINI
            InstaxFormat.SQUARE -> SQUARE
            InstaxFormat.WIDE -> WIDE
        }

        fun forBitmapSize(width: Int, height: Int): InstaxCardGeometry {
            val aspect = width.toFloat() / height.coerceAtLeast(1).toFloat()
            return when {
                aspect > 1.05f -> WIDE
                aspect > 0.73f -> SQUARE
                else -> MINI
            }
        }
    }
}

/**
 * Transforms a native camera JPEG directly into a ~2 MP Fujifilm Instax Mini / SQUARE / Wide print:
 * 1. Decodes native JPEG with enough native sensor pixels for 2 MP output even after 35mm crop
 * 2. Applies EXIF / sensor orientation
 * 3. Center-crops to 3:4 (Mini), 1:1 (SQUARE), or 16:10 (Wide) & focal crop factor
 * 4. Downsamples directly to clean ~2.0 MP processing geometry (1230x1640, 1420x1420, 1792x1120)
 * 5. Runs calibrated cool-toned Fujifilm Instax Plus LUT + fine 3D tactile grain
 * 6. Composites into realistic slightly cool, matte dimmed white Instax border paper
 */
object InstaxImageProcessor {
    private val miniPaperTemplate: Bitmap by lazy { createPaperTemplateBitmap(InstaxCardGeometry.MINI) }
    private val squarePaperTemplate: Bitmap by lazy { createPaperTemplateBitmap(InstaxCardGeometry.SQUARE) }
    private val widePaperTemplate: Bitmap by lazy { createPaperTemplateBitmap(InstaxCardGeometry.WIDE) }

    fun processJpegToInstaxCard(
        jpegBytes: ByteArray,
        rotationDegrees: Int,
        cropFactor: Float,
        flashUsed: Boolean,
        filmFormat: InstaxFormat = InstaxFormat.MINI
    ): Bitmap {
        val geometry = InstaxCardGeometry.forFormat(filmFormat)
        val oriented = decodeAndOrientSafely(jpegBytes, rotationDegrees)
        val processedCanvasBitmap = try {
            cropAndDownsample(oriented, cropFactor, geometry)
        } finally {
            if (!oriented.isRecycled) oriented.recycle()
        }

        val pixels = IntArray(geometry.processWidth * geometry.processHeight)
        processedCanvasBitmap.getPixels(
            pixels,
            0,
            geometry.processWidth,
            0,
            0,
            geometry.processWidth,
            geometry.processHeight
        )
        processedCanvasBitmap.recycle()

        InstaxColorLut.processPixels(
            pixels = pixels,
            width = geometry.processWidth,
            height = geometry.processHeight,
            flashUsed = flashUsed
        )

        val processedPhoto = Bitmap.createBitmap(
            pixels,
            geometry.processWidth,
            geometry.processHeight,
            Bitmap.Config.ARGB_8888
        )

        return try {
            compositeIntoInstaxPaper(processedPhoto, geometry)
        } finally {
            if (!processedPhoto.isRecycled) processedPhoto.recycle()
        }
    }

    private fun decodeAndOrientSafely(jpegBytes: ByteArray, cameraXRotationDegrees: Int): Bitmap {
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(jpegBytes, 0, jpegBytes.size, boundsOpts)

        val minRawDim = min(boundsOpts.outWidth, boundsOpts.outHeight).coerceAtLeast(1)
        var sampleSize = 1
        while (minRawDim / (sampleSize * 2) >= 2000) {
            sampleSize *= 2
        }

        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = BitmapFactory.decodeByteArray(jpegBytes, 0, jpegBytes.size, decodeOpts)
            ?: throw IllegalStateException("Failed to decode camera JPEG")

        val exif = runCatching {
            ExifInterface(ByteArrayInputStream(jpegBytes))
        }.getOrNull()

        val effectiveRotation = if (cameraXRotationDegrees != 0) {
            cameraXRotationDegrees
        } else {
            exif?.rotationDegrees ?: 0
        }
        val flipHorizontal = exif?.isFlipped == true

        if (effectiveRotation == 0 && !flipHorizontal) {
            return decoded
        }

        val matrix = Matrix().apply {
            if (flipHorizontal) postScale(-1f, 1f)
            if (effectiveRotation != 0) postRotate(effectiveRotation.toFloat())
        }
        val rotated = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
        if (rotated !== decoded) {
            decoded.recycle()
        }
        return rotated
    }

    private fun cropAndDownsample(
        source: Bitmap,
        cropFactor: Float,
        geometry: InstaxCardGeometry
    ): Bitmap {
        val srcW = source.width
        val srcH = source.height
        val targetAspect = geometry.photoAspect
        val srcAspect = srcW.toFloat() / srcH.toFloat()

        var aspectW = srcW
        var aspectH = srcH
        if (srcAspect > targetAspect) {
            aspectW = (srcH * targetAspect).roundToInt().coerceIn(1, srcW)
        } else {
            aspectH = (srcW / targetAspect).roundToInt().coerceIn(1, srcH)
        }

        val safeCropFactor = cropFactor.coerceIn(0.35f, 1.0f)
        val cropW = (aspectW * safeCropFactor).roundToInt().coerceIn(1, srcW)
        val cropH = (aspectH * safeCropFactor).roundToInt().coerceIn(1, srcH)
        val left = ((srcW - cropW) / 2).coerceIn(0, srcW - cropW)
        val top = ((srcH - cropH) / 2).coerceIn(0, srcH - cropH)

        val outBitmap = Bitmap.createBitmap(
            geometry.processWidth,
            geometry.processHeight,
            Bitmap.Config.ARGB_8888
        )
        val canvas = Canvas(outBitmap)
        val srcRect = Rect(left, top, left + cropW, top + cropH)
        val dstRect = Rect(0, 0, geometry.processWidth, geometry.processHeight)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        canvas.drawBitmap(source, srcRect, dstRect, paint)
        return outBitmap
    }

    private fun compositeIntoInstaxPaper(photo: Bitmap, geometry: InstaxCardGeometry): Bitmap {
        val template = when (geometry.format) {
            InstaxFormat.MINI -> miniPaperTemplate
            InstaxFormat.SQUARE -> squarePaperTemplate
            InstaxFormat.WIDE -> widePaperTemplate
        }
        val card = template.copy(Bitmap.Config.ARGB_8888, true)
        val canvas = Canvas(card)

        val srcRect = Rect(0, 0, photo.width, photo.height)
        val dstRect = Rect(
            geometry.frameLeft,
            geometry.frameTop,
            geometry.frameLeft + geometry.imageWidth,
            geometry.frameTop + geometry.imageHeight
        )
        val drawPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        canvas.drawBitmap(photo, srcRect, dstRect, drawPaint)

        val right = (geometry.frameLeft + geometry.imageWidth).toFloat()
        val bottom = (geometry.frameTop + geometry.imageHeight).toFloat()
        val left = geometry.frameLeft.toFloat()
        val top = geometry.frameTop.toFloat()

        val shadowPaint = Paint().apply {
            style = Paint.Style.STROKE
            isAntiAlias = false
        }

        // Cool subtle recessed window depth around print cut-out
        shadowPaint.color = Color.argb(68, 28, 34, 42)
        shadowPaint.strokeWidth = 3f
        canvas.drawLine(left, top + 1f, right, top + 1f, shadowPaint)
        canvas.drawLine(left + 1f, top, left + 1f, bottom, shadowPaint)

        shadowPaint.color = Color.argb(24, 28, 34, 42)
        shadowPaint.strokeWidth = 6f
        canvas.drawLine(left + 2f, top + 3f, right - 2f, top + 3f, shadowPaint)
        canvas.drawLine(left + 3f, top + 2f, left + 3f, bottom - 2f, shadowPaint)

        shadowPaint.color = Color.argb(80, 240, 243, 248)
        shadowPaint.strokeWidth = 2f
        canvas.drawLine(left, bottom + 1f, right, bottom + 1f, shadowPaint)
        canvas.drawLine(right + 1f, top, right + 1f, bottom, shadowPaint)

        return card
    }

    /**
     * Generates realistic Fujifilm Instax white border stock:
     * Slightly cool and subtly dimmer matte porcelain off-white (#E5E8ED) rather than harsh warm #FFFFFF,
     * with delicate fine cotton-resin paper grain.
     */
    private fun createPaperTemplateBitmap(geometry: InstaxCardGeometry): Bitmap {
        val w = geometry.cardWidth
        val h = geometry.cardHeight
        val pixels = IntArray(w * h)
        val seed = when (geometry.format) {
            InstaxFormat.MINI -> 19981110
            InstaxFormat.SQUARE -> 20170519
            InstaxFormat.WIDE -> 20140915
        }
        val rng = Random(seed)

        val baseR = 229
        val baseG = 232
        val baseB = 237

        for (y in 0 until h) {
            val rowOffset = y * w
            for (x in 0 until w) {
                val insidePhoto =
                    x >= geometry.frameLeft && x < geometry.frameLeft + geometry.imageWidth &&
                        y >= geometry.frameTop && y < geometry.frameTop + geometry.imageHeight
                if (insidePhoto) {
                    pixels[rowOffset + x] = Color.BLACK
                    continue
                }

                val edgeDist = min(min(x, w - 1 - x), min(y, h - 1 - y))
                val edgeShade = if (edgeDist < 6) -(6 - edgeDist) * 2 else 0
                val fiber = rng.nextInt(-2, 3)

                val r = (baseR + fiber + edgeShade).coerceIn(205, 244)
                val g = (baseG + fiber + edgeShade).coerceIn(208, 246)
                val b = (baseB + fiber + edgeShade).coerceIn(212, 250)

                pixels[rowOffset + x] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
        return Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
    }
}
