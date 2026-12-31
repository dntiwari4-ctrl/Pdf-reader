package com.docucraft.pdf.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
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
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.BrandingWatermark
import androidx.compose.material.icons.rounded.CallSplit
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FormatListNumbered
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Merge
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.RotateRight
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.TextSnippet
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.docucraft.pdf.core.FileUtils
import com.docucraft.pdf.core.PdfRendererEngine
import com.docucraft.pdf.core.PdfToolsEngine
import com.docucraft.pdf.core.PdfToolsEngine.PageNumberPosition
import com.docucraft.pdf.core.PdfToolsEngine.PagePlanItem
import com.docucraft.pdf.core.PdfToolsEngine.WatermarkPlacement
import com.docucraft.pdf.data.AppRepository
import com.docucraft.pdf.data.DocCategory
import com.docucraft.pdf.data.PdfMetadataInfo
import com.docucraft.pdf.ui.components.ColorDotPicker
import com.docucraft.pdf.ui.components.ErrorBanner
import com.docucraft.pdf.ui.components.FileSelectorCard
import com.docucraft.pdf.ui.components.ProcessingCard
import com.docucraft.pdf.ui.components.ResultSuccessCard
import com.docucraft.pdf.ui.components.ToolTopBar
import com.docucraft.pdf.ui.theme.BrandCrimson
import com.docucraft.pdf.ui.theme.BrandIndigo
import com.docucraft.pdf.ui.theme.CautionAmber
import com.docucraft.pdf.ui.theme.ToolPurple
import com.docucraft.pdf.ui.theme.ToolSlate
import com.docucraft.pdf.ui.theme.ToolTeal
import com.docucraft.pdf.ui.theme.VerifiedEmerald
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

// --- MERGE PDFs ---

@Composable
fun MergePdfScreen(
    repository: AppRepository,
    onBack: () -> Unit,
    onFileCreated: (File, Int, DocCategory) -> Unit,
    onOpenPdf: (File) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val files = remember { mutableStateListOf<File>() }
    var busy by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var outputFile by remember { mutableStateOf<File?>(null) }
    var outputPages by remember { mutableIntStateOf(0) }

    val multiPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris: List<Uri> ->
        scope.launch(Dispatchers.IO) {
            val copied = uris.mapNotNull { runCatching { FileUtils.copyUriToFile(context, it, repository.workCacheDir) }.getOrNull() }
            withContext(Dispatchers.Main) { files.addAll(copied) }
        }
    }

    Scaffold(topBar = { ToolTopBar("Merge PDFs", "Combine 2 or more PDF files in custom order", onBack = onBack) }) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding).background(MaterialTheme.colorScheme.background),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                OutlinedButton(
                    onClick = { multiPicker.launch(arrayOf("application/pdf")) },
                    modifier = Modifier.fillMaxWidth().height(50.dp),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Rounded.Add, null)
                    Spacer(Modifier.width(8.dp))
                    Text(if (files.isEmpty()) "Select PDFs to Merge" else "Add More PDFs (${files.size})")
                }
            }

            itemsIndexed(files, key = { idx, f -> "${f.absolutePath}_$idx" }) { idx, f ->
                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.PictureAsPdf, null, tint = BrandCrimson)
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(f.name, style = MaterialTheme.typography.titleMedium, maxLines = 1)
                            Text(FileUtils.formatSize(f.length()), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        IconButton(enabled = idx > 0, onClick = {
                            val prev = files[idx - 1]; files[idx - 1] = f; files[idx] = prev
                        }) { Icon(Icons.Rounded.ArrowUpward, "Up") }
                        IconButton(enabled = idx < files.lastIndex, onClick = {
                            val next = files[idx + 1]; files[idx + 1] = f; files[idx] = next
                        }) { Icon(Icons.Rounded.ArrowDownward, "Down") }
                        IconButton(onClick = { files.removeAt(idx) }) {
                            Icon(Icons.Rounded.DeleteOutline, "Remove", tint = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }

            item {
                Button(
                    enabled = files.size >= 2 && !busy,
                    onClick = {
                        busy = true; errorMsg = null; outputFile = null
                        scope.launch(Dispatchers.IO) {
                            val out = FileUtils.makeUniqueFile(repository.docsDir, FileUtils.timestampName("merged", "pdf"))
                            val res = PdfToolsEngine.mergePdfs(files.toList(), out)
                            withContext(Dispatchers.Main) {
                                busy = false
                                res.onSuccess { p ->
                                    outputFile = out; outputPages = p
                                    onFileCreated(out, p, DocCategory.ORGANIZED)
                                }.onFailure { errorMsg = it.message ?: "Merge failed." }
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = BrandIndigo),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Rounded.Merge, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Merge ${files.size} PDFs")
                }
            }

            if (busy) item { ProcessingCard("Merging PDF documents...") }
            errorMsg?.let { item { ErrorBanner(it) } }
            outputFile?.let { file ->
                item {
                    ResultSuccessCard("PDFs Merged", "$outputPages total pages • ${FileUtils.formatSize(file.length())}", file, onOpen = { onOpenPdf(file) }, onShare = { FileUtils.shareFile(context, file) })
                }
            }
        }
    }
}

// --- SPLIT PDF ---

@Composable
fun SplitPdfScreen(
    repository: AppRepository,
    initialFile: File?,
    onPickFile: () -> Unit,
    onBack: () -> Unit,
    onFileCreated: (File, Int, DocCategory) -> Unit,
    onOpenPdf: (File) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var selectedFile by remember(initialFile) { mutableStateOf(initialFile) }
    var totalPages by remember { mutableIntStateOf(0) }
    var zipMode by remember { mutableStateOf(false) }
    var rangeExpr by remember { mutableStateOf("1-2") }
    var chunkSize by remember { mutableStateOf("1") }
    var busy by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var outputFile by remember { mutableStateOf<File?>(null) }
    var outputDetails by remember { mutableStateOf("") }

    LaunchedEffect(selectedFile) {
        val f = selectedFile ?: return@LaunchedEffect
        withContext(Dispatchers.IO) {
            runCatching { PdfRendererEngine(f).use { it.pageCount } }
                .onSuccess { totalPages = it; rangeExpr = if (it >= 2) "1-2" else "1" }
        }
    }

    Scaffold(topBar = { ToolTopBar("Split PDF", "Extract page ranges or split every N pages", onBack = onBack) }) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding).background(MaterialTheme.colorScheme.background),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                FileSelectorCard(
                    selectedFile = selectedFile,
                    placeholderTitle = "Select a PDF to split",
                    icon = Icons.Rounded.CallSplit,
                    accentColor = CautionAmber,
                    extraBadge = if (totalPages > 0) "$totalPages pages" else null,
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
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(selected = !zipMode, onClick = { zipMode = false }, label = { Text("Extract Range") })
                            FilterChip(selected = zipMode, onClick = { zipMode = true }, label = { Text("Split Every N (ZIP)") })
                        }
                        if (!zipMode) {
                            OutlinedTextField(
                                value = rangeExpr,
                                onValueChange = { rangeExpr = it },
                                label = { Text("Pages (e.g. 1-3, 5)") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        } else {
                            OutlinedTextField(
                                value = chunkSize,
                                onValueChange = { chunkSize = it.filter { c -> c.isDigit() } },
                                label = { Text("Pages per split PDF") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }
            item {
                Button(
                    enabled = selectedFile != null && !busy,
                    onClick = {
                        val file = selectedFile ?: return@Button
                        busy = true; errorMsg = null; outputFile = null
                        scope.launch(Dispatchers.IO) {
                            val base = FileUtils.stripExtension(file.name)
                            if (zipMode) {
                                val out = FileUtils.makeUniqueFile(repository.docsDir, FileUtils.timestampName("${base}_split", "zip"))
                                val res = PdfToolsEngine.splitEveryNPagesToZip(file, chunkSize.toIntOrNull() ?: 1, out)
                                withContext(Dispatchers.Main) {
                                    busy = false
                                    res.onSuccess { parts ->
                                        outputFile = out
                                        outputDetails = "$parts PDF files bundled in ZIP"
                                        onFileCreated(out, parts, DocCategory.ORGANIZED)
                                    }.onFailure { errorMsg = it.message }
                                }
                            } else {
                                val out = FileUtils.makeUniqueFile(repository.docsDir, FileUtils.timestampName("${base}_extracted", "pdf"))
                                val indices = PdfToolsEngine.parsePageRange(rangeExpr, totalPages.coerceAtLeast(1))
                                val res = PdfToolsEngine.extractPagesToPdf(file, indices, out)
                                withContext(Dispatchers.Main) {
                                    busy = false
                                    res.onSuccess { count ->
                                        outputFile = out
                                        outputDetails = "$count pages extracted"
                                        onFileCreated(out, count, DocCategory.ORGANIZED)
                                    }.onFailure { errorMsg = it.message }
                                }
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = CautionAmber),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Rounded.CallSplit, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(if (zipMode) "Split into ZIP Archive" else "Extract Selected Pages")
                }
            }
            if (busy) item { ProcessingCard("Splitting PDF pages...") }
            errorMsg?.let { item { ErrorBanner(it) } }
            outputFile?.let { file ->
                item {
                    ResultSuccessCard(
                        title = "Split Complete",
                        details = outputDetails,
                        outputFile = file,
                        onOpen = if (file.extension.equals("pdf", true)) ({ onOpenPdf(file) }) else null,
                        onShare = { FileUtils.shareFile(context, file) }
                    )
                }
            }
        }
    }
}

// --- ORGANIZE / ROTATE / REORDER / DELETE PAGES ---

@Composable
fun OrganizePagesScreen(
    repository: AppRepository,
    initialFile: File?,
    onPickFile: () -> Unit,
    onBack: () -> Unit,
    onFileCreated: (File, Int, DocCategory) -> Unit,
    onOpenPdf: (File) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var selectedFile by remember(initialFile) { mutableStateOf(initialFile) }
    var engine by remember { mutableStateOf<PdfRendererEngine?>(null) }
    val plan = remember { mutableStateListOf<PagePlanItem>() }
    val thumbCache = remember { mutableMapOf<Int, Bitmap>() }
    var busy by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var outputFile by remember { mutableStateOf<File?>(null) }

    DisposableEffect(Unit) {
        onDispose {
            engine?.close()
            thumbCache.values.forEach { it.recycle() }
        }
    }

    LaunchedEffect(selectedFile) {
        engine?.close(); engine = null
        thumbCache.values.forEach { it.recycle() }; thumbCache.clear()
        plan.clear(); outputFile = null; errorMsg = null
        val f = selectedFile ?: return@LaunchedEffect
        withContext(Dispatchers.IO) {
            runCatching { PdfRendererEngine(f) }.onSuccess { r ->
                engine = r
                val initial = (0 until r.pageCount).map { PagePlanItem(it, 0) }
                withContext(Dispatchers.Main) { plan.addAll(initial) }
            }.onFailure { errorMsg = it.message }
        }
    }

    Scaffold(
        topBar = {
            ToolTopBar(
                title = "Organize Pages",
                subtitle = if (plan.isNotEmpty()) "${plan.size} pages • Rotate, reorder, duplicate or delete" else "Manage PDF page order",
                onBack = onBack,
                actions = {
                    if (plan.isNotEmpty() && selectedFile != null) {
                        IconButton(onClick = {
                            val file = selectedFile ?: return@IconButton
                            busy = true; errorMsg = null
                            scope.launch(Dispatchers.IO) {
                                val out = FileUtils.makeUniqueFile(repository.docsDir, FileUtils.timestampName("${FileUtils.stripExtension(file.name)}_organized", "pdf"))
                                val res = PdfToolsEngine.organizePages(file, plan.toList(), out)
                                withContext(Dispatchers.Main) {
                                    busy = false
                                    res.onSuccess { count ->
                                        outputFile = out
                                        onFileCreated(out, count, DocCategory.ORGANIZED)
                                    }.onFailure { errorMsg = it.message }
                                }
                            }
                        }) { Icon(Icons.Rounded.Save, "Save", tint = MaterialTheme.colorScheme.primary) }
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding).background(MaterialTheme.colorScheme.background),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                FileSelectorCard(
                    selectedFile = selectedFile,
                    placeholderTitle = "Select a PDF to organize",
                    icon = Icons.Rounded.RotateRight,
                    accentColor = ToolTeal,
                    onPick = onPickFile
                )
            }
            if (busy) item { ProcessingCard("Saving reorganized PDF...") }
            errorMsg?.let { item { ErrorBanner(it) } }
            outputFile?.let { file ->
                item {
                    ResultSuccessCard("Pages Saved", "${plan.size} pages • ${FileUtils.formatSize(file.length())}", file, onOpen = { onOpenPdf(file) }, onShare = { FileUtils.shareFile(context, file) })
                }
            }

            itemsIndexed(plan) { idx, item ->
                var bmp by remember(item.sourcePageIndex, engine) { mutableStateOf(thumbCache[item.sourcePageIndex]) }
                LaunchedEffect(item.sourcePageIndex, engine) {
                    if (bmp == null && engine != null) {
                        val rendered = withContext(Dispatchers.IO) { engine?.renderPage(item.sourcePageIndex, 240) }
                        if (rendered != null) {
                            thumbCache[item.sourcePageIndex] = rendered
                            bmp = rendered
                        }
                    }
                }
                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier.size(width = 48.dp, height = 64.dp).clip(RoundedCornerShape(6.dp)).background(Color.White),
                            contentAlignment = Alignment.Center
                        ) {
                            bmp?.let {
                                Image(
                                    it.asImageBitmap(), null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize().graphicsLayer { rotationZ = item.extraRotationDeg.toFloat() }
                                )
                            }
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Page ${idx + 1}", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "Source #${item.sourcePageIndex + 1}${if (item.extraRotationDeg != 0) " • +${item.extraRotationDeg}°" else ""}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(onClick = { plan[idx] = item.copy(extraRotationDeg = (item.extraRotationDeg + 90) % 360) }) {
                            Icon(Icons.Rounded.RotateRight, "Rotate")
                        }
                        IconButton(enabled = idx > 0, onClick = {
                            val prev = plan[idx - 1]; plan[idx - 1] = item; plan[idx] = prev
                        }) { Icon(Icons.Rounded.ArrowUpward, "Up") }
                        IconButton(enabled = idx < plan.lastIndex, onClick = {
                            val next = plan[idx + 1]; plan[idx + 1] = item; plan[idx] = next
                        }) { Icon(Icons.Rounded.ArrowDownward, "Down") }
                        IconButton(enabled = plan.size > 1, onClick = { plan.removeAt(idx) }) {
                            Icon(Icons.Rounded.DeleteOutline, "Delete", tint = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        }
    }
}

// --- WATERMARK ---

@Composable
fun WatermarkScreen(
    repository: AppRepository,
    initialFile: File?,
    onPickFile: () -> Unit,
    onBack: () -> Unit,
    onFileCreated: (File, Int, DocCategory) -> Unit,
    onOpenPdf: (File) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var selectedFile by remember(initialFile) { mutableStateOf(initialFile) }
    var text by remember { mutableStateOf("CONFIDENTIAL") }
    var placement by remember { mutableStateOf(WatermarkPlacement.DIAGONAL) }
    var opacity by remember { mutableFloatStateOf(0.25f) }
    var fontSize by remember { mutableFloatStateOf(46f) }
    var color by remember { mutableStateOf(BrandCrimson) }
    var pageRange by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var outputFile by remember { mutableStateOf<File?>(null) }
    var pages by remember { mutableIntStateOf(0) }

    Scaffold(topBar = { ToolTopBar("Add Watermark", "Stamp diagonal or header/footer text", onBack = onBack) }) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding).background(MaterialTheme.colorScheme.background),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                FileSelectorCard(selectedFile, "Select PDF to watermark", icon = Icons.Rounded.BrandingWatermark, accentColor = ToolPurple, onPick = onPickFile)
            }
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(value = text, onValueChange = { text = it }, label = { Text("Watermark Text") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf("CONFIDENTIAL", "DRAFT", "APPROVED", "COPY", "INTERNAL").forEach { preset ->
                                FilterChip(selected = text == preset, onClick = { text = preset }, label = { Text(preset) })
                            }
                        }
                        Text("Placement", style = MaterialTheme.typography.labelLarge)
                        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            WatermarkPlacement.entries.forEach { p ->
                                FilterChip(selected = placement == p, onClick = { placement = p }, label = { Text(p.name.lowercase().replaceFirstChar { it.uppercase() }) })
                            }
                        }
                        Text("Opacity: ${(opacity * 100).toInt()}%", style = MaterialTheme.typography.labelLarge)
                        Slider(value = opacity, onValueChange = { opacity = it }, valueRange = 0.08f..0.85f)
                        Text("Font Size: ${fontSize.toInt()}pt", style = MaterialTheme.typography.labelLarge)
                        Slider(value = fontSize, onValueChange = { fontSize = it }, valueRange = 16f..78f)
                        ColorDotPicker(
                            colors = listOf(BrandCrimson, Color(0xFF475569), BrandIndigo, VerifiedEmerald, CautionAmber),
                            selected = color,
                            onSelect = { color = it }
                        )
                        OutlinedTextField(value = pageRange, onValueChange = { pageRange = it }, label = { Text("Pages (blank = all)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    }
                }
            }
            item {
                Button(
                    enabled = selectedFile != null && text.isNotBlank() && !busy,
                    onClick = {
                        val file = selectedFile ?: return@Button
                        busy = true; errorMsg = null; outputFile = null
                        scope.launch(Dispatchers.IO) {
                            val out = FileUtils.makeUniqueFile(repository.docsDir, FileUtils.timestampName("${FileUtils.stripExtension(file.name)}_watermark", "pdf"))
                            val res = PdfToolsEngine.addWatermark(file, out, text, fontSize, opacity, color.toArgb(), placement, pageRange)
                            withContext(Dispatchers.Main) {
                                busy = false
                                res.onSuccess { p ->
                                    outputFile = out; pages = p
                                    onFileCreated(out, p, DocCategory.ORGANIZED)
                                }.onFailure { errorMsg = it.message }
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = ToolPurple),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Rounded.BrandingWatermark, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Apply Watermark")
                }
            }
            if (busy) item { ProcessingCard("Applying watermark...") }
            errorMsg?.let { item { ErrorBanner(it) } }
            outputFile?.let { file ->
                item {
                    ResultSuccessCard("Watermark Applied", "$pages page${if (pages == 1) "" else "s"} stamped", file, onOpen = { onOpenPdf(file) }, onShare = { FileUtils.shareFile(context, file) })
                }
            }
        }
    }
}

// --- PAGE NUMBERS ---

@Composable
fun PageNumbersScreen(
    repository: AppRepository,
    initialFile: File?,
    onPickFile: () -> Unit,
    onBack: () -> Unit,
    onFileCreated: (File, Int, DocCategory) -> Unit,
    onOpenPdf: (File) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var selectedFile by remember(initialFile) { mutableStateOf(initialFile) }
    var position by remember { mutableStateOf(PageNumberPosition.BOTTOM_CENTER) }
    var format by remember { mutableStateOf("Page %d of %d") }
    var startNum by remember { mutableStateOf("1") }
    var busy by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var outputFile by remember { mutableStateOf<File?>(null) }
    var pages by remember { mutableIntStateOf(0) }

    Scaffold(topBar = { ToolTopBar("Add Page Numbers", "Clean customizable headers & footers", onBack = onBack) }) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding).background(MaterialTheme.colorScheme.background),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                FileSelectorCard(selectedFile, "Select PDF to number", icon = Icons.Rounded.FormatListNumbered, accentColor = BrandIndigo, onPick = onPickFile)
            }
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Position", style = MaterialTheme.typography.titleMedium)
                        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            PageNumberPosition.entries.forEach { pos ->
                                FilterChip(
                                    selected = position == pos,
                                    onClick = { position = pos },
                                    label = { Text(pos.name.replace("_", " ").lowercase().replaceFirstChar { it.uppercase() }) }
                                )
                            }
                        }
                        Text("Format", style = MaterialTheme.typography.titleMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf("Page %d of %d", "%d / %d", "%d").forEach { tpl ->
                                FilterChip(selected = format == tpl, onClick = { format = tpl }, label = { Text(tpl.replace("%d", "1")) })
                            }
                        }
                        OutlinedTextField(
                            value = startNum,
                            onValueChange = { startNum = it.filter { c -> c.isDigit() } },
                            label = { Text("Starting Number") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
            item {
                Button(
                    enabled = selectedFile != null && !busy,
                    onClick = {
                        val file = selectedFile ?: return@Button
                        busy = true; errorMsg = null; outputFile = null
                        scope.launch(Dispatchers.IO) {
                            val out = FileUtils.makeUniqueFile(repository.docsDir, FileUtils.timestampName("${FileUtils.stripExtension(file.name)}_numbered", "pdf"))
                            val res = PdfToolsEngine.addPageNumbers(file, out, position, format, startNum.toIntOrNull() ?: 1)
                            withContext(Dispatchers.Main) {
                                busy = false
                                res.onSuccess { p ->
                                    outputFile = out; pages = p
                                    onFileCreated(out, p, DocCategory.ORGANIZED)
                                }.onFailure { errorMsg = it.message }
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = BrandIndigo),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Rounded.FormatListNumbered, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Insert Page Numbers")
                }
            }
            if (busy) item { ProcessingCard("Numbering pages...") }
            errorMsg?.let { item { ErrorBanner(it) } }
            outputFile?.let { file ->
                item {
                    ResultSuccessCard("Page Numbers Added", "$pages pages updated", file, onOpen = { onOpenPdf(file) }, onShare = { FileUtils.shareFile(context, file) })
                }
            }
        }
    }
}

// --- METADATA EDITOR ---

@Composable
fun MetadataScreen(
    repository: AppRepository,
    initialFile: File?,
    onPickFile: () -> Unit,
    onBack: () -> Unit,
    onFileCreated: (File, Int, DocCategory) -> Unit,
    onOpenPdf: (File) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var selectedFile by remember(initialFile) { mutableStateOf(initialFile) }
    var info by remember { mutableStateOf<PdfMetadataInfo?>(null) }
    var title by remember { mutableStateOf("") }
    var author by remember { mutableStateOf("") }
    var subject by remember { mutableStateOf("") }
    var keywords by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var outputFile by remember { mutableStateOf<File?>(null) }

    LaunchedEffect(selectedFile) {
        val f = selectedFile ?: return@LaunchedEffect
        withContext(Dispatchers.IO) {
            PdfToolsEngine.readMetadata(f).onSuccess { meta ->
                info = meta; title = meta.title; author = meta.author; subject = meta.subject; keywords = meta.keywords
            }.onFailure { errorMsg = it.message }
        }
    }

    Scaffold(topBar = { ToolTopBar("Metadata & Info", "Inspect & edit PDF properties", onBack = onBack) }) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding).background(MaterialTheme.colorScheme.background),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                FileSelectorCard(selectedFile, "Select PDF to inspect", icon = Icons.Rounded.Info, accentColor = ToolSlate, onPick = onPickFile)
            }
            info?.let { meta ->
                item {
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Document Properties", style = MaterialTheme.typography.titleMedium)
                            Text("Pages: ${meta.pageCount}  •  Size: ${FileUtils.formatSize(meta.fileSizeBytes)}  •  PDF v${meta.pdfVersion}", style = MaterialTheme.typography.bodyMedium)
                            Text("Encrypted: ${if (meta.isEncrypted) "Yes" else "No"}  •  Digital Signatures: ${meta.signatureCount}", style = MaterialTheme.typography.bodyMedium)
                            if (meta.creator.isNotBlank()) Text("Creator: ${meta.creator}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            if (meta.producer.isNotBlank()) Text("Producer: ${meta.producer}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            if (meta.creationDate.isNotBlank()) Text("Created: ${meta.creationDate}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                item {
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("Edit Metadata", style = MaterialTheme.typography.titleMedium)
                            OutlinedTextField(title, { title = it }, label = { Text("Title") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                            OutlinedTextField(author, { author = it }, label = { Text("Author") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                            OutlinedTextField(subject, { subject = it }, label = { Text("Subject") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                            OutlinedTextField(keywords, { keywords = it }, label = { Text("Keywords (comma-separated)") }, modifier = Modifier.fillMaxWidth())
                            Button(
                                enabled = !busy,
                                onClick = {
                                    val file = selectedFile ?: return@Button
                                    busy = true; errorMsg = null
                                    scope.launch(Dispatchers.IO) {
                                        val out = FileUtils.makeUniqueFile(repository.docsDir, FileUtils.timestampName("${FileUtils.stripExtension(file.name)}_meta", "pdf"))
                                        val res = PdfToolsEngine.updateMetadata(file, out, title, author, subject, keywords)
                                        withContext(Dispatchers.Main) {
                                            busy = false
                                            res.onSuccess {
                                                outputFile = out
                                                onFileCreated(out, meta.pageCount, DocCategory.EDITED)
                                            }.onFailure { errorMsg = it.message }
                                        }
                                    }
                                },
                                modifier = Modifier.fillMaxWidth().height(48.dp)
                            ) {
                                Icon(Icons.Rounded.Save, null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Save Updated Metadata")
                            }
                        }
                    }
                }
            }
            if (busy) item { ProcessingCard("Updating PDF metadata...") }
            errorMsg?.let { item { ErrorBanner(it) } }
            outputFile?.let { file ->
                item {
                    ResultSuccessCard("Metadata Saved", FileUtils.formatSize(file.length()), file, onOpen = { onOpenPdf(file) }, onShare = { FileUtils.shareFile(context, file) })
                }
            }
        }
    }
}

// --- EXTRACT TEXT ---

@Composable
fun ExtractTextScreen(
    repository: AppRepository,
    initialFile: File?,
    onPickFile: () -> Unit,
    onBack: () -> Unit,
    onFileCreated: (File, Int, DocCategory) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var selectedFile by remember(initialFile) { mutableStateOf(initialFile) }
    var extractedText by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var copiedMsg by remember { mutableStateOf<String?>(null) }
    var savedTxt by remember { mutableStateOf<File?>(null) }

    LaunchedEffect(selectedFile) {
        val f = selectedFile ?: return@LaunchedEffect
        busy = true; errorMsg = null; extractedText = ""; savedTxt = null; copiedMsg = null
        withContext(Dispatchers.IO) {
            val res = PdfToolsEngine.extractText(f)
            withContext(Dispatchers.Main) {
                busy = false
                res.onSuccess { extractedText = it }.onFailure { errorMsg = it.message }
            }
        }
    }

    Scaffold(topBar = { ToolTopBar("Extract Text", "Copy text or save as .txt file", onBack = onBack) }) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding).background(MaterialTheme.colorScheme.background),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                FileSelectorCard(selectedFile, "Select PDF to extract text", icon = Icons.Rounded.TextSnippet, accentColor = VerifiedEmerald, onPick = onPickFile)
            }
            if (busy) item { ProcessingCard("Extracting text from all pages...") }
            errorMsg?.let { item { ErrorBanner(it) } }
            if (extractedText.isNotBlank()) {
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                cm.setPrimaryClip(ClipData.newPlainText("PDF Text", extractedText))
                                copiedMsg = "Copied ${extractedText.length} characters to clipboard!"
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.ContentCopy, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Copy All")
                        }
                        OutlinedButton(
                            onClick = {
                                val src = selectedFile ?: return@OutlinedButton
                                scope.launch(Dispatchers.IO) {
                                    val out = FileUtils.makeUniqueFile(repository.docsDir, FileUtils.timestampName(FileUtils.stripExtension(src.name), "txt"))
                                    out.writeText(extractedText, Charsets.UTF_8)
                                    withContext(Dispatchers.Main) {
                                        savedTxt = out
                                        onFileCreated(out, 1, DocCategory.CONVERTED)
                                    }
                                }
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.Save, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Export .txt")
                        }
                    }
                }
                copiedMsg?.let { item { Text(it, color = VerifiedEmerald, style = MaterialTheme.typography.labelLarge) } }
                savedTxt?.let { f ->
                    item {
                        ResultSuccessCard("Text File Saved", "${extractedText.length} characters", f, onShare = { FileUtils.shareFile(context, f) })
                    }
                }
                item {
                    Card(
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Text(
                            extractedText,
                            style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                            modifier = Modifier.fillMaxWidth().padding(14.dp)
                        )
                    }
                }
            } else if (selectedFile != null && !busy && errorMsg == null) {
                item {
                    Text(
                        "No selectable text layer found (this may be a scanned image PDF).",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}
