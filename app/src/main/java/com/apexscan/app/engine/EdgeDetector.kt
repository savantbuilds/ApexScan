package com.apexscan.app.engine

import com.apexscan.app.data.DocumentQuad
import com.apexscan.app.data.NormPoint
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Blazing-fast pure-Kotlin automatic document edge detector.
 * Works directly on a downscaled grayscale luminance buffer so it runs in ~5-15ms per frame
 * with zero native OpenCV bloat.
 */
object EdgeDetector {

    /**
     * Detects the dominant document quadrilateral from an ARGB_8888 pixel array.
     *
     * @param pixels ARGB pixel array of size [width * height]
     * @param width buffer width (recommended 160..320 for real-time speed)
     * @param height buffer height
     * @return [DocumentQuad] in normalized [0..1] coordinates with confidence score
     */
    fun detectFromArgb(pixels: IntArray, width: Int, height: Int): DocumentQuad? {
        if (width < 24 || height < 24 || pixels.size < width * height) return null
        val gray = IntArray(width * height)
        for (i in 0 until width * height) {
            val c = pixels[i]
            val r = (c shr 16) and 0xFF
            val g = (c shr 8) and 0xFF
            val b = c and 0xFF
            gray[i] = (r * 77 + g * 150 + b * 29) shr 8
        }
        return detectFromGray(gray, width, height)
    }

    /**
     * Detects the dominant document quadrilateral from a single-channel luminance buffer (0..255).
     */
    fun detectFromGray(gray: IntArray, width: Int, height: Int): DocumentQuad? {
        if (width < 24 || height < 24 || gray.size < width * height) return null

        // 1. Fast 3x3 box blur to suppress paper texture and camera noise
        val blurred = IntArray(width * height)
        for (y in 1 until height - 1) {
            val row = y * width
            for (x in 1 until width - 1) {
                val sum =
                    gray[row - width + x - 1] + gray[row - width + x] + gray[row - width + x + 1] +
                    gray[row + x - 1] + gray[row + x] + gray[row + x + 1] +
                    gray[row + width + x - 1] + gray[row + width + x] + gray[row + width + x + 1]
                blurred[row + x] = sum / 9
            }
        }

        // 2. Sobel gradient magnitude + adaptive threshold
        val mag = IntArray(width * height)
        var sumMag = 0L
        var count = 0
        for (y in 2 until height - 2) {
            val row = y * width
            for (x in 2 until width - 2) {
                val gx =
                    -blurred[row - width + x - 1] + blurred[row - width + x + 1] -
                    2 * blurred[row + x - 1] + 2 * blurred[row + x + 1] -
                    blurred[row + width + x - 1] + blurred[row + width + x + 1]
                val gy =
                    -blurred[row - width + x - 1] - 2 * blurred[row - width + x] - blurred[row - width + x + 1] +
                    blurred[row + width + x - 1] + 2 * blurred[row + width + x] + blurred[row + width + x + 1]
                val m = abs(gx) + abs(gy)
                mag[row + x] = m
                sumMag += m
                count++
            }
        }
        if (count == 0) return null
        val avgMag = (sumMag / count).toInt()
        val threshold = max(65, (avgMag * 2.2f).toInt())

        // 3. Find extreme corner candidates weighted toward the image corners
        //    (x+y min = TL, x-y max = TR, x+y max = BR, x-y min = BL)
        var bestTLScore = Int.MAX_VALUE
        var bestTRScore = Int.MIN_VALUE
        var bestBRScore = Int.MIN_VALUE
        var bestBLScore = Int.MAX_VALUE

        var tlX = -1; var tlY = -1
        var trX = -1; var trY = -1
        var brX = -1; var brY = -1
        var blX = -1; var blY = -1

        var edgePixels = 0
        val marginX = max(2, width / 50)
        val marginY = max(2, height / 50)

        for (y in marginY until height - marginY) {
            val row = y * width
            for (x in marginX until width - marginX) {
                if (mag[row + x] >= threshold) {
                    edgePixels++
                    val sPlus = x + y
                    val sMinus = x - y
                    if (sPlus < bestTLScore) { bestTLScore = sPlus; tlX = x; tlY = y }
                    if (sMinus > bestTRScore) { bestTRScore = sMinus; trX = x; trY = y }
                    if (sPlus > bestBRScore) { bestBRScore = sPlus; brX = x; brY = y }
                    if (sMinus < bestBLScore) { bestBLScore = sMinus; blX = x; blY = y }
                }
            }
        }

        val minEdgePixels = (width * height) / 160
        if (edgePixels < minEdgePixels || tlX < 0 || trX < 0 || brX < 0 || blX < 0) {
            return null
        }

        val quad = DocumentQuad(
            topLeft = NormPoint(tlX.toFloat() / width, tlY.toFloat() / height),
            topRight = NormPoint(trX.toFloat() / width, trY.toFloat() / height),
            bottomRight = NormPoint(brX.toFloat() / width, brY.toFloat() / height),
            bottomLeft = NormPoint(blX.toFloat() / width, blY.toFloat() / height),
            confidence = computeConfidence(edgePixels, width * height)
        )

        // Ensure the quad is convex and has a sensible area
        if (!quad.isValid() || !isConvex(quad)) {
            return null
        }
        return quad
    }

    private fun computeConfidence(edgePixels: Int, totalPixels: Int): Float {
        val ratio = edgePixels.toFloat() / totalPixels.toFloat()
        return min(1f, max(0.2f, (ratio - 0.005f) / 0.08f))
    }

    fun isConvex(quad: DocumentQuad): Boolean {
        val pts = quad.asList()
        var sign = 0
        for (i in pts.indices) {
            val a = pts[i]
            val b = pts[(i + 1) % pts.size]
            val c = pts[(i + 2) % pts.size]
            val cross = (b.x - a.x) * (c.y - b.y) - (b.y - a.y) * (c.x - b.x)
            if (abs(cross) > 1e-5f) {
                val s = if (cross > 0f) 1 else -1
                if (sign == 0) sign = s else if (sign != s) return false
            }
        }
        return true
    }

    /**
     * Smooths jitter between consecutive camera frames for rock-solid edge overlay locking.
     */
    fun smoothQuad(previous: DocumentQuad?, current: DocumentQuad, alpha: Float = 0.35f): DocumentQuad {
        if (previous == null) return current
        fun lerp(a: Float, b: Float) = a + (b - a) * alpha
        return DocumentQuad(
            topLeft = NormPoint(lerp(previous.topLeft.x, current.topLeft.x), lerp(previous.topLeft.y, current.topLeft.y)),
            topRight = NormPoint(lerp(previous.topRight.x, current.topRight.x), lerp(previous.topRight.y, current.topRight.y)),
            bottomRight = NormPoint(lerp(previous.bottomRight.x, current.bottomRight.x), lerp(previous.bottomRight.y, current.bottomRight.y)),
            bottomLeft = NormPoint(lerp(previous.bottomLeft.x, current.bottomLeft.x), lerp(previous.bottomLeft.y, current.bottomLeft.y)),
            confidence = lerp(previous.confidence, current.confidence)
        )
    }

    /**
     * Checks how close two quads are (used to trigger auto-capture when the document is held steady).
     */
    fun maxCornerDelta(a: DocumentQuad, b: DocumentQuad): Float {
        fun dist(p: NormPoint, q: NormPoint): Float {
            val dx = p.x - q.x
            val dy = p.y - q.y
            return sqrt(dx * dx + dy * dy)
        }
        return maxOf(
            dist(a.topLeft, b.topLeft),
            dist(a.topRight, b.topRight),
            dist(a.bottomRight, b.bottomRight),
            dist(a.bottomLeft, b.bottomLeft)
        )
    }
}
