package com.apexscan.app.engine

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Matrix
import androidx.exifinterface.media.ExifInterface
import com.apexscan.app.data.DocumentQuad
import com.apexscan.app.data.ScanFilter
import java.io.File
import java.io.FileOutputStream
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Ultra-HD image processing engine:
 * - Perspective dewarp via Android's hardware-accelerated Matrix.setPolyToPoly homography
 * - Pro document enhancement filters (Magic Color, Grayscale, B&W Crisp)
 * - Fast EXIF-aware loading and lossless/high-quality JPEG persistence
 */
object ImageProcessor {

    private const val MAX_SCAN_DIMENSION = 2800

    fun loadBitmapUpright(path: String, maxDimension: Int = MAX_SCAN_DIMENSION): Bitmap {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)

        var sample = 1
        val largest = max(bounds.outWidth, bounds.outHeight)
        while (largest / sample > maxDimension) {
            sample *= 2
        }

        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val raw = BitmapFactory.decodeFile(path, decodeOpts)
            ?: throw IllegalStateException("Failed to decode image at $path")

        val rotation = readExifRotation(path)
        return if (rotation != 0) rotateBitmap(raw, rotation) else raw
    }

    private fun readExifRotation(path: String): Int = try {
        val exif = ExifInterface(path)
        when (exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90
            ExifInterface.ORIENTATION_ROTATE_180 -> 180
            ExifInterface.ORIENTATION_ROTATE_270 -> 270
            else -> 0
        }
    } catch (_: Exception) {
        0
    }

    fun rotateBitmap(source: Bitmap, degrees: Int): Bitmap {
        val norm = ((degrees % 360) + 360) % 360
        if (norm == 0) return source
        val matrix = Matrix().apply { postRotate(norm.toFloat()) }
        return Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
    }

    /**
     * Straightens a skewed document quadrilateral into an Ultra-HD rectangular bitmap
     * using exact perspective homography.
     */
    fun perspectiveCrop(source: Bitmap, quad: DocumentQuad): Bitmap {
        if (quad == DocumentQuad.FULL) return source

        val w = source.width.toFloat()
        val h = source.height.toFloat()

        val tlX = quad.topLeft.x * w
        val tlY = quad.topLeft.y * h
        val trX = quad.topRight.x * w
        val trY = quad.topRight.y * h
        val brX = quad.bottomRight.x * w
        val brY = quad.bottomRight.y * h
        val blX = quad.bottomLeft.x * w
        val blY = quad.bottomLeft.y * h

        val topWidth = hypot(trX - tlX, trY - tlY)
        val bottomWidth = hypot(brX - blX, brY - blY)
        val leftHeight = hypot(blX - tlX, blY - tlY)
        val rightHeight = hypot(brX - trX, brY - trY)

        val outW = max(200, max(topWidth, bottomWidth).roundToInt()).coerceAtMost(MAX_SCAN_DIMENSION)
        val outH = max(200, max(leftHeight, rightHeight).roundToInt()).coerceAtMost(MAX_SCAN_DIMENSION)

        val src = floatArrayOf(tlX, tlY, trX, trY, brX, brY, blX, blY)
        val dst = floatArrayOf(0f, 0f, outW.toFloat(), 0f, outW.toFloat(), outH.toFloat(), 0f, outH.toFloat())

        val matrix = Matrix()
        val ok = matrix.setPolyToPoly(src, 0, dst, 0, 4)
        if (!ok) return source

        val output = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(output)
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG or android.graphics.Paint.FILTER_BITMAP_FLAG)
        canvas.drawBitmap(source, matrix, paint)
        return output
    }

    /**
     * Applies a pro document enhancement filter.
     */
    fun applyFilter(source: Bitmap, filter: ScanFilter): Bitmap {
        if (filter == ScanFilter.ORIGINAL) return source

        val width = source.width
        val height = source.height
        val pixels = IntArray(width * height)
        source.getPixels(pixels, 0, width, 0, 0, width, height)

        when (filter) {
            ScanFilter.MAGIC_COLOR -> applyMagicColor(pixels)
            ScanFilter.GRAYSCALE -> applyGrayscale(pixels)
            ScanFilter.BW_CRISP -> applyAdaptiveBw(pixels, width, height)
            ScanFilter.ORIGINAL -> Unit
        }

        val out = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        out.setPixels(pixels, 0, width, 0, 0, width, height)
        return out
    }

    private fun applyMagicColor(pixels: IntArray) {
        // Boost paper whites and sharpen ink contrast
        val contrast = 1.38f
        val brightness = 16f
        for (i in pixels.indices) {
            val c = pixels[i]
            val r = (((c shr 16) and 0xFF) - 128) * contrast + 128 + brightness
            val g = (((c shr 8) and 0xFF) - 128) * contrast + 128 + brightness
            val b = ((c and 0xFF) - 128) * contrast + 128 + brightness
            pixels[i] = Color.rgb(
                r.roundToInt().coerceIn(0, 255),
                g.roundToInt().coerceIn(0, 255),
                b.roundToInt().coerceIn(0, 255)
            )
        }
    }

    private fun applyGrayscale(pixels: IntArray) {
        for (i in pixels.indices) {
            val c = pixels[i]
            val r = (c shr 16) and 0xFF
            val g = (c shr 8) and 0xFF
            val b = c and 0xFF
            val l = ((r * 77 + g * 150 + b * 29) shr 8)
            val boosted = (((l - 128) * 1.28f) + 136f).roundToInt().coerceIn(0, 255)
            pixels[i] = Color.rgb(boosted, boosted, boosted)
        }
    }

    private fun applyAdaptiveBw(pixels: IntArray, width: Int, height: Int) {
        // Integral-image adaptive thresholding (Bradley-Roth): instant O(N) shadow removal
        val gray = IntArray(width * height)
        for (i in pixels.indices) {
            val c = pixels[i]
            gray[i] = (((c shr 16) and 0xFF) * 77 + ((c shr 8) and 0xFF) * 150 + (c and 0xFF) * 29) shr 8
        }

        val integral = LongArray(width * height)
        for (y in 0 until height) {
            var rowSum = 0L
            val rowOffset = y * width
            for (x in 0 until width) {
                rowSum += gray[rowOffset + x]
                integral[rowOffset + x] = if (y == 0) rowSum else integral[rowOffset - width + x] + rowSum
            }
        }

        val radius = max(12, min(width, height) / 28)
        for (y in 0 until height) {
            val y1 = max(0, y - radius)
            val y2 = min(height - 1, y + radius)
            val rowOffset = y * width
            for (x in 0 until width) {
                val x1 = max(0, x - radius)
                val x2 = min(width - 1, x + radius)
                val count = (x2 - x1 + 1) * (y2 - y1 + 1)

                var sum = integral[y2 * width + x2]
                if (x1 > 0) sum -= integral[y2 * width + (x1 - 1)]
                if (y1 > 0) sum -= integral[(y1 - 1) * width + x2]
                if (x1 > 0 && y1 > 0) sum += integral[(y1 - 1) * width + (x1 - 1)]

                val localMean = sum / count
                val isInk = gray[rowOffset + x] < (localMean * 0.87).toLong()
                pixels[rowOffset + x] = if (isInk) Color.BLACK else Color.WHITE
            }
        }
    }

    /**
     * Full pipeline: load raw photo -> perspective dewarp -> rotate -> enhance -> save Ultra-HD JPEG.
     */
    fun processAndSave(
        rawPath: String,
        outputFile: File,
        quad: DocumentQuad,
        filter: ScanFilter,
        rotationDegrees: Int
    ): File {
        val upright = loadBitmapUpright(rawPath)
        val cropped = perspectiveCrop(upright, quad)
        val rotated = if (rotationDegrees != 0) rotateBitmap(cropped, rotationDegrees) else cropped
        val filtered = applyFilter(rotated, filter)

        outputFile.parentFile?.mkdirs()
        FileOutputStream(outputFile).use { fos ->
            filtered.compress(Bitmap.CompressFormat.JPEG, 92, fos)
        }
        return outputFile
    }

    /**
     * Runs edge detection on a photo file (used after capture or gallery import).
     */
    fun detectEdgesInFile(path: String): DocumentQuad {
        val preview = loadBitmapUpright(path, maxDimension = 320)
        val w = preview.width
        val h = preview.height
        val pixels = IntArray(w * h)
        preview.getPixels(pixels, 0, w, 0, 0, w, h)
        return EdgeDetector.detectFromArgb(pixels, w, h) ?: DocumentQuad.DEFAULT_MARGIN
    }
}
