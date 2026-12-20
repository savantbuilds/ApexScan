package com.apexscan.app.data

import java.util.UUID

/**
 * Normalized 2D point in [0f, 1f] coordinate space relative to image width/height.
 */
data class NormPoint(val x: Float, val y: Float)

/**
 * Four document corners ordered clockwise: top-left, top-right, bottom-right, bottom-left.
 */
data class DocumentQuad(
    val topLeft: NormPoint = NormPoint(0.08f, 0.08f),
    val topRight: NormPoint = NormPoint(0.92f, 0.08f),
    val bottomRight: NormPoint = NormPoint(0.92f, 0.92f),
    val bottomLeft: NormPoint = NormPoint(0.08f, 0.92f),
    val confidence: Float = 0f
) {
    fun asList(): List<NormPoint> = listOf(topLeft, topRight, bottomRight, bottomLeft)

    fun area(): Float {
        val pts = asList()
        var sum = 0f
        for (i in pts.indices) {
            val a = pts[i]
            val b = pts[(i + 1) % pts.size]
            sum += a.x * b.y - b.x * a.y
        }
        return kotlin.math.abs(sum) * 0.5f
    }

    fun isValid(): Boolean {
        val a = area()
        return a in 0.08f..0.98f
    }

    companion object {
        val FULL = DocumentQuad(
            topLeft = NormPoint(0f, 0f),
            topRight = NormPoint(1f, 0f),
            bottomRight = NormPoint(1f, 1f),
            bottomLeft = NormPoint(0f, 1f),
            confidence = 0f
        )

        val DEFAULT_MARGIN = DocumentQuad(
            topLeft = NormPoint(0.06f, 0.06f),
            topRight = NormPoint(0.94f, 0.06f),
            bottomRight = NormPoint(0.94f, 0.94f),
            bottomLeft = NormPoint(0.06f, 0.94f),
            confidence = 0f
        )
    }
}

enum class ScanFilter(val label: String) {
    MAGIC_COLOR("Magic Color"),
    ORIGINAL("Ultra HD"),
    GRAYSCALE("Grayscale"),
    BW_CRISP("B&W Crisp")
}

data class ScannedPage(
    val id: String = UUID.randomUUID().toString(),
    val rawImagePath: String,
    val processedImagePath: String,
    val quad: DocumentQuad = DocumentQuad.FULL,
    val filter: ScanFilter = ScanFilter.MAGIC_COLOR,
    val rotationDegrees: Int = 0
)

data class SavedPdf(
    val id: String,
    val name: String,
    val filePath: String,
    val pageCount: Int,
    val sizeBytes: Long,
    val createdAtMillis: Long
)

/**
 * Pure Kotlin helper for rearranging pages in a document scan list.
 */
object PageReorder {
    fun move(pages: List<ScannedPage>, fromIndex: Int, toIndex: Int): List<ScannedPage> {
        if (fromIndex == toIndex) return pages
        if (fromIndex !in pages.indices || toIndex !in pages.indices) return pages
        val mutable = pages.toMutableList()
        val item = mutable.removeAt(fromIndex)
        mutable.add(toIndex, item)
        return mutable
    }

    fun moveLeft(pages: List<ScannedPage>, index: Int): List<ScannedPage> =
        if (index > 0) move(pages, index, index - 1) else pages

    fun moveRight(pages: List<ScannedPage>, index: Int): List<ScannedPage> =
        if (index < pages.lastIndex) move(pages, index, index + 1) else pages
}
