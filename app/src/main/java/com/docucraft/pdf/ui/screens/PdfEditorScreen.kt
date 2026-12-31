package com.docucraft.pdf.ui.screens

import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Color as AndroidColor
import android.graphics.Paint as AndroidPaint
import android.graphics.RectF
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.NavigateBefore
import androidx.compose.material.icons.automirrored.rounded.NavigateNext
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Approval
import androidx.compose.material.icons.rounded.BorderColor
import androidx.compose.material.icons.rounded.CheckBoxOutlineBlank
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.HighlightOff
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.docucraft.pdf.core.FileUtils
import com.docucraft.pdf.core.PdfRendererEngine
import com.docucraft.pdf.core.PdfToolsEngine
import com.docucraft.pdf.core.PdfToolsEngine.PdfEditAnnotation
import com.docucraft.pdf.data.AppRepository
import com.docucraft.pdf.data.DocCategory
import com.docucraft.pdf.ui.components.ColorDotPicker
import com.docucraft.pdf.ui.components.ErrorBanner
import com.docucraft.pdf.ui.components.FileSelectorCard
import com.docucraft.pdf.ui.components.ResultSuccessCard
import com.docucraft.pdf.ui.components.ToolTopBar
import com.docucraft.pdf.ui.theme.BrandCrimson
import com.docucraft.pdf.ui.theme.BrandIndigo
import com.docucraft.pdf.ui.theme.VerifiedEmerald
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private enum class EditorTool(val label: String) {
    INK("Draw"),
    TEXT("Text"),
    HIGHLIGHT("Highlight"),
    RECT("Box"),
    REDACT("Redact"),
    STAMP("Stamp")
}

@Composable
fun PdfEditorScreen(
    repository: AppRepository,
    initialFile: File?,
    onPickFile: () -> Unit,
    onBack: () -> Unit,
    onFileCreated: (File, Int, DocCategory) -> Unit,
    onOpenPdf: (File) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var sourceFile by remember(initialFile) { mutableStateOf(initialFile) }
    var engine by remember { mutableStateOf<PdfRendererEngine?>(null) }
    var pageCount by remember { mutableIntStateOf(0) }
    var pageIndex by remember { mutableIntStateOf(0) }
    var pageBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var pageAspect by remember { mutableFloatStateOf(595f / 842f) }

    var activeTool by remember { mutableStateOf(EditorTool.INK) }
    var activeColor by remember { mutableStateOf(BrandCrimson) }
    var strokeSize by remember { mutableFloatStateOf(3f) }
    var textSizePt by remember { mutableFloatStateOf(16f) }

    val annotations = remember { mutableStateListOf<PdfEditAnnotation>() }
    var activeInk by remember { mutableStateOf<List<Pair<Float, Float>>>(emptyList()) }
    var activeDragStart by remember { mutableStateOf<Pair<Float, Float>?>(null) }
    var activeDragEnd by remember { mutableStateOf<Pair<Float, Float>?>(null) }

    var showTextDialog by remember { mutableStateOf<Pair<Float, Float>?>(null) }
    var pendingText by remember { mutableStateOf("") }
    var showStampDialog by remember { mutableStateOf<Pair<Float, Float>?>(null) }

    var isSaving by remember { mutableStateOf(false) }
    var savedFile by remember { mutableStateOf<File?>(null) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    DisposableEffect(Unit) {
        onDispose {
            engine?.close()
            pageBitmap?.recycle()
        }
    }

    LaunchedEffect(sourceFile) {
        engine?.close()
        engine = null
        annotations.clear()
        savedFile = null
        errorMsg = null
        pageIndex = 0
        val file = sourceFile ?: return@LaunchedEffect
        withContext(Dispatchers.IO) {
            runCatching {
                PdfRendererEngine(file)
            }.onSuccess {
                engine = it
                pageCount = it.pageCount
            }.onFailure {
                errorMsg = it.message ?: "Unable to open PDF for editing."
            }
        }
    }

    LaunchedEffect(engine, pageIndex) {
        val r = engine ?: return@LaunchedEffect
        val (w, h) = withContext(Dispatchers.IO) { r.getPageSize(pageIndex) }
        pageAspect = w.toFloat() / h.coerceAtLeast(1).toFloat()
        val rendered = withContext(Dispatchers.IO) { r.renderPage(pageIndex, 1200) }
        pageBitmap?.recycle()
        pageBitmap = rendered
    }

    val palette = remember {
        listOf(BrandCrimson, BrandIndigo, Color(0xFF111827), VerifiedEmerald, Color(0xFFFACC15), Color(0xFFEA580C))
    }

    Scaffold(
        topBar = {
            ToolTopBar(
                title = "Edit & Annotate PDF",
                subtitle = if (pageCount > 0) "Page ${pageIndex + 1} of $pageCount • ${annotations.size} edit${if (annotations.size == 1) "" else "s"}" else "Draw, text, highlight, redact & stamp",
                onBack = onBack,
                actions = {
                    if (sourceFile != null && annotations.isNotEmpty()) {
                        IconButton(onClick = { annotations.removeAt(annotations.lastIndex) }) {
                            Icon(Icons.AutoMirrored.Rounded.Undo, "Undo")
                        }
                        IconButton(onClick = {
                            annotations.removeAll { it.pageIndex == pageIndex }
                        }) {
                            Icon(Icons.Rounded.DeleteSweep, "Clear page")
                        }
                        IconButton(
                            enabled = !isSaving,
                            onClick = {
                                val file = sourceFile ?: return@IconButton
                                isSaving = true
                                errorMsg = null
                                scope.launch(Dispatchers.IO) {
                                    val outName = FileUtils.timestampName("${FileUtils.stripExtension(file.name)}_edited", "pdf")
                                    val outFile = FileUtils.makeUniqueFile(repository.docsDir, outName)
                                    val res = PdfToolsEngine.applyAnnotations(file, annotations.toList(), outFile)
                                    withContext(Dispatchers.Main) {
                                        isSaving = false
                                        res.onSuccess { pages ->
                                            savedFile = outFile
                                            onFileCreated(outFile, pages, DocCategory.EDITED)
                                        }.onFailure { err ->
                                            errorMsg = err.message ?: "Failed to save edits."
                                        }
                                    }
                                }
                            }
                        ) {
                            Icon(Icons.Rounded.Save, "Save edited PDF", tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            )
        },
        bottomBar = {
            if (sourceFile != null && pageCount > 0) {
                Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 4.dp) {
                    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            EditorTool.entries.forEach { tool ->
                                val icon = when (tool) {
                                    EditorTool.INK -> Icons.Rounded.Draw
                                    EditorTool.TEXT -> Icons.Rounded.TextFields
                                    EditorTool.HIGHLIGHT -> Icons.Rounded.BorderColor
                                    EditorTool.RECT -> Icons.Rounded.CheckBoxOutlineBlank
                                    EditorTool.REDACT -> Icons.Rounded.HighlightOff
                                    EditorTool.STAMP -> Icons.Rounded.Approval
                                }
                                FilterChip(
                                    selected = activeTool == tool,
                                    onClick = { activeTool = tool },
                                    leadingIcon = { Icon(icon, null, modifier = Modifier.size(16.dp)) },
                                    label = { Text(tool.label) }
                                )
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            ColorDotPicker(
                                colors = palette,
                                selected = activeColor,
                                onSelect = { activeColor = it }
                            )
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(
                                    enabled = pageIndex > 0,
                                    onClick = { pageIndex-- }
                                ) { Icon(Icons.AutoMirrored.Rounded.NavigateBefore, "Previous page") }
                                Text("${pageIndex + 1}/$pageCount", style = MaterialTheme.typography.labelLarge)
                                IconButton(
                                    enabled = pageIndex < pageCount - 1,
                                    onClick = { pageIndex++ }
                                ) { Icon(Icons.AutoMirrored.Rounded.NavigateNext, "Next page") }
                            }
                        }
                        if (activeTool == EditorTool.INK || activeTool == EditorTool.RECT) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("Stroke", style = MaterialTheme.typography.labelMedium)
                                Slider(
                                    value = strokeSize,
                                    onValueChange = { strokeSize = it },
                                    valueRange = 1.5f..8f,
                                    modifier = Modifier.weight(1f).padding(horizontal = 8.dp)
                                )
                                Text("${strokeSize.toInt()}pt", style = MaterialTheme.typography.labelMedium)
                            }
                        } else if (activeTool == EditorTool.TEXT) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("Size", style = MaterialTheme.typography.labelMedium)
                                Slider(
                                    value = textSizePt,
                                    onValueChange = { textSizePt = it },
                                    valueRange = 10f..36f,
                                    modifier = Modifier.weight(1f).padding(horizontal = 8.dp)
                                )
                                Text("${textSizePt.toInt()}pt", style = MaterialTheme.typography.labelMedium)
                            }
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
                .background(Color(0xFFE5E8F0))
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (sourceFile == null) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    FileSelectorCard(
                        selectedFile = null,
                        placeholderTitle = "Choose a PDF to edit",
                        placeholderSubtitle = "Add text, draw ink, highlight, redact, or stamp pages",
                        accentColor = BrandIndigo,
                        onPick = onPickFile
                    )
                }
                return@Column
            }

            errorMsg?.let { ErrorBanner(it) }
            savedFile?.let { file ->
                ResultSuccessCard(
                    title = "Edited PDF Saved",
                    details = "All ${annotations.size} edits permanently applied • ${FileUtils.formatSize(file.length())}",
                    outputFile = file,
                    onOpen = { onOpenPdf(file) },
                    onShare = { FileUtils.shareFile(context, file) }
                )
            }

            val tipText = when (activeTool) {
                EditorTool.INK -> "Drag on the page to draw freehand"
                EditorTool.TEXT -> "Tap anywhere on the page to place text"
                EditorTool.HIGHLIGHT -> "Drag across text to highlight"
                EditorTool.RECT -> "Drag to draw an outline box"
                EditorTool.REDACT -> "Drag to black-out sensitive content"
                EditorTool.STAMP -> "Tap where you want to stamp the page"
            }
            Surface(shape = RoundedCornerShape(10.dp), color = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f)) {
                Text(tipText, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp))
            }

            // Interactive Page Canvas
            Box(
                modifier = Modifier
                    .weight(1f)
                    .aspectRatio(pageAspect, matchHeightConstraintsFirst = true)
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color.White)
                    .border(1.dp, Color.Gray.copy(alpha = 0.35f), RoundedCornerShape(6.dp)),
                contentAlignment = Alignment.Center
            ) {
                val bmp = pageBitmap
                if (bmp != null) {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = "Editable page",
                        contentScale = ContentScale.FillBounds,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    CircularProgressIndicator()
                }

                // Gesture overlay
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(activeTool, activeColor, strokeSize, pageIndex) {
                            when (activeTool) {
                                EditorTool.TEXT -> detectTapGestures { offset ->
                                    val fx = (offset.x / size.width).coerceIn(0.02f, 0.9f)
                                    val fy = (offset.y / size.height).coerceIn(0.02f, 0.95f)
                                    pendingText = ""
                                    showTextDialog = fx to fy
                                }
                                EditorTool.STAMP -> detectTapGestures { offset ->
                                    val fx = (offset.x / size.width).coerceIn(0.02f, 0.72f)
                                    val fy = (offset.y / size.height).coerceIn(0.02f, 0.9f)
                                    showStampDialog = fx to fy
                                }
                                EditorTool.INK -> detectDragGestures(
                                    onDragStart = { offset ->
                                        activeInk = listOf((offset.x / size.width).coerceIn(0f, 1f) to (offset.y / size.height).coerceIn(0f, 1f))
                                    },
                                    onDrag = { change, _ ->
                                        change.consume()
                                        val pt = (change.position.x / size.width).coerceIn(0f, 1f) to (change.position.y / size.height).coerceIn(0f, 1f)
                                        activeInk = activeInk + pt
                                    },
                                    onDragEnd = {
                                        if (activeInk.size >= 2) {
                                            annotations.add(
                                                PdfEditAnnotation.InkItem(
                                                    pageIndex = pageIndex,
                                                    points = activeInk,
                                                    strokeWidthPt = strokeSize,
                                                    colorArgb = activeColor.toArgb()
                                                )
                                            )
                                        }
                                        activeInk = emptyList()
                                    },
                                    onDragCancel = { activeInk = emptyList() }
                                )
                                EditorTool.HIGHLIGHT, EditorTool.RECT, EditorTool.REDACT -> detectDragGestures(
                                    onDragStart = { offset ->
                                        val pt = (offset.x / size.width).coerceIn(0f, 1f) to (offset.y / size.height).coerceIn(0f, 1f)
                                        activeDragStart = pt
                                        activeDragEnd = pt
                                    },
                                    onDrag = { change, _ ->
                                        change.consume()
                                        activeDragEnd = (change.position.x / size.width).coerceIn(0f, 1f) to (change.position.y / size.height).coerceIn(0f, 1f)
                                    },
                                    onDragEnd = {
                                        val s = activeDragStart
                                        val e = activeDragEnd
                                        if (s != null && e != null) {
                                            val box = when (activeTool) {
                                                EditorTool.HIGHLIGHT -> PdfEditAnnotation.BoxItem(
                                                    pageIndex, s.first, s.second, e.first, e.second,
                                                    colorArgb = activeColor.toArgb(),
                                                    alpha = 0.35f,
                                                    filled = true
                                                )
                                                EditorTool.REDACT -> PdfEditAnnotation.BoxItem(
                                                    pageIndex, s.first, s.second, e.first, e.second,
                                                    colorArgb = AndroidColor.BLACK,
                                                    alpha = 1f,
                                                    filled = true
                                                )
                                                else -> PdfEditAnnotation.BoxItem(
                                                    pageIndex, s.first, s.second, e.first, e.second,
                                                    colorArgb = activeColor.toArgb(),
                                                    alpha = 1f,
                                                    filled = false,
                                                    strokeWidthPt = strokeSize
                                                )
                                            }
                                            annotations.add(box)
                                        }
                                        activeDragStart = null
                                        activeDragEnd = null
                                    },
                                    onDragCancel = { activeDragStart = null; activeDragEnd = null }
                                )
                            }
                        }
                ) {
                    val w = size.width
                    val h = size.height

                    // Draw saved annotations for this page
                    annotations.filter { it.pageIndex == pageIndex }.forEach { ann ->
                        when (ann) {
                            is PdfEditAnnotation.BoxItem -> {
                                val left = minOf(ann.left, ann.right) * w
                                val top = minOf(ann.top, ann.bottom) * h
                                val bw = kotlin.math.abs(ann.right - ann.left) * w
                                val bh = kotlin.math.abs(ann.bottom - ann.top) * h
                                val col = Color(ann.colorArgb).copy(alpha = ann.alpha)
                                if (ann.filled) {
                                    drawRect(col, Offset(left, top), Size(bw, bh))
                                } else {
                                    drawRect(col, Offset(left, top), Size(bw, bh), style = Stroke(width = ann.strokeWidthPt * 2f))
                                }
                            }
                            is PdfEditAnnotation.InkItem -> {
                                if (ann.points.size >= 2) {
                                    val path = Path().apply {
                                        moveTo(ann.points.first().first * w, ann.points.first().second * h)
                                        ann.points.drop(1).forEach { lineTo(it.first * w, it.second * h) }
                                    }
                                    drawPath(
                                        path,
                                        Color(ann.colorArgb),
                                        style = Stroke(width = ann.strokeWidthPt * 2f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                                    )
                                }
                            }
                            is PdfEditAnnotation.TextItem -> {
                                val p = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
                                    color = ann.colorArgb
                                    textSize = (ann.fontSizePt / 595f) * w * 1.15f
                                }
                                drawContext.canvas.nativeCanvas.drawText(
                                    ann.text,
                                    ann.xFraction * w,
                                    ann.yFraction * h + p.textSize,
                                    p
                                )
                            }
                            is PdfEditAnnotation.ImageItem -> {
                                drawContext.canvas.nativeCanvas.drawBitmap(
                                    ann.bitmap,
                                    null,
                                    RectF(
                                        ann.left * w,
                                        ann.top * h,
                                        (ann.left + ann.widthFraction) * w,
                                        (ann.top + ann.heightFraction) * h
                                    ),
                                    null
                                )
                            }
                        }
                    }

                    // Active in-progress ink
                    if (activeInk.size >= 2) {
                        val path = Path().apply {
                            moveTo(activeInk.first().first * w, activeInk.first().second * h)
                            activeInk.drop(1).forEach { lineTo(it.first * w, it.second * h) }
                        }
                        drawPath(
                            path,
                            activeColor,
                            style = Stroke(width = strokeSize * 2f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                        )
                    }
                    // Active drag box
                    val s = activeDragStart
                    val e = activeDragEnd
                    if (s != null && e != null) {
                        val left = minOf(s.first, e.first) * w
                        val top = minOf(s.second, e.second) * h
                        val bw = kotlin.math.abs(e.first - s.first) * w
                        val bh = kotlin.math.abs(e.second - s.second) * h
                        val col = when (activeTool) {
                            EditorTool.REDACT -> Color.Black.copy(alpha = 0.85f)
                            EditorTool.HIGHLIGHT -> activeColor.copy(alpha = 0.35f)
                            else -> activeColor
                        }
                        if (activeTool == EditorTool.RECT) {
                            drawRect(col, Offset(left, top), Size(bw, bh), style = Stroke(width = strokeSize * 2f))
                        } else {
                            drawRect(col, Offset(left, top), Size(bw, bh))
                        }
                    }
                }
            }
        }
    }

    // Add Text dialog
    showTextDialog?.let { (fx, fy) ->
        AlertDialog(
            onDismissRequest = { showTextDialog = null },
            title = { Text("Insert Text") },
            text = {
                OutlinedTextField(
                    value = pendingText,
                    onValueChange = { pendingText = it },
                    label = { Text("Text to place on page") },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    enabled = pendingText.isNotBlank(),
                    onClick = {
                        annotations.add(
                            PdfEditAnnotation.TextItem(
                                pageIndex = pageIndex,
                                text = pendingText.trim(),
                                xFraction = fx,
                                yFraction = fy,
                                fontSizePt = textSizePt,
                                colorArgb = activeColor.toArgb()
                            )
                        )
                        showTextDialog = null
                    }
                ) { Text("Place") }
            },
            dismissButton = { TextButton(onClick = { showTextDialog = null }) { Text("Cancel") } }
        )
    }

    // Stamp Picker Dialog
    showStampDialog?.let { (fx, fy) ->
        val stamps = listOf(
            "APPROVED" to AndroidColor.rgb(21, 128, 61),
            "CONFIDENTIAL" to AndroidColor.rgb(217, 56, 41),
            "DRAFT" to AndroidColor.rgb(180, 83, 9),
            "PAID" to AndroidColor.rgb(59, 91, 219),
            "VERIFIED" to AndroidColor.rgb(15, 118, 110)
        )
        AlertDialog(
            onDismissRequest = { showStampDialog = null },
            title = { Text("Place Stamp") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    stamps.forEach { (label, argb) ->
                        Button(
                            onClick = {
                                val stampBmp = createStampBitmap(label, argb)
                                annotations.add(
                                    PdfEditAnnotation.ImageItem(
                                        pageIndex = pageIndex,
                                        bitmap = stampBmp,
                                        left = fx,
                                        top = fy,
                                        widthFraction = 0.28f,
                                        heightFraction = 0.08f
                                    )
                                )
                                showStampDialog = null
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text(label) }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { showStampDialog = null }) { Text("Close") } }
        )
    }
}

private fun createStampBitmap(label: String, colorArgb: Int): Bitmap {
    val w = 480
    val h = 140
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val c = AndroidCanvas(bmp)
    val border = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
        color = colorArgb
        style = AndroidPaint.Style.STROKE
        strokeWidth = 10f
    }
    val fill = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.argb(26, AndroidColor.red(colorArgb), AndroidColor.green(colorArgb), AndroidColor.blue(colorArgb))
        style = AndroidPaint.Style.FILL
    }
    c.drawRoundRect(8f, 8f, w - 8f, h - 8f, 18f, 18f, fill)
    c.drawRoundRect(8f, 8f, w - 8f, h - 8f, 18f, 18f, border)
    val text = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
        color = colorArgb
        textSize = 54f
        textAlign = AndroidPaint.Align.CENTER
        typeface = android.graphics.Typeface.DEFAULT_BOLD
    }
    c.drawText(label, w / 2f, h / 2f + 19f, text)
    return bmp
}
