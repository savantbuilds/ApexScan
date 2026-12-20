package com.apexscan.app

import com.apexscan.app.data.DocumentQuad
import com.apexscan.app.data.NormPoint
import com.apexscan.app.data.PageReorder
import com.apexscan.app.data.ScannedPage
import com.apexscan.app.engine.EdgeDetector
import org.junit.Assert.*
import org.junit.Test

class ApexScanUnitTest {

    @Test
    fun detectFromGray_findsWhitePageOnDarkBackground() {
        val w = 160
        val h = 120
        val gray = IntArray(w * h) { 25 } // dark desk
        for (y in 20..100) {
            for (x in 30..130) {
                gray[y * w + x] = 240 // bright white document
            }
        }

        val quad = EdgeDetector.detectFromGray(gray, w, h)
        assertNotNull("Expected document quad to be detected", quad)
        quad!!
        assertTrue("Quad area should be valid", quad.isValid())
        assertTrue("Quad should be convex", EdgeDetector.isConvex(quad))
        assertTrue("Top-left X near 30/160", quad.topLeft.x in 0.14f..0.24f)
        assertTrue("Top-left Y near 20/120", quad.topLeft.y in 0.12f..0.22f)
        assertTrue("Bottom-right X near 130/160", quad.bottomRight.x in 0.76f..0.86f)
        assertTrue("Bottom-right Y near 100/120", quad.bottomRight.y in 0.78f..0.88f)
    }

    @Test
    fun smoothQuad_interpolatesCorners() {
        val a = DocumentQuad(
            topLeft = NormPoint(0.1f, 0.1f),
            topRight = NormPoint(0.9f, 0.1f),
            bottomRight = NormPoint(0.9f, 0.9f),
            bottomLeft = NormPoint(0.1f, 0.9f)
        )
        val b = DocumentQuad(
            topLeft = NormPoint(0.2f, 0.2f),
            topRight = NormPoint(0.8f, 0.2f),
            bottomRight = NormPoint(0.8f, 0.8f),
            bottomLeft = NormPoint(0.2f, 0.8f)
        )
        val smoothed = EdgeDetector.smoothQuad(a, b, alpha = 0.5f)
        assertEquals(0.15f, smoothed.topLeft.x, 0.001f)
        assertEquals(0.85f, smoothed.topRight.x, 0.001f)
    }

    @Test
    fun pageReorder_movesPagesCorrectly() {
        val p1 = ScannedPage(id = "1", rawImagePath = "r1", processedImagePath = "p1")
        val p2 = ScannedPage(id = "2", rawImagePath = "r2", processedImagePath = "p2")
        val p3 = ScannedPage(id = "3", rawImagePath = "r3", processedImagePath = "p3")
        val list = listOf(p1, p2, p3)

        val moved = PageReorder.move(list, 2, 0)
        assertEquals(listOf("3", "1", "2"), moved.map { it.id })

        val left = PageReorder.moveLeft(list, 1)
        assertEquals(listOf("2", "1", "3"), left.map { it.id })

        val right = PageReorder.moveRight(list, 1)
        assertEquals(listOf("1", "3", "2"), right.map { it.id })

        // Boundary safety
        assertEquals(list, PageReorder.moveLeft(list, 0))
        assertEquals(list, PageReorder.moveRight(list, 2))
    }
}
