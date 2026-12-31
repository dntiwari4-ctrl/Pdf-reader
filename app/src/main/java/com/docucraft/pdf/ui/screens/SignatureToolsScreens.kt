package com.docucraft.pdf.ui.screens

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.docucraft.pdf.core.FileUtils
import com.docucraft.pdf.core.PdfRendererEngine
import com.docucraft.pdf.core.PdfSignatureEngine
import com.docucraft.pdf.core.PdfSignatureVerifier
import com.docucraft.pdf.data.AppRepository
import com.docucraft.pdf.data.DocCategory
import com.docucraft.pdf.data.SavedCertInfo
import com.docucraft.pdf.data.SignatureStatus
import com.docucraft.pdf.data.SignatureVerificationResult
import com.docucraft.pdf.ui.components.ColorDotPicker
import com.docucraft.pdf.ui.components.ErrorBanner
import com.docucraft.pdf.ui.components.FileSelectorCard
import com.docucraft.pdf.ui.components.ProcessingCard
import com.docucraft.pdf.ui.components.ResultSuccessCard
import com.docucraft.pdf.ui.components.SignaturePadBox
import com.docucraft.pdf.ui.components.SignaturePadController
import com.docucraft.pdf.ui.components.ToolTopBar
import com.docucraft.pdf.ui.theme.BrandCrimson
import com.docucraft.pdf.ui.theme.BrandIndigo
import com.docucraft.pdf.ui.theme.CautionAmber
import com.docucraft.pdf.ui.theme.CautionAmberSoft
import com.docucraft.pdf.ui.theme.ToolTeal
import com.docucraft.pdf.ui.theme.VerifiedEmerald
import com.docucraft.pdf.ui.theme.VerifiedEmeraldSoft
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun SignPdfScreen(
    repository: AppRepository,
    initialFile: File?,
    onPickFile: () -> Unit,
    onBack: () -> Unit,
    onFileCreated: (File, Int, DocCategory) -> Unit,
    onOpenPdf: (File) -> Unit,
    onOpenVerify: (File) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var selectedPdf by remember(initialFile) { mutableStateOf(initialFile) }
    var pageCount by remember { mutableIntStateOf(1) }
    var targetPage by remember { mutableIntStateOf(1) }
    var posX by remember { mutableFloatStateOf(0.50f) }
    var posY by remember { mutableFloatStateOf(0.76f) }

    var savedCerts by remember { mutableStateOf(repository.getSavedCertificates()) }
    var selectedCert by remember { mutableStateOf(savedCerts.firstOrNull()) }
    var certPassword by remember { mutableStateOf("") }
    var importedP12File by remember { mutableStateOf<File?>(null) }

    var signerName by remember { mutableStateOf(selectedCert?.displayName ?: "") }
    var reason by remember { mutableStateOf("I approve this document") }
    var location by remember { mutableStateOf("") }
    var includeVisual by remember { mutableStateOf(true) }
    var showStampDetails by remember { mutableStateOf(true) }
    var useHandwritten by remember { mutableStateOf(true) }
    var inkColor by remember { mutableStateOf(Color(0xFF142252)) }
    val sigController = remember { SignaturePadController() }

    var showCreateCertDialog by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var signedFile by remember { mutableStateOf<File?>(null) }

    val p12Picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            scope.launch(Dispatchers.IO) {
                runCatching {
                    FileUtils.copyUriToFile(context, uri, repository.workCacheDir)
                }.onSuccess { copied ->
                    withContext(Dispatchers.Main) {
                        importedP12File = copied
                        selectedCert = null
                        errorMsg = null
                    }
                }.onFailure { err ->
                    withContext(Dispatchers.Main) { errorMsg = err.message }
                }
            }
        }
    }

    LaunchedEffect(selectedPdf) {
        val f = selectedPdf ?: return@LaunchedEffect
        withContext(Dispatchers.IO) {
            runCatching { PdfRendererEngine(f).use { it.pageCount } }
                .onSuccess { count ->
                    pageCount = count.coerceAtLeast(1)
                    targetPage = count.coerceAtLeast(1)
                }
        }
    }

    val activeCertFile = importedP12File ?: selectedCert?.let { File(it.filePath) }

    Scaffold(
        topBar = {
            ToolTopBar(
                title = "Add Digital Signature",
                subtitle = "Real PKCS#7 / CMS cryptographic signature + visual stamp",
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
                    selectedFile = selectedPdf,
                    placeholderTitle = "Select PDF to sign",
                    placeholderSubtitle = "Signs incrementally using SHA-256 + RSA PKCS#7",
                    accentColor = VerifiedEmerald,
                    extraBadge = if (selectedPdf != null) "$pageCount page${if (pageCount == 1) "" else "s"}" else null,
                    onPick = onPickFile
                )
            }

            // Step 1: Certificate
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("1. Signing Certificate", style = MaterialTheme.typography.titleMedium)
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                OutlinedButton(
                                    onClick = { showCreateCertDialog = true },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                ) {
                                    Icon(Icons.Rounded.Add, null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Create")
                                }
                                OutlinedButton(
                                    onClick = { p12Picker.launch(arrayOf("*/*")) },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                ) {
                                    Icon(Icons.Rounded.UploadFile, null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(".p12")
                                }
                            }
                        }

                        if (savedCerts.isEmpty() && importedP12File == null) {
                            Surface(
                                color = BrandIndigo.copy(alpha = 0.08f),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Text(
                                    "Tap 'Create' to generate a free RSA-2048 X.509 certificate stored securely on your device, or import an existing .p12 / .pfx file.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.padding(12.dp)
                                )
                            }
                        }

                        savedCerts.forEach { cert ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(
                                        if (selectedCert?.id == cert.id && importedP12File == null)
                                            VerifiedEmerald.copy(alpha = 0.1f)
                                        else MaterialTheme.colorScheme.background
                                    )
                                    .clickable {
                                        selectedCert = cert
                                        importedP12File = null
                                        if (signerName.isBlank()) signerName = cert.displayName
                                    }
                                    .padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(
                                    selected = selectedCert?.id == cert.id && importedP12File == null,
                                    onClick = {
                                        selectedCert = cert
                                        importedP12File = null
                                        if (signerName.isBlank()) signerName = cert.displayName
                                    }
                                )
                                Icon(Icons.Rounded.Key, null, tint = BrandIndigo, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Column {
                                    Text(cert.displayName, style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        cert.organization.ifBlank { cert.email.ifBlank { "On-device RSA-2048" } },
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }

                        importedP12File?.let { file ->
                            Surface(
                                color = BrandIndigo.copy(alpha = 0.1f),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Text(
                                    "Imported PKCS#12: ${file.name}",
                                    style = MaterialTheme.typography.labelLarge,
                                    modifier = Modifier.fillMaxWidth().padding(10.dp)
                                )
                            }
                        }

                        if (activeCertFile != null) {
                            OutlinedTextField(
                                value = certPassword,
                                onValueChange = { certPassword = it },
                                label = { Text("Certificate Password") },
                                visualTransformation = PasswordVisualTransformation(),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }

            // Step 2: Signature Details
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("2. Signature Details", style = MaterialTheme.typography.titleMedium)
                        OutlinedTextField(
                            value = signerName,
                            onValueChange = { signerName = it },
                            label = { Text("Signer Name") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = reason,
                            onValueChange = { reason = it },
                            label = { Text("Reason (e.g. Approved, Witnessed)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = location,
                            onValueChange = { location = it },
                            label = { Text("Location (optional)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            // Step 3: Visual Appearance
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("3. Visible Signature Stamp", style = MaterialTheme.typography.titleMedium)
                            Switch(checked = includeVisual, onCheckedChange = { includeVisual = it })
                        }

                        if (includeVisual) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilterChip(
                                    selected = useHandwritten,
                                    onClick = { useHandwritten = true },
                                    label = { Text("Draw Signature") }
                                )
                                FilterChip(
                                    selected = !useHandwritten,
                                    onClick = { useHandwritten = false },
                                    label = { Text("Typed Style") }
                                )
                            }

                            if (useHandwritten) {
                                SignaturePadBox(controller = sigController, inkColor = inkColor)
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    ColorDotPicker(
                                        colors = listOf(Color(0xFF142252), Color(0xFF111827), BrandCrimson, VerifiedEmerald),
                                        selected = inkColor,
                                        onSelect = { inkColor = it }
                                    )
                                    Row {
                                        TextButton(onClick = { sigController.undo() }) { Text("Undo") }
                                        TextButton(onClick = { sigController.clear() }) { Text("Clear") }
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Show signer, date & reason badge", style = MaterialTheme.typography.bodyMedium)
                                Switch(checked = showStampDetails, onCheckedChange = { showStampDetails = it })
                            }

                            if (pageCount > 1) {
                                Text("Page: $targetPage of $pageCount", style = MaterialTheme.typography.labelLarge)
                                Slider(
                                    value = targetPage.toFloat(),
                                    onValueChange = { targetPage = it.toInt() },
                                    valueRange = 1f..pageCount.toFloat(),
                                    steps = (pageCount - 2).coerceAtLeast(0)
                                )
                            }

                            Text("Horizontal position (${(posX * 100).toInt()}%)", style = MaterialTheme.typography.labelMedium)
                            Slider(value = posX, onValueChange = { posX = it }, valueRange = 0.04f..0.58f)
                            Text("Vertical position (${(posY * 100).toInt()}%)", style = MaterialTheme.typography.labelMedium)
                            Slider(value = posY, onValueChange = { posY = it }, valueRange = 0.05f..0.84f)
                        }
                    }
                }
            }

            item {
                Button(
                    enabled = selectedPdf != null && activeCertFile != null && certPassword.isNotBlank() && !busy,
                    onClick = {
                        val pdf = selectedPdf ?: return@Button
                        val cert = activeCertFile ?: return@Button
                        busy = true
                        errorMsg = null
                        signedFile = null
                        val drawnBmp: Bitmap? = if (includeVisual && useHandwritten && !sigController.isEmpty) {
                            sigController.exportBitmap()
                        } else null

                        scope.launch(Dispatchers.IO) {
                            val outName = FileUtils.timestampName("${FileUtils.stripExtension(pdf.name)}_signed", "pdf")
                            val outFile = FileUtils.makeUniqueFile(repository.docsDir, outName)
                            val req = PdfSignatureEngine.SignRequest(
                                inputPdf = pdf,
                                outputPdf = outFile,
                                p12File = cert,
                                p12Password = certPassword,
                                signerName = signerName,
                                reason = reason,
                                location = location,
                                pageIndex = (targetPage - 1).coerceAtLeast(0),
                                rectLeftFraction = posX,
                                rectTopFraction = posY,
                                includeVisualAppearance = includeVisual,
                                handwrittenSignature = drawnBmp,
                                showStampDetails = showStampDetails
                            )
                            val res = PdfSignatureEngine.signPdf(req)
                            drawnBmp?.recycle()
                            withContext(Dispatchers.Main) {
                                busy = false
                                res.onSuccess { file ->
                                    signedFile = file
                                    onFileCreated(file, pageCount, DocCategory.SIGNED)
                                }.onFailure { err ->
                                    errorMsg = err.message ?: "Signing failed. Check certificate password."
                                }
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = VerifiedEmerald),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Rounded.Draw, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Sign PDF Cryptographically")
                }
            }

            if (busy) item { ProcessingCard("Computing SHA-256 digest & embedding PKCS#7 signature...") }
            errorMsg?.let { item { ErrorBanner(it) } }
            signedFile?.let { file ->
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        ResultSuccessCard(
                            title = "PDF Digitally Signed",
                            details = "CMS/PKCS#7 detached signature embedded",
                            outputFile = file,
                            onOpen = { onOpenPdf(file) },
                            onShare = { FileUtils.shareFile(context, file) }
                        )
                        OutlinedButton(
                            onClick = { onOpenVerify(file) },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Rounded.VerifiedUser, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Verify This Signature Now")
                        }
                    }
                }
            }
        }
    }

    if (showCreateCertDialog) {
        CreateCertDialog(
            onDismiss = { showCreateCertDialog = false },
            onCreate = { name, email, org, pass ->
                showCreateCertDialog = false
                busy = true
                errorMsg = null
                scope.launch(Dispatchers.IO) {
                    val res = PdfSignatureEngine.createSelfSignedCertificate(
                        outputDir = repository.certsDir,
                        fullName = name,
                        email = email,
                        organization = org,
                        password = pass
                    )
                    withContext(Dispatchers.Main) {
                        busy = false
                        res.onSuccess { info ->
                            repository.saveCertificate(info)
                            savedCerts = repository.getSavedCertificates()
                            selectedCert = info
                            importedP12File = null
                            certPassword = pass
                            signerName = info.displayName
                        }.onFailure { err ->
                            errorMsg = err.message ?: "Failed to create certificate."
                        }
                    }
                }
            }
        )
    }
}

@Composable
private fun CreateCertDialog(
    onDismiss: () -> Unit,
    onCreate: (name: String, email: String, org: String, password: String) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var org by remember { mutableStateOf("") }
    var pass by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Create Signing Certificate") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Generates an RSA-2048 X.509 certificate valid for 3 years, stored locally in an encrypted PKCS#12 keystore.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Full Name *") }, singleLine = true)
                OutlinedTextField(value = email, onValueChange = { email = it }, label = { Text("Email (optional)") }, singleLine = true)
                OutlinedTextField(value = org, onValueChange = { org = it }, label = { Text("Organization (optional)") }, singleLine = true)
                OutlinedTextField(
                    value = pass,
                    onValueChange = { pass = it },
                    label = { Text("Keystore Password (min 4 chars) *") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true
                )
            }
        },
        confirmButton = {
            Button(
                enabled = name.isNotBlank() && pass.length >= 4,
                onClick = { onCreate(name, email, org, pass) }
            ) { Text("Generate") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
fun VerifySignatureScreen(
    initialFile: File?,
    onPickFile: () -> Unit,
    onBack: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var selectedPdf by remember(initialFile) { mutableStateOf(initialFile) }
    var busy by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var results by remember { mutableStateOf<List<SignatureVerificationResult>?>(null) }

    LaunchedEffect(selectedPdf) {
        val file = selectedPdf ?: return@LaunchedEffect
        busy = true
        errorMsg = null
        results = null
        withContext(Dispatchers.IO) {
            val res = PdfSignatureVerifier.verifySignatures(file)
            withContext(Dispatchers.Main) {
                busy = false
                res.onSuccess { results = it }
                    .onFailure { errorMsg = it.message ?: "Failed to inspect signatures." }
            }
        }
    }

    Scaffold(
        topBar = {
            ToolTopBar(
                title = "Verify Digital Signature",
                subtitle = "Cryptographic CMS/PKCS#7 & tampering inspector",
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
                    selectedFile = selectedPdf,
                    placeholderTitle = "Select a signed PDF to verify",
                    placeholderSubtitle = "Validates SHA-256 digest, ByteRange coverage & X.509 cert",
                    icon = Icons.Rounded.VerifiedUser,
                    accentColor = ToolTeal,
                    onPick = onPickFile
                )
            }

            if (busy) item { ProcessingCard("Verifying cryptographic signatures...") }
            errorMsg?.let { item { ErrorBanner(it) } }

            results?.let { list ->
                if (list.isEmpty()) {
                    item {
                        Card(
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Icon(Icons.Rounded.WarningAmber, null, tint = CautionAmber, modifier = Modifier.size(36.dp))
                                Spacer(Modifier.height(8.dp))
                                Text("No Digital Signatures Found", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    "This PDF does not contain any embedded PKCS#7 / CMS cryptographic signatures.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                } else {
                    items(list) { sig ->
                        SignatureResultCard(sig)
                    }
                }
            }
        }
    }
}

@Composable
private fun SignatureResultCard(sig: SignatureVerificationResult) {
    val (bg, fg, icon) = when (sig.overallStatus) {
        SignatureStatus.VALID, SignatureStatus.VALID_SELF_SIGNED ->
            Triple(VerifiedEmeraldSoft, VerifiedEmerald, Icons.Rounded.CheckCircle)
        SignatureStatus.MODIFIED_AFTER_SIGNING, SignatureStatus.EXPIRED ->
            Triple(CautionAmberSoft, CautionAmber, Icons.Rounded.WarningAmber)
        SignatureStatus.INVALID ->
            Triple(Color(0xFFFEE2E2), Color(0xFFDC2626), Icons.Rounded.ErrorOutline)
    }

    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.5.dp, fg.copy(alpha = 0.45f))
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(bg)
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(icon, null, tint = fg, modifier = Modifier.size(28.dp))
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(sig.overallStatus.label, style = MaterialTheme.typography.titleMedium, color = fg, fontWeight = FontWeight.Bold)
                    Text("Field: ${sig.fieldName} • Signed by ${sig.signerName}", style = MaterialTheme.typography.bodyMedium, color = Color(0xFF1E293B))
                }
            }
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                sig.errorMessage?.let { ErrorBanner(it) }
                InfoRow("Cryptographic Integrity", if (sig.signatureValid) "PASS — Digest matches" else "FAIL — Invalid digest")
                InfoRow("Whole Document Covered", if (sig.coversWholeDocument) "YES — No post-sign edits" else "NO — Modified after signing")
                InfoRow("Certificate Status", when {
                    !sig.certificateValidNow -> "Expired / Not yet valid"
                    sig.certificateSelfSigned -> "Valid (Self-Signed)"
                    else -> "Valid (CA Issued)"
                })
                InfoRow("Signing Time", sig.signingTime)
                if (sig.reason.isNotBlank()) InfoRow("Reason", sig.reason)
                if (sig.location.isNotBlank()) InfoRow("Location", sig.location)
                if (sig.organization.isNotBlank()) InfoRow("Organization", sig.organization)
                if (sig.email.isNotBlank()) InfoRow("Email", sig.email)
                InfoRow("SubFilter", sig.subFilter)
                if (sig.algorithm.isNotBlank()) InfoRow("Algorithm", "${sig.algorithm}${if (sig.keySizeBits > 0) " (${sig.keySizeBits}-bit)" else ""}")
                if (sig.validFrom.isNotBlank()) InfoRow("Valid Window", "${sig.validFrom} → ${sig.validTo}")
                if (sig.serialNumber.isNotBlank()) InfoRow("Serial Number", sig.serialNumber, mono = true)
                if (sig.sha256Fingerprint.isNotBlank()) InfoRow("SHA-256 Fingerprint", sig.sha256Fingerprint, mono = true)
            }
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String, mono: Boolean = false) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            value,
            style = MaterialTheme.typography.bodyMedium.copy(
                fontFamily = if (mono) FontFamily.Monospace else FontFamily.Default
            ),
            fontWeight = FontWeight.Medium
        )
    }
}
