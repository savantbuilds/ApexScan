package com.apexscan.app.data

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.apexscan.app.engine.ImageProcessor
import com.apexscan.app.engine.PdfExporter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

sealed interface AppScreen {
    data object Home : AppScreen
    data object Scanner : AppScreen
    data object Editor : AppScreen
    data class Crop(val pageId: String) : AppScreen
}

data class ScanUiState(
    val currentScreen: AppScreen = AppScreen.Home,
    val pages: List<ScannedPage> = emptyList(),
    val savedPdfs: List<SavedPdf> = emptyList(),
    val activeFilter: ScanFilter = ScanFilter.MAGIC_COLOR,
    val isProcessing: Boolean = false,
    val statusMessage: String? = null,
    val documentTitle: String = PdfExporter.defaultDocumentName(),
    val lastExportedPdf: SavedPdf? = null
)

class ScanViewModel(application: Application) : AndroidViewModel(application) {

    private val _state = MutableStateFlow(ScanUiState())
    val state: StateFlow<ScanUiState> = _state.asStateFlow()

    private val scansDir: File
        get() = File(getApplication<Application>().filesDir, "scans").apply { mkdirs() }

    init {
        refreshSavedPdfs()
    }

    fun navigate(screen: AppScreen) {
        _state.update { it.copy(currentScreen = screen, lastExportedPdf = null) }
    }

    fun startNewScanSession() {
        _state.update {
            it.copy(
                pages = emptyList(),
                documentTitle = PdfExporter.defaultDocumentName(),
                currentScreen = AppScreen.Scanner,
                lastExportedPdf = null
            )
        }
    }

    fun refreshSavedPdfs() {
        viewModelScope.launch {
            val pdfs = withContext(Dispatchers.IO) {
                PdfExporter.listSavedPdfs(getApplication())
            }
            _state.update { it.copy(savedPdfs = pdfs) }
        }
    }

    fun deleteSavedPdf(pdf: SavedPdf) {
        viewModelScope.launch(Dispatchers.IO) {
            PdfExporter.deletePdf(pdf.filePath)
            val pdfs = PdfExporter.listSavedPdfs(getApplication())
            _state.update { it.copy(savedPdfs = pdfs) }
        }
    }

    fun addCapturedFile(rawFile: File, detectedQuad: DocumentQuad? = null) {
        viewModelScope.launch {
            _state.update { it.copy(isProcessing = true, statusMessage = "Enhancing scan...") }
            try {
                val filter = _state.value.activeFilter
                val page = withContext(Dispatchers.Default) {
                    val quad = detectedQuad?.takeIf { it.isValid() }
                        ?: ImageProcessor.detectEdgesInFile(rawFile.absolutePath)
                    val processedFile = File(scansDir, "proc_${UUID.randomUUID()}.jpg")
                    ImageProcessor.processAndSave(
                        rawPath = rawFile.absolutePath,
                        outputFile = processedFile,
                        quad = quad,
                        filter = filter,
                        rotationDegrees = 0
                    )
                    ScannedPage(
                        rawImagePath = rawFile.absolutePath,
                        processedImagePath = processedFile.absolutePath,
                        quad = quad,
                        filter = filter
                    )
                }
                _state.update {
                    it.copy(
                        pages = it.pages + page,
                        isProcessing = false,
                        statusMessage = "Page ${it.pages.size + 1} captured"
                    )
                }
            } catch (e: Exception) {
                _state.update {
                    it.copy(isProcessing = false, statusMessage = "Error: ${e.message}")
                }
            }
        }
    }

    fun importGalleryUris(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            _state.update {
                it.copy(isProcessing = true, statusMessage = "Importing ${uris.size} photo(s)...")
            }
            val filter = _state.value.activeFilter
            val added = withContext(Dispatchers.IO) {
                val resolver = getApplication<Application>().contentResolver
                uris.mapNotNull { uri ->
                    try {
                        val rawFile = File(scansDir, "raw_${UUID.randomUUID()}.jpg")
                        resolver.openInputStream(uri)?.use { input ->
                            FileOutputStream(rawFile).use { output -> input.copyTo(output) }
                        } ?: return@mapNotNull null

                        val quad = ImageProcessor.detectEdgesInFile(rawFile.absolutePath)
                        val processedFile = File(scansDir, "proc_${UUID.randomUUID()}.jpg")
                        ImageProcessor.processAndSave(
                            rawPath = rawFile.absolutePath,
                            outputFile = processedFile,
                            quad = quad,
                            filter = filter,
                            rotationDegrees = 0
                        )
                        ScannedPage(
                            rawImagePath = rawFile.absolutePath,
                            processedImagePath = processedFile.absolutePath,
                            quad = quad,
                            filter = filter
                        )
                    } catch (_: Exception) {
                        null
                    }
                }
            }
            _state.update {
                it.copy(
                    pages = it.pages + added,
                    isProcessing = false,
                    currentScreen = if (added.isNotEmpty()) AppScreen.Editor else it.currentScreen,
                    statusMessage = if (added.isNotEmpty()) "Added ${added.size} page(s)" else "Import failed"
                )
            }
        }
    }

    fun movePage(fromIndex: Int, toIndex: Int) {
        _state.update { it.copy(pages = PageReorder.move(it.pages, fromIndex, toIndex)) }
    }

    fun movePageLeft(index: Int) {
        _state.update { it.copy(pages = PageReorder.moveLeft(it.pages, index)) }
    }

    fun movePageRight(index: Int) {
        _state.update { it.copy(pages = PageReorder.moveRight(it.pages, index)) }
    }

    fun deletePage(pageId: String) {
        _state.update { state ->
            val updated = state.pages.filterNot { it.id == pageId }
            state.copy(
                pages = updated,
                currentScreen = if (updated.isEmpty()) AppScreen.Home else state.currentScreen
            )
        }
    }

    fun rotatePage(pageId: String) {
        reprocessPage(pageId) { page ->
            page.copy(rotationDegrees = (page.rotationDegrees + 90) % 360)
        }
    }

    fun applyFilterToPage(pageId: String, filter: ScanFilter) {
        reprocessPage(pageId) { page ->
            page.copy(filter = filter)
        }
    }

    fun applyFilterToAll(filter: ScanFilter) {
        _state.update { it.copy(activeFilter = filter, isProcessing = true, statusMessage = "Applying ${filter.label}...") }
        viewModelScope.launch {
            val currentPages = _state.value.pages
            val updated = withContext(Dispatchers.Default) {
                currentPages.map { page ->
                    val processedFile = File(scansDir, "proc_${UUID.randomUUID()}.jpg")
                    ImageProcessor.processAndSave(
                        rawPath = page.rawImagePath,
                        outputFile = processedFile,
                        quad = page.quad,
                        filter = filter,
                        rotationDegrees = page.rotationDegrees
                    )
                    page.copy(processedImagePath = processedFile.absolutePath, filter = filter)
                }
            }
            _state.update {
                it.copy(pages = updated, isProcessing = false, statusMessage = "Applied ${filter.label} to all pages")
            }
        }
    }

    fun updatePageQuad(pageId: String, quad: DocumentQuad) {
        reprocessPage(pageId, navigateBackToEditor = true) { page ->
            page.copy(quad = quad)
        }
    }

    private fun reprocessPage(
        pageId: String,
        navigateBackToEditor: Boolean = false,
        transform: (ScannedPage) -> ScannedPage
    ) {
        val target = _state.value.pages.find { it.id == pageId } ?: return
        val next = transform(target)
        _state.update { it.copy(isProcessing = true, statusMessage = "Processing page...") }
        viewModelScope.launch {
            val saved = withContext(Dispatchers.Default) {
                val processedFile = File(scansDir, "proc_${UUID.randomUUID()}.jpg")
                ImageProcessor.processAndSave(
                    rawPath = next.rawImagePath,
                    outputFile = processedFile,
                    quad = next.quad,
                    filter = next.filter,
                    rotationDegrees = next.rotationDegrees
                )
                next.copy(processedImagePath = processedFile.absolutePath)
            }
            _state.update { state ->
                state.copy(
                    pages = state.pages.map { if (it.id == pageId) saved else it },
                    isProcessing = false,
                    statusMessage = null,
                    currentScreen = if (navigateBackToEditor) AppScreen.Editor else state.currentScreen
                )
            }
        }
    }

    fun updateDocumentTitle(title: String) {
        _state.update { it.copy(documentTitle = title) }
    }

    fun clearStatus() {
        _state.update { it.copy(statusMessage = null) }
    }

    fun exportPdf(onExported: (SavedPdf) -> Unit) {
        val currentPages = _state.value.pages
        if (currentPages.isEmpty()) return
        val title = _state.value.documentTitle
        _state.update { it.copy(isProcessing = true, statusMessage = "Building Ultra-HD PDF...") }
        viewModelScope.launch {
            try {
                val pdf = withContext(Dispatchers.IO) {
                    PdfExporter.exportToPdf(getApplication(), currentPages, title)
                }
                val pdfs = withContext(Dispatchers.IO) {
                    PdfExporter.listSavedPdfs(getApplication())
                }
                _state.update {
                    it.copy(
                        isProcessing = false,
                        savedPdfs = pdfs,
                        lastExportedPdf = pdf,
                        statusMessage = "Saved ${pdf.name}.pdf (${pdf.pageCount} pages)"
                    )
                }
                onExported(pdf)
            } catch (e: Exception) {
                _state.update {
                    it.copy(isProcessing = false, statusMessage = "PDF export failed: ${e.message}")
                }
            }
        }
    }

    fun createRawTempFile(): File = File(scansDir, "raw_${UUID.randomUUID()}.jpg")
}
