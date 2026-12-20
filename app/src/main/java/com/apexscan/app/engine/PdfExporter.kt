package com.apexscan.app.engine

import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import androidx.core.content.FileProvider
import com.apexscan.app.data.SavedPdf
import com.apexscan.app.data.ScannedPage
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import kotlin.math.min

/**
 * Zero-dependency, Ultra-HD multi-page PDF exporter using Android's native PdfDocument API.
 * Preserves full scan clarity on standard 300-DPI-equivalent A4/Letter canvases or exact aspect ratio.
 */
object PdfExporter {

    private const val PDF_DIR = "pdfs"
    // High-res page bounds (matches crisp print aspect ratio while keeping file sizes reasonable)
    private const val TARGET_MAX_EDGE_PT = 1654 // ~200 DPI A4 width in PDF points

    fun exportToPdf(
        context: Context,
        pages: List<ScannedPage>,
        rawTitle: String
    ): SavedPdf {
        require(pages.isNotEmpty()) { "Cannot export an empty document" }

        val dir = File(context.filesDir, PDF_DIR).apply { mkdirs() }
        val sanitized = rawTitle
            .trim()
            .replace(Regex("[^a-zA-Z0-9._ -]"), "_")
            .ifBlank { defaultDocumentName() }
        val fileName = if (sanitized.lowercase(Locale.ROOT).endsWith(".pdf")) sanitized else "$sanitized.pdf"
        val outFile = uniqueFile(dir, fileName)

        val pdf = PdfDocument()
        try {
            pages.forEachIndexed { index, page ->
                val bmp = BitmapFactory.decodeFile(page.processedImagePath)
                    ?: throw IllegalStateException("Missing processed image for page ${index + 1}")

                val scale = min(
                    1f,
                    TARGET_MAX_EDGE_PT.toFloat() / maxOf(bmp.width, bmp.height).toFloat()
                )
                val pageW = (bmp.width * scale).toInt().coerceAtLeast(300)
                val pageH = (bmp.height * scale).toInt().coerceAtLeast(300)

                val pageInfo = PdfDocument.PageInfo.Builder(pageW, pageH, index + 1).create()
                val pdfPage = pdf.startPage(pageInfo)
                val canvas = pdfPage.canvas
                canvas.drawColor(Color.WHITE)
                canvas.drawBitmap(bmp, null, RectF(0f, 0f, pageW.toFloat(), pageH.toFloat()), null)
                pdf.finishPage(pdfPage)
                bmp.recycle()
            }

            FileOutputStream(outFile).use { fos ->
                pdf.writeTo(fos)
            }
        } finally {
            pdf.close()
        }

        return SavedPdf(
            id = UUID.randomUUID().toString(),
            name = outFile.nameWithoutExtension,
            filePath = outFile.absolutePath,
            pageCount = pages.size,
            sizeBytes = outFile.length(),
            createdAtMillis = outFile.lastModified()
        )
    }

    fun listSavedPdfs(context: Context): List<SavedPdf> {
        val dir = File(context.filesDir, PDF_DIR)
        if (!dir.exists()) return emptyList()
        return dir.listFiles()
            ?.filter { it.isFile && it.extension.equals("pdf", ignoreCase = true) }
            ?.sortedByDescending { it.lastModified() }
            ?.map { file ->
                val pageCount = countPdfPages(file)
                SavedPdf(
                    id = file.absolutePath,
                    name = file.nameWithoutExtension,
                    filePath = file.absolutePath,
                    pageCount = pageCount,
                    sizeBytes = file.length(),
                    createdAtMillis = file.lastModified()
                )
            } ?: emptyList()
    }

    private fun countPdfPages(file: File): Int = try {
        val pfd = android.os.ParcelFileDescriptor.open(file, android.os.ParcelFileDescriptor.MODE_READ_ONLY)
        pfd.use {
            val renderer = android.graphics.pdf.PdfRenderer(it)
            renderer.use { r -> r.pageCount }
        }
    } catch (_: Exception) {
        1
    }

    fun deletePdf(filePath: String): Boolean {
        return try {
            File(filePath).delete()
        } catch (_: Exception) {
            false
        }
    }

    fun sharePdf(context: Context, pdf: SavedPdf) {
        val file = File(pdf.filePath)
        if (!file.exists()) return
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, pdf.name)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Share PDF"))
    }

    fun openPdf(context: Context, pdf: SavedPdf) {
        val file = File(pdf.filePath)
        if (!file.exists()) return
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/pdf")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Open PDF"))
    }

    fun defaultDocumentName(): String {
        val fmt = SimpleDateFormat("yyyy-MM-dd_HH-mm", Locale.US)
        return "ApexScan_${fmt.format(Date())}"
    }

    private fun uniqueFile(dir: File, fileName: String): File {
        var candidate = File(dir, fileName)
        if (!candidate.exists()) return candidate
        val base = candidate.nameWithoutExtension
        val ext = candidate.extension
        var n = 2
        while (candidate.exists()) {
            candidate = File(dir, "${base}_$n.$ext")
            n++
        }
        return candidate
    }
}
