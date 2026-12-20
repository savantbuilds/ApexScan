package com.apexscan.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewmodel.compose.viewModel
import com.apexscan.app.data.AppScreen
import com.apexscan.app.data.ScanViewModel
import com.apexscan.app.engine.PdfExporter
import com.apexscan.app.ui.screens.CropScreen
import com.apexscan.app.ui.screens.DocumentEditorScreen
import com.apexscan.app.ui.screens.HomeScreen
import com.apexscan.app.ui.screens.ScannerScreen
import com.apexscan.app.ui.theme.ApexScanTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            ApexScanTheme {
                val vm: ScanViewModel = viewModel()
                val state by vm.state.collectAsState()
                val context = LocalContext.current

                val galleryPicker = rememberLauncherForActivityResult(
                    ActivityResultContracts.PickMultipleVisualMedia(maxItems = 40)
                ) { uris ->
                    if (uris.isNotEmpty()) {
                        vm.importGalleryUris(uris)
                    }
                }

                val launchGallery = {
                    galleryPicker.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                }

                when (val screen = state.currentScreen) {
                    is AppScreen.Home -> HomeScreen(
                        savedPdfs = state.savedPdfs,
                        onStartScan = vm::startNewScanSession,
                        onImportGallery = launchGallery,
                        onOpenPdf = { PdfExporter.openPdf(context, it) },
                        onSharePdf = { PdfExporter.sharePdf(context, it) },
                        onDeletePdf = vm::deleteSavedPdf
                    )

                    is AppScreen.Scanner -> ScannerScreen(
                        pages = state.pages,
                        isProcessing = state.isProcessing,
                        createTempFile = vm::createRawTempFile,
                        onCaptured = vm::addCapturedFile,
                        onImportGallery = launchGallery,
                        onDoneToEditor = { vm.navigate(AppScreen.Editor) },
                        onBack = { vm.navigate(AppScreen.Home) }
                    )

                    is AppScreen.Editor -> DocumentEditorScreen(
                        pages = state.pages,
                        documentTitle = state.documentTitle,
                        activeFilter = state.activeFilter,
                        isProcessing = state.isProcessing,
                        statusMessage = state.statusMessage,
                        onTitleChange = vm::updateDocumentTitle,
                        onMoveLeft = vm::movePageLeft,
                        onMoveRight = vm::movePageRight,
                        onRotatePage = vm::rotatePage,
                        onCropPage = { pageId -> vm.navigate(AppScreen.Crop(pageId)) },
                        onDeletePage = vm::deletePage,
                        onApplyFilterAll = vm::applyFilterToAll,
                        onAddMoreScan = { vm.navigate(AppScreen.Scanner) },
                        onAddMoreGallery = launchGallery,
                        onExportPdf = {
                            vm.exportPdf { pdf ->
                                vm.navigate(AppScreen.Home)
                                PdfExporter.sharePdf(context, pdf)
                            }
                        },
                        onBack = { vm.navigate(AppScreen.Home) }
                    )

                    is AppScreen.Crop -> {
                        val page = state.pages.find { it.id == screen.pageId }
                        if (page != null) {
                            CropScreen(
                                page = page,
                                onApply = { quad -> vm.updatePageQuad(page.id, quad) },
                                onCancel = { vm.navigate(AppScreen.Editor) }
                            )
                        } else {
                            vm.navigate(AppScreen.Editor)
                        }
                    }
                }
            }
        }
    }
}
