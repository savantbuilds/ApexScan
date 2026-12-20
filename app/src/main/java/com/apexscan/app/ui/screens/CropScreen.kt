package com.apexscan.app.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.apexscan.app.data.DocumentQuad
import com.apexscan.app.data.NormPoint
import com.apexscan.app.data.ScannedPage
import com.apexscan.app.engine.ImageProcessor
import com.apexscan.app.ui.theme.*
import kotlin.math.hypot

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CropScreen(
    page: ScannedPage,
    onApply: (DocumentQuad) -> Unit,
    onCancel: () -> Unit
) {
    val rawBitmap = remember(page.rawImagePath) {
        ImageProcessor.loadBitmapUpright(page.rawImagePath, maxDimension = 1400)
    }

    var quad by remember(page.id) { mutableStateOf(page.quad) }
    var boxSize by remember { mutableStateOf(IntSize.Zero) }
    var activeCorner by remember { mutableStateOf(-1) }

    Scaffold(
        containerColor = ObsidianBg,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = SlateSurface),
                navigationIcon = {
                    IconButton(onClick = onCancel) {
                        Icon(Icons.Rounded.Close, contentDescription = "Cancel", tint = TextPrimary)
                    }
                },
                title = { Text("Adjust Document Edges", color = TextPrimary, fontWeight = FontWeight.Bold) },
                actions = {
                    TextButton(onClick = { quad = DocumentQuad.FULL }) {
                        Text("Full", color = CyanAccent)
                    }
                    TextButton(onClick = { quad = ImageProcessor.detectEdgesInFile(page.rawImagePath) }) {
                        Text("Auto", color = EmeraldAccent)
                    }
                }
            )
        },
        bottomBar = {
            Surface(color = SlateSurface) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedButton(
                        onClick = onCancel,
                        modifier = Modifier.weight(1f).height(50.dp),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Text("Cancel")
                    }
                    Button(
                        onClick = { onApply(quad) },
                        modifier = Modifier.weight(1f).height(50.dp),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = EmeraldAccent,
                            contentColor = Color(0xFF041F15)
                        )
                    ) {
                        Icon(Icons.Rounded.Check, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("Apply Crop", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(rawBitmap.width.toFloat() / rawBitmap.height.toFloat())
                    .onSizeChanged { boxSize = it }
                    .pointerInput(boxSize) {
                        detectDragGestures(
                            onDragStart = { start ->
                                val pts = listOf(quad.topLeft, quad.topRight, quad.bottomRight, quad.bottomLeft)
                                    .map { Offset(it.x * boxSize.width, it.y * boxSize.height) }
                                activeCorner = pts.indices.minByOrNull { i ->
                                    hypot(pts[i].x - start.x, pts[i].y - start.y)
                                } ?: -1
                            },
                            onDragEnd = { activeCorner = -1 },
                            onDragCancel = { activeCorner = -1 },
                            onDrag = { change, _ ->
                                change.consume()
                                if (activeCorner in 0..3 && boxSize.width > 0 && boxSize.height > 0) {
                                    val nx = (change.position.x / boxSize.width).coerceIn(0f, 1f)
                                    val ny = (change.position.y / boxSize.height).coerceIn(0f, 1f)
                                    val np = NormPoint(nx, ny)
                                    quad = when (activeCorner) {
                                        0 -> quad.copy(topLeft = np)
                                        1 -> quad.copy(topRight = np)
                                        2 -> quad.copy(bottomRight = np)
                                        else -> quad.copy(bottomLeft = np)
                                    }
                                }
                            }
                        )
                    }
            ) {
                Image(
                    bitmap = rawBitmap.asImageBitmap(),
                    contentDescription = "Crop preview",
                    contentScale = ContentScale.FillBounds,
                    modifier = Modifier.fillMaxSize()
                )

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
                    drawPath(path, color = EmeraldAccent.copy(alpha = 0.16f))
                    drawPath(path, color = EmeraldAccent, style = Stroke(width = 5f))

                    listOf(tl, tr, br, bl).forEachIndexed { i, pt ->
                        val r = if (i == activeCorner) 28f else 22f
                        drawCircle(color = EmeraldAccent, radius = r, center = pt)
                        drawCircle(color = Color.Black, radius = 9f, center = pt)
                    }
                }
            }
        }
    }
}
