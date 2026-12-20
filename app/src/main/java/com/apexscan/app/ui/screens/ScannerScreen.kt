package com.apexscan.app.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.apexscan.app.data.DocumentQuad
import com.apexscan.app.data.ScannedPage
import com.apexscan.app.engine.EdgeDetector
import com.apexscan.app.ui.theme.*
import java.io.File
import java.util.concurrent.Executors

@Composable
fun ScannerScreen(
    pages: List<ScannedPage>,
    isProcessing: Boolean,
    createTempFile: () -> File,
    onCaptured: (File, DocumentQuad?) -> Unit,
    onImportGallery: () -> Unit,
    onDoneToEditor: () -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
    }

    LaunchedEffect(Unit) {
        if (!hasCameraPermission) {
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    var flashEnabled by remember { mutableStateOf(false) }
    var detectedQuad by remember { mutableStateOf<DocumentQuad?>(null) }
    var captureFlash by remember { mutableStateOf(false) }

    val imageCapture = remember {
        ImageCapture.Builder()
            .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
            .build()
    }
    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }

    DisposableEffect(Unit) {
        onDispose { analysisExecutor.shutdown() }
    }

    LaunchedEffect(flashEnabled) {
        imageCapture.flashMode = if (flashEnabled) ImageCapture.FLASH_MODE_ON else ImageCapture.FLASH_MODE_OFF
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        if (hasCameraPermission) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    val previewView = PreviewView(ctx).apply {
                        scaleType = PreviewView.ScaleType.FILL_CENTER
                    }
                    val providerFuture = ProcessCameraProvider.getInstance(ctx)
                    providerFuture.addListener({
                        val provider = providerFuture.get()
                        val preview = Preview.Builder().build().also {
                            it.surfaceProvider = previewView.surfaceProvider
                        }
                        val analysis = ImageAnalysis.Builder()
                            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                            .build()
                            .also { analyzer ->
                                analyzer.setAnalyzer(analysisExecutor) { proxy ->
                                    val quad = detectFromImageProxy(proxy)
                                    proxy.close()
                                    if (quad != null) {
                                        detectedQuad = EdgeDetector.smoothQuad(detectedQuad, quad)
                                    }
                                }
                            }
                        try {
                            provider.unbindAll()
                            provider.bindToLifecycle(
                                lifecycleOwner,
                                CameraSelector.DEFAULT_BACK_CAMERA,
                                preview,
                                imageCapture,
                                analysis
                            )
                        } catch (_: Exception) {
                        }
                    }, ContextCompat.getMainExecutor(ctx))
                    previewView
                }
            )
        } else {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Rounded.CameraAlt, null, tint = TextSecondary, modifier = Modifier.size(56.dp))
                    Spacer(Modifier.height(12.dp))
                    Text("Camera permission required", color = TextPrimary, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(12.dp))
                    Button(onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) }) {
                        Text("Grant Camera Access")
                    }
                    TextButton(onClick = onImportGallery) {
                        Text("Or Import Photos from Gallery", color = EmeraldAccent)
                    }
                }
            }
        }

        // Live auto-edge detection overlay
        val edgeColor by animateColorAsState(
            targetValue = if (detectedQuad != null) EmeraldAccent else Color.White.copy(alpha = 0.45f),
            label = "edgeColor"
        )
        detectedQuad?.let { quad ->
            Canvas(modifier = Modifier.fillMaxSize()) {
                val tl = Offset(quad.topLeft.x * size.width, quad.topLeft.y * size.height)
                val tr = Offset(quad.topRight.x * size.width, quad.topRight.y * size.height)
                val br = Offset(quad.bottomRight.x * size.width, quad.bottomRight.y * size.height)
                val bl = Offset(quad.bottomLeft.x * size.width, quad.bottomLeft.y * size.height)

                val path = Path().apply {
                    moveTo(tl.x, tl.y)
                    lineTo(tr.x, tr.y)
                    lineTo(br.x, br.y)
                    lineTo(bl.x, bl.y)
                    close()
                }
                drawPath(path, color = edgeColor.copy(alpha = 0.16f))
                drawPath(
                    path,
                    color = edgeColor,
                    style = Stroke(width = 6f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                )
                listOf(tl, tr, br, bl).forEach { pt ->
                    drawCircle(color = edgeColor, radius = 14f, center = pt)
                    drawCircle(color = Color.Black, radius = 6f, center = pt)
                }
            }
        }

        // Top toolbar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.55f))
            ) {
                Icon(Icons.Rounded.Close, contentDescription = "Close", tint = Color.White)
            }

            Surface(
                color = Color.Black.copy(alpha = 0.6f),
                shape = RoundedCornerShape(20.dp)
            ) {
                Text(
                    text = if (detectedQuad != null) "Edges Locked • Ultra HD" else "Align Document",
                    color = if (detectedQuad != null) EmeraldAccent else Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                )
            }

            IconButton(
                onClick = { flashEnabled = !flashEnabled },
                modifier = Modifier
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.55f))
            ) {
                Icon(
                    if (flashEnabled) Icons.Rounded.FlashOn else Icons.Rounded.FlashOff,
                    contentDescription = "Flash",
                    tint = if (flashEnabled) EmeraldAccent else Color.White
                )
            }
        }

        // Bottom capture dock with consecutive thumbnail strip
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(Color.Black.copy(alpha = 0.72f))
                .navigationBarsPadding()
                .padding(vertical = 14.dp, horizontal = 16.dp)
        ) {
            if (pages.isNotEmpty()) {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 12.dp)
                ) {
                    items(pages, key = { it.id }) { page ->
                        val thumb = remember(page.processedImagePath) {
                            BitmapFactory.decodeFile(
                                page.processedImagePath,
                                BitmapFactory.Options().apply { inSampleSize = 8 }
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(52.dp, 68.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .border(1.5.dp, EmeraldAccent, RoundedCornerShape(8.dp))
                                .clickable(onClick = onDoneToEditor)
                        ) {
                            if (thumb != null) {
                                Image(
                                    bitmap = thumb.asImageBitmap(),
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Gallery import
                IconButton(
                    onClick = onImportGallery,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(SlateCard)
                ) {
                    Icon(Icons.Rounded.PhotoLibrary, contentDescription = "Import", tint = Color.White)
                }

                // Ultra-HD Shutter button
                Box(
                    modifier = Modifier
                        .size(76.dp)
                        .clip(CircleShape)
                        .border(4.dp, EmeraldAccent, CircleShape)
                        .padding(6.dp)
                        .clip(CircleShape)
                        .background(if (captureFlash) EmeraldAccent else Color.White)
                        .clickable(enabled = hasCameraPermission && !isProcessing) {
                            val file = createTempFile()
                            val output = ImageCapture.OutputFileOptions.Builder(file).build()
                            captureFlash = true
                            val quadSnapshot = detectedQuad
                            imageCapture.takePicture(
                                output,
                                ContextCompat.getMainExecutor(context),
                                object : ImageCapture.OnImageSavedCallback {
                                    override fun onImageSaved(results: ImageCapture.OutputFileResults) {
                                        captureFlash = false
                                        onCaptured(file, quadSnapshot)
                                    }

                                    override fun onError(exception: ImageCaptureException) {
                                        captureFlash = false
                                    }
                                }
                            )
                        },
                    contentAlignment = Alignment.Center
                ) {
                    if (isProcessing) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(26.dp),
                            color = Color.Black,
                            strokeWidth = 3.dp
                        )
                    }
                }

                // Done / Review & Rearrange button with batch count
                Button(
                    onClick = onDoneToEditor,
                    enabled = pages.isNotEmpty(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = EmeraldAccent,
                        contentColor = Color(0xFF041F15)
                    ),
                    shape = RoundedCornerShape(24.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp)
                ) {
                    Text(
                        text = if (pages.isEmpty()) "Done" else "PDF (${pages.size})",
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp
                    )
                }
            }
        }
    }
}

private fun detectFromImageProxy(proxy: ImageProxy): DocumentQuad? {
    val plane = proxy.planes.firstOrNull() ?: return null
    val buffer = plane.buffer
    val rowStride = plane.rowStride
    val srcW = proxy.width
    val srcH = proxy.height
    val step = maxOf(1, maxOf(srcW, srcH) / 180)
    val dstW = srcW / step
    val dstH = srcH / step
    if (dstW < 24 || dstH < 24) return null

    val gray = IntArray(dstW * dstH)
    for (y in 0 until dstH) {
        val srcRow = y * step * rowStride
        val dstRow = y * dstW
        for (x in 0 until dstW) {
            val idx = srcRow + x * step
            if (idx < buffer.limit()) {
                gray[dstRow + x] = buffer.get(idx).toInt() and 0xFF
            }
        }
    }
    return EdgeDetector.detectFromGray(gray, dstW, dstH)
}
