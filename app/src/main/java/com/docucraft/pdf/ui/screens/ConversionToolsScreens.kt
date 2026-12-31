package com.docucraft.pdf.ui.screens

import android.app.Activity
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Collections
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.RotateRight
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.docucraft.pdf.core.FileUtils
import com.docucraft.pdf.core.PdfConversionEngine
import com.docucraft.pdf.core.PdfConversionEngine.ImageExportFormat
import com.docucraft.pdf.core.PdfConversionEngine.ImagePageInput
import com.docucraft.pdf.core.PdfConversionEngine.MarginPreset
import com.docucraft.pdf.core.PdfConversionEngine.OrientationMode
import com.docucraft.pdf.core.PdfToWordEngine
import com.docucraft.pdf.core.WordToPdfEngine
import com.docucraft.pdf.data.AppRepository
import com.docucraft.pdf.data.DocCategory
import com.docucraft.pdf.data.PageSizePreset
import com.docucraft.pdf.data.ScanFilter
import com.docucraft.pdf.ui.components.ErrorBanner
import com.docucraft.pdf.ui.components.FileSelectorCard
import com.docucraft.pdf.ui.components.ProcessingCard
import com.docucraft.pdf.ui.components.ResultSuccessCard
import com.docucraft.pdf.ui.components.ToolTopBar
import com.docucraft.pdf.ui.theme.BrandCrimson
import com.docucraft.pdf.ui.theme.BrandIndigo
import com.docucraft.pdf.ui.theme.ToolPurple
import com.docucraft.pdf.ui.theme.ToolTeal
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions
import com.google.mlkit.vision.documentscanner.GmsDocumentScanning
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun ImageToPdfScreen(
    repository: AppRepository,
    defaultPageSize: PageSizePreset,
    onBack: () -> Unit,
    onFileCreated: (File, Int, DocCategory) -> Unit,
    onOpenPdf: (File) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val pages = remember { mutableStateListOf<ImagePageInput>() }
    var pageSize by remember { mutableStateOf(defaultPageSize) }
    var orientation by remember { mutableStateOf(OrientationMode.AUTO) }
    var margin by remember { mutableStateOf(MarginPreset.SMALL) }
    var jpegQuality by remember { mutableFloatStateOf(86f) }
    var busy by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var outputFile by remember { mutableStateOf<File?>(null) }
    var outputPages by remember { mutableIntStateOf(0) }

    val imagePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(50)
    ) { uris: List<Uri> ->
        if (uris.isNotEmpty()) {
            scope.launch(Dispatchers.IO) {
                val copied = uris.mapNotNull { uri ->
                    runCatching { FileUtils.copyUriToFile(context, uri, repository.workCacheDir) }.getOrNull()
                }
                withContext(Dispatchers.Main) {
                    copied.forEach { pages.add(ImagePageInput(it)) }
                }
            }
        }
    }

    Scaffold(
        topBar = {
            ToolTopBar(
                title = "Image to PDF",
                subtitle = "Combine photos & screenshots into a crisp PDF",
                onBack = onBack
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .background(MaterialTheme.colorScheme.background),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                OutlinedButton(
                    onClick = {
                        imagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                    modifier = Modifier.fillMaxWidth().height(50.dp),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Rounded.AddPhotoAlternate, null)
                    Spacer(Modifier.width(8.dp))
                    Text(if (pages.isEmpty()) "Select Images (JPG / PNG)" else "Add More Images (${pages.size})")
                }
            }

            itemsIndexed(pages, key = { idx, item -> "${item.file.absolutePath}_$idx" }) { idx, item ->
                ImageQueueCard(
                    index = idx,
                    total = pages.size,
                    item = item,
                    showFilterChips = false,
                    onRotate = { pages[idx] = item.copy(rotationDeg = (item.rotationDeg + 90) % 360) },
                    onMoveUp = {
                        if (idx > 0) {
                            val prev = pages[idx - 1]
                            pages[idx - 1] = item
                            pages[idx] = prev
                        }
                    },
                    onMoveDown = {
                        if (idx < pages.lastIndex) {
                            val next = pages[idx + 1]
                            pages[idx + 1] = item
                            pages[idx] = next
                        }
                    },
                    onDelete = { pages.removeAt(idx) },
                    onFilterChange = {}
                )
            }

            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("PDF Layout Options", style = MaterialTheme.typography.titleMedium)
                        Text("Page Size", style = MaterialTheme.typography.labelLarge)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                            PageSizePreset.entries.forEach { preset ->
                                FilterChip(selected = pageSize == preset, onClick = { pageSize = preset }, label = { Text(preset.label) })
                            }
                        }
                        Text("Orientation", style = MaterialTheme.typography.labelLarge)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            OrientationMode.entries.forEach { o ->
                                FilterChip(selected = orientation == o, onClick = { orientation = o }, label = { Text(o.label) })
                            }
                        }
                        Text("Margins", style = MaterialTheme.typography.labelLarge)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            MarginPreset.entries.forEach { m ->
                                FilterChip(selected = margin == m, onClick = { margin = m }, label = { Text(m.label) })
                            }
                        }
                        Text("Image Quality: ${jpegQuality.toInt()}%", style = MaterialTheme.typography.labelLarge)
                        Slider(value = jpegQuality, onValueChange = { jpegQuality = it }, valueRange = 45f..95f)
                    }
                }
            }

            item {
                Button(
                    enabled = pages.isNotEmpty() && !busy,
                    onClick = {
                        busy = true
                        errorMsg = null
                        outputFile = null
                        scope.launch(Dispatchers.IO) {
                            val outFile = FileUtils.makeUniqueFile(repository.docsDir, FileUtils.timestampName("images_to_pdf", "pdf"))
                            val res = PdfConversionEngine.imagesToPdf(
                                inputs = pages.toList(),
                                outputFile = outFile,
                                pageSize = pageSize,
                                orientation = orientation,
                                margin = margin,
                                jpegQuality = jpegQuality.toInt()
                            )
                            withContext(Dispatchers.Main) {
                                busy = false
                                res.onSuccess { count ->
                                    outputFile = outFile
                                    outputPages = count
                                    onFileCreated(outFile, count, DocCategory.CONVERTED)
                                }.onFailure { errorMsg = it.message ?: "Failed to create PDF." }
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = BrandIndigo),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Rounded.Image, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Create PDF (${pages.size} image${if (pages.size == 1) "" else "s"})")
                }
            }

            if (busy) item { ProcessingCard("Building multi-page PDF...") }
            errorMsg?.let { item { ErrorBanner(it) } }
            outputFile?.let { file ->
                item {
                    ResultSuccessCard(
                        title = "PDF Created from Images",
                        details = "$outputPages pages • ${FileUtils.formatSize(file.length())}",
                        outputFile = file,
                        onOpen = { onOpenPdf(file) },
                        onShare = { FileUtils.shareFile(context, file) }
                    )
                }
            }
        }
    }
}

@Composable
fun ScanToPdfScreen(
    repository: AppRepository,
    defaultPageSize: PageSizePreset,
    onBack: () -> Unit,
    onFileCreated: (File, Int, DocCategory) -> Unit,
    onOpenPdf: (File) -> Unit
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val scope = rememberCoroutineScope()

    val scannedPages = remember { mutableStateListOf<ImagePageInput>() }
    var pendingCameraFile by remember { mutableStateOf<File?>(null) }
    var globalFilter by remember { mutableStateOf(ScanFilter.MAGIC_COLOR) }
    var busy by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var outputFile by remember { mutableStateOf<File?>(null) }
    var outputPages by remember { mutableIntStateOf(0) }

    val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { success ->
        val file = pendingCameraFile
        if (success && file != null && file.exists()) {
            scannedPages.add(ImagePageInput(file, filter = globalFilter))
        }
        pendingCameraFile = null
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            val dest = FileUtils.makeUniqueFile(repository.workCacheDir, FileUtils.timestampName("scan_raw", "jpg"))
            pendingCameraFile = dest
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", dest)
            cameraLauncher.launch(uri)
        } else {
            errorMsg = "Camera permission is required to capture document pages."
        }
    }

    val galleryPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(30)) { uris ->
        scope.launch(Dispatchers.IO) {
            val files = uris.mapNotNull { runCatching { FileUtils.copyUriToFile(context, it, repository.workCacheDir) }.getOrNull() }
            withContext(Dispatchers.Main) {
                files.forEach { scannedPages.add(ImagePageInput(it, filter = globalFilter)) }
            }
        }
    }

    // ML Kit Document Scanner (auto edge detection & perspective crop on GMS devices)
    val mlkitLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val scanRes = GmsDocumentScanningResult.fromActivityResultIntent(result.data)
            val pdfUri = scanRes?.pdf?.uri
            if (pdfUri != null) {
                scope.launch(Dispatchers.IO) {
                    val out = FileUtils.copyUriToFile(
                        context,
                        pdfUri,
                        repository.docsDir,
                        FileUtils.timestampName("docucraft_scan", "pdf")
                    )
                    val pages = scanRes.pdf?.pageCount ?: 1
                    withContext(Dispatchers.Main) {
                        outputFile = out
                        outputPages = pages
                        onFileCreated(out, pages, DocCategory.SCANNED)
                    }
                }
            }
        }
    }

    Scaffold(
        topBar = {
            ToolTopBar(
                title = "Scan to PDF",
                subtitle = "Smart edge scanner, camera capture & enhancement filters",
                onBack = onBack
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .background(MaterialTheme.colorScheme.background),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, ToolTeal.copy(alpha = 0.35f))
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Capture Document", style = MaterialTheme.typography.titleMedium)
                        Button(
                            onClick = {
                                if (activity == null) {
                                    errorMsg = "Activity unavailable for scanner."
                                    return@Button
                                }
                                errorMsg = null
                                val opts = GmsDocumentScannerOptions.Builder()
                                    .setGalleryImportAllowed(true)
                                    .setPageLimit(30)
                                    .setResultFormats(GmsDocumentScannerOptions.RESULT_FORMAT_PDF)
                                    .setScannerMode(GmsDocumentScannerOptions.SCANNER_MODE_FULL)
                                    .build()
                                GmsDocumentScanning.getClient(opts)
                                    .getStartScanIntent(activity)
                                    .addOnSuccessListener { sender ->
                                        mlkitLauncher.launch(IntentSenderRequest.Builder(sender).build())
                                    }
                                    .addOnFailureListener {
                                        // Graceful fallback message: built-in camera/gallery still works!
                                        errorMsg = "Smart GMS scanner unavailable on this device. Use Built-in Camera or Gallery below!"
                                    }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.buttonColors(containerColor = ToolTeal),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Rounded.DocumentScanner, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Smart Edge Scanner (Auto-Crop)")
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = { cameraPermissionLauncher.launch(android.Manifest.permission.CAMERA) },
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Rounded.CameraAlt, null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Camera")
                            }
                            OutlinedButton(
                                onClick = { galleryPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Rounded.AddPhotoAlternate, null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Import")
                            }
                        }
                    }
                }
            }

            if (scannedPages.isNotEmpty()) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ScanFilter.entries.forEach { f ->
                            FilterChip(
                                selected = globalFilter == f,
                                onClick = {
                                    globalFilter = f
                                    for (i in scannedPages.indices) {
                                        scannedPages[i] = scannedPages[i].copy(filter = f)
                                    }
                                },
                                label = { Text("All: ${f.label}") }
                            )
                        }
                    }
                }
            }

            itemsIndexed(scannedPages, key = { idx, item -> "${item.file.absolutePath}_$idx" }) { idx, item ->
                ImageQueueCard(
                    index = idx,
                    total = scannedPages.size,
                    item = item,
                    showFilterChips = true,
                    onRotate = { scannedPages[idx] = item.copy(rotationDeg = (item.rotationDeg + 90) % 360) },
                    onMoveUp = {
                        if (idx > 0) {
                            val prev = scannedPages[idx - 1]
                            scannedPages[idx - 1] = item
                            scannedPages[idx] = prev
                        }
                    },
                    onMoveDown = {
                        if (idx < scannedPages.lastIndex) {
                            val next = scannedPages[idx + 1]
                            scannedPages[idx + 1] = item
                            scannedPages[idx] = next
                        }
                    },
                    onDelete = { scannedPages.removeAt(idx) },
                    onFilterChange = { f -> scannedPages[idx] = item.copy(filter = f) }
                )
            }

            if (scannedPages.isNotEmpty()) {
                item {
                    Button(
                        enabled = !busy,
                        onClick = {
                            busy = true
                            errorMsg = null
                            scope.launch(Dispatchers.IO) {
                                val outFile = FileUtils.makeUniqueFile(repository.docsDir, FileUtils.timestampName("scan", "pdf"))
                                val res = PdfConversionEngine.imagesToPdf(
                                    inputs = scannedPages.toList(),
                                    outputFile = outFile,
                                    pageSize = defaultPageSize,
                                    orientation = OrientationMode.AUTO,
                                    margin = MarginPreset.NONE,
                                    jpegQuality = 84
                                )
                                withContext(Dispatchers.Main) {
                                    busy = false
                                    res.onSuccess { count ->
                                        outputFile = outFile
                                        outputPages = count
                                        onFileCreated(outFile, count, DocCategory.SCANNED)
                                    }.onFailure { errorMsg = it.message ?: "Export failed." }
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth().height(52.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = ToolTeal),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(Icons.Rounded.PictureAsPdf, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Save Scanned PDF (${scannedPages.size} page${if (scannedPages.size == 1) "" else "s"})")
                    }
                }
            }

            if (busy) item { ProcessingCard("Enhancing scans & generating PDF...") }
            errorMsg?.let { item { ErrorBanner(it) } }
            outputFile?.let { file ->
                item {
                    ResultSuccessCard(
                        title = "Scan Saved as PDF",
                        details = "$outputPages page${if (outputPages == 1) "" else "s"} • ${FileUtils.formatSize(file.length())}",
                        outputFile = file,
                        onOpen = { onOpenPdf(file) },
                        onShare = { FileUtils.shareFile(context, file) }
                    )
                }
            }
        }
    }
}

@Composable
fun PdfToImageScreen(
    repository: AppRepository,
    initialFile: File?,
    onPickFile: () -> Unit,
    onBack: () -> Unit,
    onFileCreated: (File, Int, DocCategory) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var selectedFile by remember(initialFile) { mutableStateOf(initialFile) }
    var format by remember { mutableStateOf(ImageExportFormat.PNG) }
    var dpi by remember { mutableIntStateOf(150) }
    var pageRange by remember { mutableStateOf("") }
    var createZip by remember { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var result by remember { mutableStateOf<PdfConversionEngine.PdfToImagesResult?>(null) }
    var gallerySavedNotice by remember { mutableStateOf<String?>(null) }

    Scaffold(
        topBar = {
            ToolTopBar(
                title = "PDF to Image",
                subtitle = "Export crisp PNG/JPEG pages & optional ZIP bundle",
                onBack = onBack
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .background(MaterialTheme.colorScheme.background),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                FileSelectorCard(
                    selectedFile = selectedFile,
                    placeholderTitle = "Select a PDF to convert",
                    icon = Icons.Rounded.Collections,
                    accentColor = ToolTeal,
                    onPick = onPickFile
                )
            }

            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Export Settings", style = MaterialTheme.typography.titleMedium)
                        Text("Format", style = MaterialTheme.typography.labelLarge)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ImageExportFormat.entries.forEach { f ->
                                FilterChip(selected = format == f, onClick = { format = f }, label = { Text(f.label) })
                            }
                        }
                        Text("Resolution (DPI)", style = MaterialTheme.typography.labelLarge)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(72, 150, 300).forEach { d ->
                                FilterChip(selected = dpi == d, onClick = { dpi = d }, label = { Text("$d DPI") })
                            }
                        }
                        OutlinedTextField(
                            value = pageRange,
                            onValueChange = { pageRange = it },
                            label = { Text("Pages (blank = all, e.g. 1-3, 5)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Bundle all pages into ZIP", style = MaterialTheme.typography.bodyLarge)
                            Switch(checked = createZip, onCheckedChange = { createZip = it })
                        }
                    }
                }
            }

            item {
                Button(
                    enabled = selectedFile != null && !busy,
                    onClick = {
                        val file = selectedFile ?: return@Button
                        busy = true
                        errorMsg = null
                        result = null
                        gallerySavedNotice = null
                        scope.launch(Dispatchers.IO) {
                            val res = PdfConversionEngine.pdfToImages(
                                pdfFile = file,
                                outputDir = repository.docsDir,
                                format = format,
                                dpi = dpi,
                                pageRangeExpr = pageRange,
                                createZip = createZip
                            )
                            withContext(Dispatchers.Main) {
                                busy = false
                                res.onSuccess { r ->
                                    result = r
                                    r.zipFile?.let { onFileCreated(it, r.imageFiles.size, DocCategory.CONVERTED) }
                                        ?: r.imageFiles.firstOrNull()?.let { onFileCreated(it, r.imageFiles.size, DocCategory.CONVERTED) }
                                }.onFailure { errorMsg = it.message ?: "Conversion failed." }
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = ToolTeal),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Rounded.Collections, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Convert Pages to Images")
                }
            }

            if (busy) item { ProcessingCard("Rendering PDF pages at $dpi DPI...") }
            errorMsg?.let { item { ErrorBanner(it) } }
            result?.let { r ->
                item {
                    OutlinedButton(
                        onClick = {
                            scope.launch(Dispatchers.IO) {
                                var saved = 0
                                r.imageFiles.forEach { img ->
                                    if (FileUtils.saveImageToGallery(context, img, format.mimeType) != null) saved++
                                }
                                withContext(Dispatchers.Main) {
                                    gallerySavedNotice = "Saved $saved image${if (saved == 1) "" else "s"} to Pictures/DocuCraftPDF"
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.Download, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Save All ${r.imageFiles.size} Images to Gallery")
                    }
                }
                gallerySavedNotice?.let { msg ->
                    item { Text(msg, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge) }
                }
                r.zipFile?.let { zip ->
                    item {
                        ResultSuccessCard(
                            title = "Converted ${r.imageFiles.size} Pages",
                            details = "ZIP archive ready • ${FileUtils.formatSize(zip.length())}",
                            outputFile = zip,
                            onShare = { FileUtils.shareFile(context, zip) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun PdfToWordScreen(
    repository: AppRepository,
    initialFile: File?,
    onPickFile: () -> Unit,
    onBack: () -> Unit,
    onFileCreated: (File, Int, DocCategory) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var selectedFile by remember(initialFile) { mutableStateOf(initialFile) }
    var includeImages by remember { mutableStateOf(false) }
    var preserveBreaks by remember { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var convertResult by remember { mutableStateOf<PdfToWordEngine.ConvertResult?>(null) }

    Scaffold(
        topBar = {
            ToolTopBar(
                title = "PDF to Word (.docx)",
                subtitle = "Exports editable WordprocessingML documents",
                onBack = onBack
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .background(MaterialTheme.colorScheme.background),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                FileSelectorCard(
                    selectedFile = selectedFile,
                    placeholderTitle = "Select a PDF to convert to Word",
                    placeholderSubtitle = "Opens cleanly in Microsoft Word, Google Docs & LibreOffice",
                    icon = Icons.Rounded.Description,
                    accentColor = ToolPurple,
                    onPick = onPickFile
                )
            }

            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Conversion Mode", style = MaterialTheme.typography.titleMedium)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Preserve Page Breaks", style = MaterialTheme.typography.bodyLarge)
                                Text("Start each PDF page on a new Word page", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Switch(checked = preserveBreaks, onCheckedChange = { preserveBreaks = it })
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Visual Snapshot Mode", style = MaterialTheme.typography.bodyLarge)
                                Text("Embed rendered pages for exact layout / scanned PDFs", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Switch(checked = includeImages, onCheckedChange = { includeImages = it })
                        }
                    }
                }
            }

            item {
                Button(
                    enabled = selectedFile != null && !busy,
                    onClick = {
                        val file = selectedFile ?: return@Button
                        busy = true
                        errorMsg = null
                        convertResult = null
                        scope.launch(Dispatchers.IO) {
                            val outName = FileUtils.timestampName(FileUtils.stripExtension(file.name), "docx")
                            val outFile = FileUtils.makeUniqueFile(repository.docsDir, outName)
                            val res = PdfToWordEngine.convertPdfToDocx(
                                pdfFile = file,
                                outputDocx = outFile,
                                options = PdfToWordEngine.ConvertOptions(
                                    includePageImages = includeImages,
                                    preservePageBreaks = preserveBreaks
                                )
                            )
                            withContext(Dispatchers.Main) {
                                busy = false
                                res.onSuccess { r ->
                                    convertResult = r
                                    onFileCreated(r.outputFile, r.pageCount, DocCategory.CONVERTED)
                                }.onFailure { errorMsg = it.message ?: "Conversion failed." }
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = ToolPurple),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Rounded.Description, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Convert to Word (.docx)")
                }
            }

            if (busy) item { ProcessingCard("Extracting structure & building .docx...") }
            errorMsg?.let { item { ErrorBanner(it) } }
            convertResult?.let { r ->
                item {
                    ResultSuccessCard(
                        title = "Word Document Ready",
                        details = "${r.pageCount} pages • ${r.wordCount} words • ${FileUtils.formatSize(r.outputFile.length())}",
                        outputFile = r.outputFile,
                        onOpen = { FileUtils.openExternalFile(context, r.outputFile) },
                        onShare = { FileUtils.shareFile(context, r.outputFile) }
                    )
                }
            }
        }
    }
}

@Composable
fun WordToPdfScreen(
    repository: AppRepository,
    initialFile: File?,
    defaultPageSize: PageSizePreset,
    onBack: () -> Unit,
    onFileCreated: (File, Int, DocCategory) -> Unit,
    onOpenPdf: (File) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var selectedFile by remember(initialFile) { mutableStateOf(initialFile) }
    var pageSize by remember { mutableStateOf(if (defaultPageSize == PageSizePreset.FIT) PageSizePreset.A4 else defaultPageSize) }
    var busy by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var outputFile by remember { mutableStateOf<File?>(null) }
    var pages by remember { mutableIntStateOf(0) }

    val docPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            scope.launch(Dispatchers.IO) {
                runCatching { FileUtils.copyUriToFile(context, uri, repository.workCacheDir) }
                    .onSuccess { copied -> withContext(Dispatchers.Main) { selectedFile = copied; outputFile = null; errorMsg = null } }
                    .onFailure { err -> withContext(Dispatchers.Main) { errorMsg = err.message } }
            }
        }
    }

    Scaffold(
        topBar = {
            ToolTopBar(
                title = "Word to PDF",
                subtitle = "Converts .docx & .txt/.md with headings, lists, tables & images",
                onBack = onBack
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .background(MaterialTheme.colorScheme.background),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                FileSelectorCard(
                    selectedFile = selectedFile,
                    placeholderTitle = "Select a Word (.docx) or text file",
                    placeholderSubtitle = "Tap to pick .docx, .txt, or .md",
                    icon = Icons.Rounded.Description,
                    accentColor = BrandCrimson,
                    onPick = {
                        docPicker.launch(
                            arrayOf(
                                "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                                "text/plain",
                                "text/markdown",
                                "*/*"
                            )
                        )
                    }
                )
            }

            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Output Page Size", style = MaterialTheme.typography.titleMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(PageSizePreset.A4, PageSizePreset.LETTER, PageSizePreset.LEGAL).forEach { preset ->
                                FilterChip(selected = pageSize == preset, onClick = { pageSize = preset }, label = { Text(preset.label) })
                            }
                        }
                    }
                }
            }

            item {
                Button(
                    enabled = selectedFile != null && !busy,
                    onClick = {
                        val file = selectedFile ?: return@Button
                        busy = true
                        errorMsg = null
                        outputFile = null
                        scope.launch(Dispatchers.IO) {
                            val outName = FileUtils.timestampName("${FileUtils.stripExtension(file.name)}_from_word", "pdf")
                            val outFile = FileUtils.makeUniqueFile(repository.docsDir, outName)
                            val res = WordToPdfEngine.convertToPdf(file, outFile, pageSize)
                            withContext(Dispatchers.Main) {
                                busy = false
                                res.onSuccess { p ->
                                    outputFile = outFile
                                    pages = p
                                    onFileCreated(outFile, p, DocCategory.CONVERTED)
                                }.onFailure { errorMsg = it.message ?: "Conversion failed." }
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = BrandCrimson),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Rounded.PictureAsPdf, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Convert to PDF")
                }
            }

            if (busy) item { ProcessingCard("Rendering document into paginated PDF...") }
            errorMsg?.let { item { ErrorBanner(it) } }
            outputFile?.let { file ->
                item {
                    ResultSuccessCard(
                        title = "PDF Generated",
                        details = "$pages page${if (pages == 1) "" else "s"} • ${FileUtils.formatSize(file.length())}",
                        outputFile = file,
                        onOpen = { onOpenPdf(file) },
                        onShare = { FileUtils.shareFile(context, file) }
                    )
                }
            }
        }
    }
}

@Composable
private fun ImageQueueCard(
    index: Int,
    total: Int,
    item: ImagePageInput,
    showFilterChips: Boolean,
    onRotate: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onDelete: () -> Unit,
    onFilterChange: (ScanFilter) -> Unit
) {
    var preview by remember { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(item.file, item.rotationDeg, item.filter) {
        val bmp = withContext(Dispatchers.IO) {
            var base = PdfConversionEngine.decodeSampledBitmap(item.file, 260) ?: return@withContext null
            if (item.rotationDeg != 0) {
                val r = PdfConversionEngine.rotateBitmap(base, item.rotationDeg.toFloat())
                base.recycle()
                base = r
            }
            if (item.filter != ScanFilter.ORIGINAL) {
                val f = PdfConversionEngine.applyScanFilter(base, item.filter)
                base.recycle()
                base = f
            }
            base
        }
        preview?.recycle()
        preview = bmp
    }

    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(width = 58.dp, height = 74.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0xFFEDF0F7)),
                    contentAlignment = Alignment.Center
                ) {
                    preview?.let {
                        Image(it.asImageBitmap(), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("Page ${index + 1}", style = MaterialTheme.typography.titleMedium)
                    Text(item.file.name, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                    if (item.rotationDeg != 0) {
                        Text("Rotated ${item.rotationDeg}°", style = MaterialTheme.typography.labelMedium, color = BrandIndigo)
                    }
                }
                IconButton(onClick = onRotate) { Icon(Icons.Rounded.RotateRight, "Rotate") }
                IconButton(enabled = index > 0, onClick = onMoveUp) { Icon(Icons.Rounded.ArrowUpward, "Move up") }
                IconButton(enabled = index < total - 1, onClick = onMoveDown) { Icon(Icons.Rounded.ArrowDownward, "Move down") }
                IconButton(onClick = onDelete) { Icon(Icons.Rounded.DeleteOutline, "Remove", tint = MaterialTheme.colorScheme.error) }
            }
            if (showFilterChips) {
                Spacer(Modifier.height(6.dp))
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ScanFilter.entries.forEach { f ->
                        FilterChip(
                            selected = item.filter == f,
                            onClick = { onFilterChange(f) },
                            label = { Text(f.label, style = MaterialTheme.typography.labelMedium) }
                        )
                    }
                }
            }
        }
    }
}
