package com.apexscan.app.ui.screens

import android.graphics.BitmapFactory
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apexscan.app.data.ScanFilter
import com.apexscan.app.data.ScannedPage
import com.apexscan.app.ui.theme.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DocumentEditorScreen(
    pages: List<ScannedPage>,
    documentTitle: String,
    activeFilter: ScanFilter,
    isProcessing: Boolean,
    statusMessage: String?,
    onTitleChange: (String) -> Unit,
    onMoveLeft: (Int) -> Unit,
    onMoveRight: (Int) -> Unit,
    onRotatePage: (String) -> Unit,
    onCropPage: (String) -> Unit,
    onDeletePage: (String) -> Unit,
    onApplyFilterAll: (ScanFilter) -> Unit,
    onAddMoreScan: () -> Unit,
    onAddMoreGallery: () -> Unit,
    onExportPdf: () -> Unit,
    onBack: () -> Unit
) {
    Scaffold(
        containerColor = ObsidianBg,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = SlateSurface),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Rounded.ArrowBack, contentDescription = "Back", tint = TextPrimary)
                    }
                },
                title = {
                    OutlinedTextField(
                        value = documentTitle,
                        onValueChange = onTitleChange,
                        singleLine = true,
                        textStyle = LocalTextStyle.current.copy(
                            color = TextPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp
                        ),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = EmeraldAccent,
                            unfocusedBorderColor = Color.Transparent
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                },
                actions = {
                    IconButton(onClick = onAddMoreGallery) {
                        Icon(Icons.Rounded.AddPhotoAlternate, contentDescription = "Add Photos", tint = TextPrimary)
                    }
                    IconButton(onClick = onAddMoreScan) {
                        Icon(Icons.Rounded.AddAPhoto, contentDescription = "Scan More", tint = EmeraldAccent)
                    }
                }
            )
        },
        bottomBar = {
            Surface(
                color = SlateSurface,
                tonalElevation = 8.dp
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                ) {
                    // Apply-to-all filter chips
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(ScanFilter.entries) { filter ->
                            FilterChip(
                                selected = activeFilter == filter,
                                onClick = { onApplyFilterAll(filter) },
                                label = { Text(filter.label, fontSize = 12.sp) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = EmeraldDim,
                                    selectedLabelColor = EmeraldAccent
                                )
                            )
                        }
                    }

                    Spacer(Modifier.height(10.dp))

                    Button(
                        onClick = onExportPdf,
                        enabled = pages.isNotEmpty() && !isProcessing,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = EmeraldAccent,
                            contentColor = Color(0xFF041F15)
                        )
                    ) {
                        if (isProcessing) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                color = Color(0xFF041F15),
                                strokeWidth = 2.5.dp
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(statusMessage ?: "Processing...", fontWeight = FontWeight.Bold)
                        } else {
                            Icon(Icons.Rounded.PictureAsPdf, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text(
                                "Export ${pages.size}-Page Ultra-HD PDF",
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp
                            )
                        }
                    }
                }
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 12.dp)
        ) {
            Spacer(Modifier.height(10.dp))
            Text(
                text = "Tap ◀ ▶ to rearrange page order • Crop or rotate any page",
                color = TextSecondary,
                fontSize = 12.sp,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
            Spacer(Modifier.height(10.dp))

            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(bottom = 16.dp),
                modifier = Modifier.weight(1f)
            ) {
                itemsIndexed(pages, key = { _, page -> page.id }) { index, page ->
                    PageCard(
                        index = index,
                        total = pages.size,
                        page = page,
                        onMoveLeft = { onMoveLeft(index) },
                        onMoveRight = { onMoveRight(index) },
                        onRotate = { onRotatePage(page.id) },
                        onCrop = { onCropPage(page.id) },
                        onDelete = { onDeletePage(page.id) }
                    )
                }
            }
        }
    }
}

@Composable
private fun PageCard(
    index: Int,
    total: Int,
    page: ScannedPage,
    onMoveLeft: () -> Unit,
    onMoveRight: () -> Unit,
    onRotate: () -> Unit,
    onCrop: () -> Unit,
    onDelete: () -> Unit
) {
    val bitmap = remember(page.processedImagePath) {
        BitmapFactory.decodeFile(
            page.processedImagePath,
            BitmapFactory.Options().apply { inSampleSize = 4 }
        )
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = SlateCard,
        border = BorderStroke(1.dp, SlateBorder)
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(0.75f)
                    .background(Color.Black)
            ) {
                if (bitmap != null) {
                    Image(
                        bitmap = bitmap.asImageBitmap(),
                        contentDescription = "Page ${index + 1}",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize()
                    )
                }

                // Page number pill
                Surface(
                    color = EmeraldAccent,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp)
                ) {
                    Text(
                        text = "#${index + 1}",
                        color = Color(0xFF041F15),
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 11.sp,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                    )
                }

                // Delete icon
                IconButton(
                    onClick = onDelete,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(4.dp)
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.65f))
                ) {
                    Icon(
                        Icons.Rounded.Close,
                        contentDescription = "Remove page",
                        tint = Color.White,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            // Reorder + edit toolbar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onMoveLeft,
                    enabled = index > 0,
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        Icons.Rounded.ArrowBack,
                        contentDescription = "Move earlier",
                        tint = if (index > 0) EmeraldAccent else SlateBorder,
                        modifier = Modifier.size(18.dp)
                    )
                }
                IconButton(onClick = onCrop, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Rounded.Crop, contentDescription = "Adjust edges", tint = TextPrimary, modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = onRotate, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Rounded.RotateRight, contentDescription = "Rotate", tint = TextPrimary, modifier = Modifier.size(18.dp))
                }
                IconButton(
                    onClick = onMoveRight,
                    enabled = index < total - 1,
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        Icons.Rounded.ArrowForward,
                        contentDescription = "Move later",
                        tint = if (index < total - 1) EmeraldAccent else SlateBorder,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}
