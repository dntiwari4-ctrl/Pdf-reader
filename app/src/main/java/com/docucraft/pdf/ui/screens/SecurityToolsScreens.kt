package com.docucraft.pdf.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Compress
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.docucraft.pdf.core.FileUtils
import com.docucraft.pdf.core.PdfCompressEngine
import com.docucraft.pdf.core.PdfSecurityEngine
import com.docucraft.pdf.data.AppRepository
import com.docucraft.pdf.data.CompressionLevel
import com.docucraft.pdf.data.DocCategory
import com.docucraft.pdf.ui.components.ErrorBanner
import com.docucraft.pdf.ui.components.FileSelectorCard
import com.docucraft.pdf.ui.components.ProcessingCard
import com.docucraft.pdf.ui.components.ResultSuccessCard
import com.docucraft.pdf.ui.components.ToolTopBar
import com.docucraft.pdf.ui.theme.BrandCrimson
import com.docucraft.pdf.ui.theme.CautionAmber
import com.docucraft.pdf.ui.theme.VerifiedEmerald
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun CompressPdfScreen(
    repository: AppRepository,
    initialFile: File?,
    defaultLevel: CompressionLevel,
    onPickFile: () -> Unit,
    onBack: () -> Unit,
    onFileCreated: (File, Int, DocCategory) -> Unit,
    onOpenPdf: (File) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var selectedFile by remember(initialFile) { mutableStateOf(initialFile) }
    var level by remember { mutableStateOf(defaultLevel) }
    var rasterizeMode by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var result by remember { mutableStateOf<PdfCompressEngine.CompressResult?>(null) }

    Scaffold(
        topBar = {
            ToolTopBar(
                title = "Compress PDF",
                subtitle = "Reduce file size locally with smart optimization",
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
                    placeholderTitle = "Select a PDF to compress",
                    placeholderSubtitle = "Shrink images & optimize streams without uploading",
                    accentColor = BrandCrimson,
                    onPick = onPickFile
                )
            }

            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Compression Strength", style = MaterialTheme.typography.titleMedium)
                        CompressionLevel.entries.forEach { option ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { level = option }
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(selected = level == option, onClick = { level = option })
                                Column {
                                    Text(option.label, style = MaterialTheme.typography.titleMedium)
                                    Text(option.subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Deep Rasterize Mode", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    "Re-renders pages as compact JPEGs (best for vector-heavy PDFs, removes selectable text)",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(checked = rasterizeMode, onCheckedChange = { rasterizeMode = it })
                        }
                    }
                }
            }

            item {
                Button(
                    enabled = selectedFile != null && !busy,
                    onClick = {
                        val input = selectedFile ?: return@Button
                        busy = true
                        errorMsg = null
                        result = null
                        scope.launch(Dispatchers.IO) {
                            val outName = FileUtils.timestampName("${FileUtils.stripExtension(input.name)}_compressed", "pdf")
                            val outFile = FileUtils.makeUniqueFile(repository.docsDir, outName)
                            val res = PdfCompressEngine.compressPdf(input, outFile, level, rasterizeMode)
                            withContext(Dispatchers.Main) {
                                busy = false
                                res.onSuccess {
                                    result = it
                                    onFileCreated(it.outputFile, it.pageCount, DocCategory.COMPRESSED)
                                }.onFailure {
                                    errorMsg = it.message ?: "Compression failed."
                                }
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = BrandCrimson),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Rounded.Compress, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Compress PDF Now")
                }
            }

            if (busy) item { ProcessingCard("Compressing pages and optimizing images...") }
            errorMsg?.let { item { ErrorBanner(it) } }
            result?.let { r ->
                item {
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, VerifiedEmerald.copy(alpha = 0.4f))
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column {
                                    Text("Original", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text(FileUtils.formatSize(r.originalBytes), style = MaterialTheme.typography.titleMedium)
                                }
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text("Reduced", style = MaterialTheme.typography.labelMedium, color = VerifiedEmerald)
                                    Text("-${r.reductionPercent}%", style = MaterialTheme.typography.titleLarge, color = VerifiedEmerald, fontWeight = FontWeight.Bold)
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text("Compressed", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text(FileUtils.formatSize(r.compressedBytes), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                }
                            }
                            LinearProgressIndicator(
                                progress = { (1f - r.reductionPercent / 100f).coerceIn(0.05f, 1f) },
                                modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)),
                                color = VerifiedEmerald
                            )
                            Text(
                                "Saved ${FileUtils.formatSize(r.savedBytes)} • ${r.imagesRecompressed} image${if (r.imagesRecompressed == 1) "" else "s"} optimized",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                item {
                    ResultSuccessCard(
                        title = "PDF Compressed",
                        details = "${FileUtils.formatSize(r.originalBytes)} → ${FileUtils.formatSize(r.compressedBytes)}",
                        outputFile = r.outputFile,
                        onOpen = { onOpenPdf(r.outputFile) },
                        onShare = { FileUtils.shareFile(context, r.outputFile) }
                    )
                }
            }
        }
    }
}

@Composable
fun UnlockPdfScreen(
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
    var password by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var unlockedFile by remember { mutableStateOf<File?>(null) }
    var pageCount by remember { mutableStateOf(0) }

    Scaffold(
        topBar = {
            ToolTopBar(
                title = "Unlock PDF Password",
                subtitle = "Remove encryption permanently with the valid password",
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
                    placeholderTitle = "Select a password-protected PDF",
                    placeholderSubtitle = "Enter its open password to create an unlocked copy",
                    icon = Icons.Rounded.Lock,
                    accentColor = CautionAmber,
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
                        Text("Enter Current Password", style = MaterialTheme.typography.titleMedium)
                        OutlinedTextField(
                            value = password,
                            onValueChange = { password = it; errorMsg = null },
                            label = { Text("PDF Password") },
                            singleLine = true,
                            visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                            trailingIcon = {
                                IconButton(onClick = { showPassword = !showPassword }) {
                                    Icon(
                                        if (showPassword) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                        "Toggle visibility"
                                    )
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text(
                            "Note: DocuCraft removes passwords only with the authorized password. Some owner-restricted PDFs unlock with a blank password.",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            item {
                Button(
                    enabled = selectedFile != null && !busy,
                    onClick = {
                        val input = selectedFile ?: return@Button
                        busy = true
                        errorMsg = null
                        unlockedFile = null
                        scope.launch(Dispatchers.IO) {
                            val outName = FileUtils.timestampName("${FileUtils.stripExtension(input.name)}_unlocked", "pdf")
                            val outFile = FileUtils.makeUniqueFile(repository.docsDir, outName)
                            val res = PdfSecurityEngine.unlockPdf(input, password, outFile)
                            withContext(Dispatchers.Main) {
                                busy = false
                                res.onSuccess { pages ->
                                    pageCount = pages
                                    unlockedFile = outFile
                                    onFileCreated(outFile, pages, DocCategory.SECURITY)
                                }.onFailure { err ->
                                    errorMsg = err.message ?: "Failed to unlock PDF."
                                }
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = CautionAmber),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Rounded.LockOpen, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Unlock & Save Copy")
                }
            }

            if (busy) item { ProcessingCard("Decrypting PDF...") }
            errorMsg?.let { item { ErrorBanner(it) } }
            unlockedFile?.let { file ->
                item {
                    ResultSuccessCard(
                        title = "PDF Unlocked",
                        details = "$pageCount page${if (pageCount == 1) "" else "s"} • Password protection removed",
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
fun ProtectPdfScreen(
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
    var userPassword by remember { mutableStateOf("") }
    var ownerPassword by remember { mutableStateOf("") }
    var showPass by remember { mutableStateOf(false) }
    var allowPrint by remember { mutableStateOf(true) }
    var allowCopy by remember { mutableStateOf(false) }
    var allowModify by remember { mutableStateOf(false) }
    var allowAnnotate by remember { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var outputFile by remember { mutableStateOf<File?>(null) }
    var pages by remember { mutableStateOf(0) }

    Scaffold(
        topBar = {
            ToolTopBar(
                title = "Protect / Lock PDF",
                subtitle = "Encrypt with AES-128 & granular permissions",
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
                    placeholderTitle = "Select a PDF to lock",
                    accentColor = BrandCrimson,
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
                        Text("AES-128 Passwords", style = MaterialTheme.typography.titleMedium)
                        OutlinedTextField(
                            value = userPassword,
                            onValueChange = { userPassword = it },
                            label = { Text("Open Password (required to view)") },
                            singleLine = true,
                            visualTransformation = if (showPass) VisualTransformation.None else PasswordVisualTransformation(),
                            trailingIcon = {
                                IconButton(onClick = { showPass = !showPass }) {
                                    Icon(if (showPass) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility, "Show")
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = ownerPassword,
                            onValueChange = { ownerPassword = it },
                            label = { Text("Owner Password (optional)") },
                            singleLine = true,
                            visualTransformation = if (showPass) VisualTransformation.None else PasswordVisualTransformation(),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Permissions", style = MaterialTheme.typography.titleMedium)
                        PermissionToggleRow("Allow Printing", allowPrint) { allowPrint = it }
                        PermissionToggleRow("Allow Copying Text", allowCopy) { allowCopy = it }
                        PermissionToggleRow("Allow Editing Content", allowModify) { allowModify = it }
                        PermissionToggleRow("Allow Annotations / Comments", allowAnnotate) { allowAnnotate = it }
                    }
                }
            }

            item {
                Button(
                    enabled = selectedFile != null && (userPassword.isNotBlank() || ownerPassword.isNotBlank()) && !busy,
                    onClick = {
                        val input = selectedFile ?: return@Button
                        busy = true
                        errorMsg = null
                        outputFile = null
                        scope.launch(Dispatchers.IO) {
                            val outName = FileUtils.timestampName("${FileUtils.stripExtension(input.name)}_protected", "pdf")
                            val target = FileUtils.makeUniqueFile(repository.docsDir, outName)
                            val opts = PdfSecurityEngine.ProtectOptions(
                                userPassword = userPassword,
                                ownerPassword = ownerPassword,
                                allowPrinting = allowPrint,
                                allowCopy = allowCopy,
                                allowModify = allowModify,
                                allowAnnotate = allowAnnotate
                            )
                            val res = PdfSecurityEngine.protectPdf(input, options = opts, outputFile = target)
                            withContext(Dispatchers.Main) {
                                busy = false
                                res.onSuccess { p ->
                                    pages = p
                                    outputFile = target
                                    onFileCreated(target, p, DocCategory.SECURITY)
                                }.onFailure { err ->
                                    errorMsg = err.message ?: "Failed to encrypt PDF."
                                }
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = BrandCrimson),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Rounded.Lock, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Encrypt & Lock PDF")
                }
            }

            if (busy) item { ProcessingCard("Applying AES-128 encryption...") }
            errorMsg?.let { item { ErrorBanner(it) } }
            outputFile?.let { file ->
                item {
                    ResultSuccessCard(
                        title = "PDF Locked",
                        details = "$pages pages • Encrypted with AES-128",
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
private fun PermissionToggleRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge)
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
