package com.docucraft.pdf.ui.screens

import android.graphics.Bitmap
import android.speech.tts.TextToSpeech
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.Compress
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Print
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.docucraft.pdf.core.FileUtils
import com.docucraft.pdf.core.PdfRendererEngine
import com.docucraft.pdf.core.PdfSecurityEngine
import com.docucraft.pdf.core.PdfToolsEngine
import com.docucraft.pdf.data.AppRepository
import com.docucraft.pdf.data.ReadingMode
import com.docucraft.pdf.data.TextSearchHit
import com.docucraft.pdf.data.ToolRoute
import com.docucraft.pdf.ui.components.FileSelectorCard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PdfReaderScreen(
    repository: AppRepository,
    initialFile: File?,
    defaultReadingMode: ReadingMode,
    onPickFile: () -> Unit,
    onBack: () -> Unit,
    onOpenToolWithFile: (ToolRoute, File) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var activeFile by remember(initialFile) { mutableStateOf(initialFile) }
    var engine by remember { mutableStateOf<PdfRendererEngine?>(null) }
    var pageCount by remember { mutableIntStateOf(0) }
    var readingMode by remember { mutableStateOf(defaultReadingMode) }
    var showPasswordDialog by remember { mutableStateOf(false) }
    var passwordInput by remember { mutableStateOf("") }
    var passwordError by remember { mutableStateOf<String?>(null) }
    var loadError by remember { mutableStateOf<String?>(null) }

    var menuExpanded by remember { mutableStateOf(false) }
    var showSearchSheet by remember { mutableStateOf(false) }
    var showThumbsSheet by remember { mutableStateOf(false) }
    var showJumpDialog by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var searchHits by remember { mutableStateOf<List<TextSearchHit>>(emptyList()) }
    var searching by remember { mutableStateOf(false) }

    var zoomScale by remember { mutableFloatStateOf(1f) }
    var panOffsetX by remember { mutableFloatStateOf(0f) }

    var bookmarks by remember { mutableStateOf<Set<Int>>(emptySet()) }
    val pageBitmaps = remember { mutableStateMapOf<Pair<Int, ReadingMode>, Bitmap>() }
    val listState = rememberLazyListState()
    val currentPage by remember { derivedStateOf { listState.firstVisibleItemIndex } }

    // Text-to-Speech (Read Aloud)
    var ttsSpeaking by remember { mutableStateOf(false) }
    val tts = remember {
        var instance: TextToSpeech? = null
        instance = TextToSpeech(context) { status ->
            if (status == TextToSpeech.SUCCESS) {
                instance?.language = Locale.getDefault()
            }
        }
        instance
    }

    DisposableEffect(Unit) {
        onDispose {
            tts.stop()
            tts.shutdown()
            engine?.close()
            pageBitmaps.values.forEach { it.recycle() }
            pageBitmaps.clear()
        }
    }

    // Open PDF whenever activeFile changes
    LaunchedEffect(activeFile) {
        engine?.close()
        engine = null
        pageBitmaps.values.forEach { it.recycle() }
        pageBitmaps.clear()
        pageCount = 0
        loadError = null
        zoomScale = 1f
        panOffsetX = 0f

        val file = activeFile ?: return@LaunchedEffect
        bookmarks = repository.getBookmarks(file.absolutePath)
        withContext(Dispatchers.IO) {
            try {
                if (PdfSecurityEngine.isEncrypted(file)) {
                    showPasswordDialog = true
                } else {
                    val created = PdfRendererEngine(file)
                    engine = created
                    pageCount = created.pageCount
                }
            } catch (_: SecurityException) {
                showPasswordDialog = true
            } catch (e: Exception) {
                loadError = e.message ?: "Unable to open PDF."
            }
        }
    }

    val surfaceBg = when (readingMode) {
        ReadingMode.NORMAL -> Color(0xFFE7EAF2)
        ReadingMode.SEPIA -> Color(0xFFE8DCC6)
        ReadingMode.NIGHT -> Color(0xFF0A0D13)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            activeFile?.name ?: "PDF Reader",
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (pageCount > 0) {
                            Text(
                                "Page ${currentPage + 1} of $pageCount",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back")
                    }
                },
                actions = {
                    if (activeFile != null && pageCount > 0) {
                        IconButton(onClick = { showSearchSheet = true }) {
                            Icon(Icons.Rounded.Search, "Search")
                        }
                        IconButton(onClick = {
                            val file = activeFile ?: return@IconButton
                            bookmarks = repository.toggleBookmark(file.absolutePath, currentPage)
                        }) {
                            Icon(
                                if (currentPage in bookmarks) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                                "Bookmark",
                                tint = if (currentPage in bookmarks) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                            )
                        }
                        IconButton(onClick = { showThumbsSheet = true }) {
                            Icon(Icons.Rounded.GridView, "Pages")
                        }
                        Box {
                            IconButton(onClick = { menuExpanded = true }) {
                                Icon(Icons.Rounded.MoreVert, "More")
                            }
                            DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                                DropdownMenuItem(
                                    text = { Text("Mode: ${readingMode.label} (Switch)") },
                                    leadingIcon = { Icon(Icons.Rounded.WbSunny, null) },
                                    onClick = {
                                        val next = ReadingMode.entries[(readingMode.ordinal + 1) % ReadingMode.entries.size]
                                        readingMode = next
                                        menuExpanded = false
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(if (ttsSpeaking) "Stop Read Aloud" else "Read Aloud (TTS)") },
                                    leadingIcon = { Icon(if (ttsSpeaking) Icons.Rounded.Stop else Icons.Rounded.VolumeUp, null) },
                                    onClick = {
                                        menuExpanded = false
                                        if (ttsSpeaking) {
                                            tts.stop()
                                            ttsSpeaking = false
                                        } else {
                                            val file = activeFile ?: return@DropdownMenuItem
                                            scope.launch(Dispatchers.IO) {
                                                val txt = PdfToolsEngine.extractText(file).getOrDefault("")
                                                withContext(Dispatchers.Main) {
                                                    if (txt.isNotBlank()) {
                                                        ttsSpeaking = true
                                                        tts.speak(txt.take(3800), TextToSpeech.QUEUE_FLUSH, null, "pdf_read")
                                                    }
                                                }
                                            }
                                        }
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Edit / Annotate") },
                                    leadingIcon = { Icon(Icons.Rounded.Edit, null) },
                                    onClick = { menuExpanded = false; activeFile?.let { onOpenToolWithFile(ToolRoute.EDITOR, it) } }
                                )
                                DropdownMenuItem(
                                    text = { Text("Add Digital Signature") },
                                    leadingIcon = { Icon(Icons.Rounded.Draw, null) },
                                    onClick = { menuExpanded = false; activeFile?.let { onOpenToolWithFile(ToolRoute.SIGN, it) } }
                                )
                                DropdownMenuItem(
                                    text = { Text("Verify Signature") },
                                    leadingIcon = { Icon(Icons.Rounded.VerifiedUser, null) },
                                    onClick = { menuExpanded = false; activeFile?.let { onOpenToolWithFile(ToolRoute.VERIFY, it) } }
                                )
                                DropdownMenuItem(
                                    text = { Text("Compress PDF") },
                                    leadingIcon = { Icon(Icons.Rounded.Compress, null) },
                                    onClick = { menuExpanded = false; activeFile?.let { onOpenToolWithFile(ToolRoute.COMPRESS, it) } }
                                )
                                DropdownMenuItem(
                                    text = { Text("Export to Word (.docx)") },
                                    leadingIcon = { Icon(Icons.Rounded.Description, null) },
                                    onClick = { menuExpanded = false; activeFile?.let { onOpenToolWithFile(ToolRoute.PDF_TO_WORD, it) } }
                                )
                                DropdownMenuItem(
                                    text = { Text("Metadata & Info") },
                                    leadingIcon = { Icon(Icons.Rounded.Info, null) },
                                    onClick = { menuExpanded = false; activeFile?.let { onOpenToolWithFile(ToolRoute.METADATA, it) } }
                                )
                                DropdownMenuItem(
                                    text = { Text("Print") },
                                    leadingIcon = { Icon(Icons.Rounded.Print, null) },
                                    onClick = { menuExpanded = false; activeFile?.let { PdfRendererEngine.printPdf(context, it) } }
                                )
                                DropdownMenuItem(
                                    text = { Text("Share") },
                                    leadingIcon = { Icon(Icons.Rounded.Share, null) },
                                    onClick = { menuExpanded = false; activeFile?.let { FileUtils.shareFile(context, it) } }
                                )
                            }
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface)
            )
        },
        bottomBar = {
            if (activeFile != null && pageCount > 0) {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 3.dp
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            ReadingMode.entries.forEach { mode ->
                                FilterChip(
                                    selected = readingMode == mode,
                                    onClick = { readingMode = mode },
                                    label = { Text(mode.label, style = MaterialTheme.typography.labelMedium) }
                                )
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (zoomScale > 1.05f) {
                                TextButton(onClick = { zoomScale = 1f; panOffsetX = 0f }) {
                                    Text("${(zoomScale * 100).toInt()}% Reset")
                                }
                            } else {
                                TextButton(onClick = { showJumpDialog = true }) {
                                    Text("${currentPage + 1} / $pageCount")
                                }
                            }
                        }
                    }
                }
            }
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .background(surfaceBg)
        ) {
            when {
                activeFile == null -> {
                    Box(modifier = Modifier.fillMaxSize().padding(20.dp), contentAlignment = Alignment.Center) {
                        FileSelectorCard(
                            selectedFile = null,
                            placeholderTitle = "Open a PDF to read",
                            placeholderSubtitle = "Supports zoom, night mode, search, bookmarks & read aloud",
                            onPick = onPickFile
                        )
                    }
                }
                loadError != null -> {
                    Column(
                        modifier = Modifier.fillMaxSize().padding(24.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(loadError!!, color = MaterialTheme.colorScheme.error)
                        Spacer(Modifier.height(12.dp))
                        Button(onClick = onPickFile) { Text("Pick another PDF") }
                    }
                }
                engine == null && !showPasswordDialog -> {
                    CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                }
                else -> {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxSize()
                            .pointerInput(Unit) {
                                detectTransformGestures { _, pan, zoom, _ ->
                                    val nextScale = (zoomScale * zoom).coerceIn(1f, 3.5f)
                                    zoomScale = nextScale
                                    panOffsetX = if (nextScale > 1f) {
                                        (panOffsetX + pan.x).coerceIn(-600f * nextScale, 600f * nextScale)
                                    } else 0f
                                }
                            },
                        contentPadding = PaddingValues(12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(pageCount, key = { it }) { pageIdx ->
                            val cacheKey = pageIdx to readingMode
                            val bmp = pageBitmaps[cacheKey]
                            val aspect = remember(pageIdx, engine) {
                                engine?.getPageSize(pageIdx)?.let { (w, h) ->
                                    w.toFloat() / h.coerceAtLeast(1).toFloat()
                                } ?: (595f / 842f)
                            }

                            LaunchedEffect(cacheKey, engine) {
                                if (pageBitmaps[cacheKey] == null) {
                                    val rendered = withContext(Dispatchers.IO) {
                                        engine?.renderPage(pageIdx, 1300, readingMode)
                                    }
                                    if (rendered != null) {
                                        pageBitmaps[cacheKey] = rendered
                                    }
                                }
                            }

                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(aspect)
                                    .graphicsLayer {
                                        scaleX = zoomScale
                                        scaleY = zoomScale
                                        translationX = panOffsetX
                                    }
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(if (readingMode == ReadingMode.NIGHT) Color(0xFF1A1E28) else Color.White)
                                    .border(0.5.dp, Color.Gray.copy(alpha = 0.25f), RoundedCornerShape(6.dp)),
                                contentAlignment = Alignment.Center
                            ) {
                                if (bmp != null) {
                                    Image(
                                        bitmap = bmp.asImageBitmap(),
                                        contentDescription = "Page ${pageIdx + 1}",
                                        contentScale = ContentScale.Fit,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                } else {
                                    CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 2.dp)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Password prompt for encrypted PDFs
    if (showPasswordDialog && activeFile != null) {
        AlertDialog(
            onDismissRequest = { showPasswordDialog = false; onBack() },
            icon = { Icon(Icons.Rounded.Lock, null, tint = MaterialTheme.colorScheme.primary) },
            title = { Text("Password Required") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("This PDF is encrypted. Enter its password to unlock and read it.")
                    OutlinedTextField(
                        value = passwordInput,
                        onValueChange = { passwordInput = it; passwordError = null },
                        label = { Text("PDF Password") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        isError = passwordError != null,
                        modifier = Modifier.fillMaxWidth()
                    )
                    passwordError?.let {
                        Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    val src = activeFile ?: return@Button
                    scope.launch(Dispatchers.IO) {
                        val unlocked = File(repository.workCacheDir, "reader_unlocked_${src.name}")
                        val res = PdfSecurityEngine.unlockPdf(src, passwordInput, unlocked)
                        withContext(Dispatchers.Main) {
                            res.onSuccess {
                                showPasswordDialog = false
                                passwordError = null
                                activeFile = unlocked
                            }.onFailure { err ->
                                passwordError = err.message ?: "Incorrect password"
                            }
                        }
                    }
                }) { Text("Unlock") }
            },
            dismissButton = {
                TextButton(onClick = { showPasswordDialog = false; onBack() }) { Text("Cancel") }
            }
        )
    }

    // Search Bottom Sheet
    if (showSearchSheet && activeFile != null) {
        ModalBottomSheet(onDismissRequest = { showSearchSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("Search in PDF", style = MaterialTheme.typography.titleLarge)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text("Keyword or phrase...") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    Button(onClick = {
                        val file = activeFile ?: return@Button
                        searching = true
                        scope.launch(Dispatchers.IO) {
                            val hits = PdfToolsEngine.searchInPdf(file, searchQuery).getOrDefault(emptyList())
                            withContext(Dispatchers.Main) {
                                searchHits = hits
                                searching = false
                            }
                        }
                    }) { Text("Find") }
                }
                if (searching) {
                    CircularProgressIndicator(modifier = Modifier.align(Alignment.CenterHorizontally))
                } else if (searchHits.isEmpty() && searchQuery.isNotBlank()) {
                    Text("No matches found.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    LazyColumn(
                        modifier = Modifier.height(260.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(searchHits) { hit ->
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        showSearchSheet = false
                                        scope.launch { listState.animateScrollToItem(hit.pageIndex) }
                                    },
                                shape = RoundedCornerShape(12.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Text(
                                        "Page ${hit.pageIndex + 1}  •  ${hit.matchCount} match${if (hit.matchCount == 1) "" else "es"}",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Text(hit.snippet, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Thumbnails & Bookmarks Sheet
    if (showThumbsSheet && engine != null) {
        ModalBottomSheet(onDismissRequest = { showThumbsSheet = false }) {
            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
                Text("Pages & Bookmarks", style = MaterialTheme.typography.titleLarge)
                if (bookmarks.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        bookmarks.sorted().forEach { bm ->
                            FilterChip(
                                selected = bm == currentPage,
                                onClick = {
                                    showThumbsSheet = false
                                    scope.launch { listState.animateScrollToItem(bm) }
                                },
                                label = { Text("★ P.${bm + 1}") }
                            )
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    modifier = Modifier.height(340.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(pageCount) { idx ->
                        val isCurrent = idx == currentPage
                        val thumb = pageBitmaps[idx to ReadingMode.NORMAL]
                        LaunchedEffect(idx) {
                            if (thumb == null) {
                                val r = withContext(Dispatchers.IO) { engine?.renderPage(idx, 300) }
                                if (r != null) pageBitmaps[idx to ReadingMode.NORMAL] = r
                            }
                        }
                        Card(
                            modifier = Modifier
                                .aspectRatio(0.72f)
                                .clickable {
                                    showThumbsSheet = false
                                    scope.launch { listState.animateScrollToItem(idx) }
                                },
                            border = BorderStroke(
                                width = if (isCurrent) 2.5.dp else 1.dp,
                                color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                            )
                        ) {
                            Box(modifier = Modifier.fillMaxSize().background(Color.White)) {
                                if (thumb != null) {
                                    Image(
                                        bitmap = thumb.asImageBitmap(),
                                        contentDescription = "Thumbnail ${idx + 1}",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                                Surface(
                                    color = Color.Black.copy(alpha = 0.65f),
                                    shape = RoundedCornerShape(6.dp),
                                    modifier = Modifier.align(Alignment.BottomCenter).padding(4.dp)
                                ) {
                                    Text(
                                        "${idx + 1}",
                                        color = Color.White,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Jump to page dialog
    if (showJumpDialog && pageCount > 1) {
        var target by remember { mutableFloatStateOf((currentPage + 1).toFloat()) }
        AlertDialog(
            onDismissRequest = { showJumpDialog = false },
            title = { Text("Go to Page ${target.toInt()}") },
            text = {
                Slider(
                    value = target,
                    onValueChange = { target = it },
                    valueRange = 1f..pageCount.toFloat(),
                    steps = (pageCount - 2).coerceAtLeast(0)
                )
            },
            confirmButton = {
                Button(onClick = {
                    showJumpDialog = false
                    scope.launch { listState.animateScrollToItem((target.toInt() - 1).coerceIn(0, pageCount - 1)) }
                }) { Text("Jump") }
            },
            dismissButton = { TextButton(onClick = { showJumpDialog = false }) { Text("Cancel") } }
        )
    }
}
