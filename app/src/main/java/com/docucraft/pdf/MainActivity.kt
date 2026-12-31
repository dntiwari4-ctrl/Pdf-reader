package com.docucraft.pdf

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import com.docucraft.pdf.core.FileUtils
import com.docucraft.pdf.core.PdfSecurityEngine
import com.docucraft.pdf.core.PdfToolsEngine
import com.docucraft.pdf.data.AppRepository
import com.docucraft.pdf.data.DocCategory
import com.docucraft.pdf.data.RecentDocument
import com.docucraft.pdf.data.ToolRoute
import com.docucraft.pdf.ui.screens.CompressPdfScreen
import com.docucraft.pdf.ui.screens.ExtractTextScreen
import com.docucraft.pdf.ui.screens.HomeScreen
import com.docucraft.pdf.ui.screens.ImageToPdfScreen
import com.docucraft.pdf.ui.screens.LibraryScreen
import com.docucraft.pdf.ui.screens.MergePdfScreen
import com.docucraft.pdf.ui.screens.MetadataScreen
import com.docucraft.pdf.ui.screens.OrganizePagesScreen
import com.docucraft.pdf.ui.screens.PageNumbersScreen
import com.docucraft.pdf.ui.screens.PdfEditorScreen
import com.docucraft.pdf.ui.screens.PdfReaderScreen
import com.docucraft.pdf.ui.screens.PdfToImageScreen
import com.docucraft.pdf.ui.screens.PdfToWordScreen
import com.docucraft.pdf.ui.screens.ProtectPdfScreen
import com.docucraft.pdf.ui.screens.ScanToPdfScreen
import com.docucraft.pdf.ui.screens.SettingsScreen
import com.docucraft.pdf.ui.screens.SignPdfScreen
import com.docucraft.pdf.ui.screens.SplitPdfScreen
import com.docucraft.pdf.ui.screens.ToolsScreen
import com.docucraft.pdf.ui.screens.UnlockPdfScreen
import com.docucraft.pdf.ui.screens.VerifySignatureScreen
import com.docucraft.pdf.ui.screens.WatermarkScreen
import com.docucraft.pdf.ui.screens.WordToPdfScreen
import com.docucraft.pdf.ui.theme.DocuCraftTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

class MainActivity : ComponentActivity() {

    private var pendingIncomingUri by mutableStateOf<Uri?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        pendingIncomingUri = extractIncomingUri(intent)

        setContent {
            val repository = remember { AppRepository(applicationContext) }
            DocuCraftRoot(
                repository = repository,
                incomingUri = pendingIncomingUri,
                onIncomingHandled = { pendingIncomingUri = null }
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        extractIncomingUri(intent)?.let { pendingIncomingUri = it }
    }

    private fun extractIncomingUri(intent: Intent?): Uri? {
        if (intent == null) return null
        return when (intent.action) {
            Intent.ACTION_VIEW -> intent.data
            Intent.ACTION_SEND -> {
                @Suppress("DEPRECATION")
                intent.getParcelableExtra(Intent.EXTRA_STREAM)
            }
            else -> null
        }
    }
}

private data class BottomNavTab(
    val route: ToolRoute,
    val label: String,
    val icon: ImageVector
)

@Composable
private fun DocuCraftRoot(
    repository: AppRepository,
    incomingUri: Uri?,
    onIncomingHandled: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var settings by remember { mutableStateOf(repository.getSettings()) }
    var recentDocs by remember { mutableStateOf(repository.getRecentDocuments()) }
    var libraryFiles by remember { mutableStateOf(repository.getLibraryFiles()) }
    var certificates by remember { mutableStateOf(repository.getSavedCertificates()) }
    var storageBytes by remember { mutableLongStateOf(repository.getStorageUsedBytes()) }

    val backStack = remember { mutableStateListOf(ToolRoute.HOME) }
    val currentRoute = backStack.lastOrNull() ?: ToolRoute.HOME
    var activeFile by remember { mutableStateOf<File?>(null) }

    fun refreshData() {
        recentDocs = repository.getRecentDocuments()
        libraryFiles = repository.getLibraryFiles()
        certificates = repository.getSavedCertificates()
        storageBytes = repository.getStorageUsedBytes()
    }

    fun navigateTo(route: ToolRoute, file: File? = null) {
        if (file != null) activeFile = file
        val topTabs = setOf(ToolRoute.HOME, ToolRoute.TOOLS, ToolRoute.LIBRARY, ToolRoute.SETTINGS)
        if (route in topTabs) {
            backStack.clear()
            backStack.add(route)
        } else {
            if (backStack.lastOrNull() != route) {
                backStack.add(route)
            }
        }
    }

    fun navigateBack() {
        if (backStack.size > 1) {
            backStack.removeAt(backStack.lastIndex)
        }
    }

    fun recordOutputFile(file: File, pageCount: Int, category: DocCategory) {
        val doc = RecentDocument(
            id = UUID.randomUUID().toString(),
            name = file.name,
            path = file.absolutePath,
            sizeBytes = file.length(),
            pageCount = pageCount,
            lastOpenedMs = System.currentTimeMillis(),
            category = category,
            isPasswordProtected = category == DocCategory.SECURITY && file.name.contains("protected", true),
            isSigned = category == DocCategory.SIGNED
        )
        repository.recordRecent(doc)
        refreshData()
    }

    fun handleIncomingFile(uri: Uri, targetRoute: ToolRoute? = null) {
        scope.launch(Dispatchers.IO) {
            runCatching {
                FileUtils.copyUriToFile(context, uri, repository.workCacheDir)
            }.onSuccess { copied ->
                val isDocx = copied.extension.equals("docx", ignoreCase = true) ||
                    copied.extension.equals("txt", ignoreCase = true)
                val encrypted = if (!isDocx) PdfSecurityEngine.isEncrypted(copied) else false
                val route = targetRoute ?: if (isDocx) ToolRoute.WORD_TO_PDF else ToolRoute.READER
                withContext(Dispatchers.Main) {
                    activeFile = copied
                    repository.recordRecent(
                        RecentDocument(
                            id = UUID.randomUUID().toString(),
                            name = copied.name,
                            path = copied.absolutePath,
                            sizeBytes = copied.length(),
                            pageCount = 0,
                            lastOpenedMs = System.currentTimeMillis(),
                            isPasswordProtected = encrypted
                        )
                    )
                    refreshData()
                    navigateTo(route, copied)
                }
            }.onFailure { err ->
                withContext(Dispatchers.Main) {
                    snackbarHostState.showSnackbar(err.message ?: "Unable to open selected file")
                }
            }
        }
    }

    LaunchedEffect(incomingUri) {
        if (incomingUri != null) {
            handleIncomingFile(incomingUri)
            onIncomingHandled()
        }
    }

    var pickerTargetRoute by remember { mutableStateOf<ToolRoute?>(null) }
    val pdfPickerLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        val dest = pickerTargetRoute
        pickerTargetRoute = null
        if (uri != null) {
            handleIncomingFile(uri, dest)
        }
    }

    fun pickPdfFor(route: ToolRoute? = null) {
        pickerTargetRoute = route
        pdfPickerLauncher.launch(arrayOf("application/pdf"))
    }

    fun createSampleAndOpen() {
        scope.launch(Dispatchers.IO) {
            val outFile = FileUtils.makeUniqueFile(repository.docsDir, "DocuCraft_Sample.pdf")
            val res = PdfToolsEngine.createSamplePdf(outFile)
            withContext(Dispatchers.Main) {
                res.onSuccess { file ->
                    recordOutputFile(file, 2, DocCategory.ALL)
                    navigateTo(ToolRoute.READER, file)
                    snackbarHostState.showSnackbar("Sample PDF created & opened!")
                }.onFailure {
                    snackbarHostState.showSnackbar("Failed to generate sample PDF: ${it.message}")
                }
            }
        }
    }

    fun openRecentDoc(doc: RecentDocument) {
        val file = File(doc.path)
        if (!file.exists()) {
            repository.removeRecent(doc.path)
            refreshData()
            scope.launch { snackbarHostState.showSnackbar("File no longer exists.") }
            return
        }
        if (file.extension.equals("pdf", ignoreCase = true)) {
            repository.recordRecent(doc.copy(lastOpenedMs = System.currentTimeMillis()))
            refreshData()
            navigateTo(ToolRoute.READER, file)
        } else {
            FileUtils.openExternalFile(context, file)
        }
    }

    BackHandler(enabled = backStack.size > 1) {
        navigateBack()
    }

    val topTabs = remember {
        listOf(
            BottomNavTab(ToolRoute.HOME, "Home", Icons.Rounded.Home),
            BottomNavTab(ToolRoute.TOOLS, "Tools", Icons.Rounded.GridView),
            BottomNavTab(ToolRoute.LIBRARY, "Library", Icons.Rounded.Folder),
            BottomNavTab(ToolRoute.SETTINGS, "Settings", Icons.Rounded.Settings)
        )
    }
    val showBottomBar = currentRoute in topTabs.map { it.route }

    DocuCraftTheme(themeMode = settings.themeMode) {
        Scaffold(
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                if (showBottomBar) {
                    NavigationBar {
                        topTabs.forEach { tab ->
                            NavigationBarItem(
                                selected = currentRoute == tab.route,
                                onClick = { navigateTo(tab.route) },
                                icon = { Icon(tab.icon, tab.label) },
                                label = { Text(tab.label) }
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .then(if (showBottomBar) Modifier.padding(innerPadding) else Modifier)
            ) {
                when (currentRoute) {
                    ToolRoute.HOME -> HomeScreen(
                        recentDocs = recentDocs,
                        onOpenPdfPicker = { pickPdfFor(ToolRoute.READER) },
                        onCreateSamplePdf = { createSampleAndOpen() },
                        onNavigate = { route ->
                            if (route == ToolRoute.READER) {
                                activeFile = null
                                navigateTo(route)
                            } else {
                                activeFile = null
                                navigateTo(route)
                            }
                        },
                        onOpenDocument = { openRecentDoc(it) },
                        onShareDocument = { FileUtils.shareFile(context, File(it.path)) },
                        onSignDocument = { navigateTo(ToolRoute.SIGN, File(it.path)) },
                        onVerifyDocument = { navigateTo(ToolRoute.VERIFY, File(it.path)) },
                        onDeleteRecent = {
                            repository.removeRecent(it.path)
                            refreshData()
                        }
                    )

                    ToolRoute.TOOLS -> ToolsScreen(
                        onNavigate = { route ->
                            activeFile = null
                            navigateTo(route)
                        },
                        onCreateSamplePdf = { createSampleAndOpen() }
                    )

                    ToolRoute.LIBRARY -> LibraryScreen(
                        files = libraryFiles,
                        onOpen = { openRecentDoc(it) },
                        onShare = { FileUtils.shareFile(context, File(it.path)) },
                        onSign = { navigateTo(ToolRoute.SIGN, File(it.path)) },
                        onVerify = { navigateTo(ToolRoute.VERIFY, File(it.path)) },
                        onRename = { doc, newName ->
                            repository.renameLibraryFile(doc.path, newName)
                            refreshData()
                        },
                        onDelete = { doc ->
                            repository.deleteLibraryFile(doc.path)
                            refreshData()
                        }
                    )

                    ToolRoute.SETTINGS -> SettingsScreen(
                        settings = settings,
                        certificates = certificates,
                        storageBytes = storageBytes,
                        onUpdateSettings = { updated ->
                            settings = updated
                            repository.saveSettings(updated)
                        },
                        onDeleteCertificate = { id ->
                            repository.deleteCertificate(id)
                            refreshData()
                        },
                        onClearCache = {
                            repository.clearCache()
                            scope.launch { snackbarHostState.showSnackbar("Temporary cache cleared") }
                        }
                    )

                    ToolRoute.READER -> PdfReaderScreen(
                        repository = repository,
                        initialFile = activeFile,
                        defaultReadingMode = settings.defaultReadingMode,
                        onPickFile = { pickPdfFor(ToolRoute.READER) },
                        onBack = { navigateBack() },
                        onOpenToolWithFile = { route, file -> navigateTo(route, file) }
                    )

                    ToolRoute.EDITOR -> PdfEditorScreen(
                        repository = repository,
                        initialFile = activeFile,
                        onPickFile = { pickPdfFor(ToolRoute.EDITOR) },
                        onBack = { navigateBack() },
                        onFileCreated = { f, p, c -> recordOutputFile(f, p, c) },
                        onOpenPdf = { f -> navigateTo(ToolRoute.READER, f) }
                    )

                    ToolRoute.COMPRESS -> CompressPdfScreen(
                        repository = repository,
                        initialFile = activeFile,
                        defaultLevel = settings.defaultCompression,
                        onPickFile = { pickPdfFor(ToolRoute.COMPRESS) },
                        onBack = { navigateBack() },
                        onFileCreated = { f, p, c -> recordOutputFile(f, p, c) },
                        onOpenPdf = { f -> navigateTo(ToolRoute.READER, f) }
                    )

                    ToolRoute.UNLOCK -> UnlockPdfScreen(
                        repository = repository,
                        initialFile = activeFile,
                        onPickFile = { pickPdfFor(ToolRoute.UNLOCK) },
                        onBack = { navigateBack() },
                        onFileCreated = { f, p, c -> recordOutputFile(f, p, c) },
                        onOpenPdf = { f -> navigateTo(ToolRoute.READER, f) }
                    )

                    ToolRoute.PROTECT -> ProtectPdfScreen(
                        repository = repository,
                        initialFile = activeFile,
                        onPickFile = { pickPdfFor(ToolRoute.PROTECT) },
                        onBack = { navigateBack() },
                        onFileCreated = { f, p, c -> recordOutputFile(f, p, c) },
                        onOpenPdf = { f -> navigateTo(ToolRoute.READER, f) }
                    )

                    ToolRoute.SCAN -> ScanToPdfScreen(
                        repository = repository,
                        defaultPageSize = settings.defaultPageSize,
                        onBack = { navigateBack() },
                        onFileCreated = { f, p, c -> recordOutputFile(f, p, c) },
                        onOpenPdf = { f -> navigateTo(ToolRoute.READER, f) }
                    )

                    ToolRoute.IMAGE_TO_PDF -> ImageToPdfScreen(
                        repository = repository,
                        defaultPageSize = settings.defaultPageSize,
                        onBack = { navigateBack() },
                        onFileCreated = { f, p, c -> recordOutputFile(f, p, c) },
                        onOpenPdf = { f -> navigateTo(ToolRoute.READER, f) }
                    )

                    ToolRoute.PDF_TO_IMAGE -> PdfToImageScreen(
                        repository = repository,
                        initialFile = activeFile,
                        onPickFile = { pickPdfFor(ToolRoute.PDF_TO_IMAGE) },
                        onBack = { navigateBack() },
                        onFileCreated = { f, p, c -> recordOutputFile(f, p, c) }
                    )

                    ToolRoute.PDF_TO_WORD -> PdfToWordScreen(
                        repository = repository,
                        initialFile = activeFile,
                        onPickFile = { pickPdfFor(ToolRoute.PDF_TO_WORD) },
                        onBack = { navigateBack() },
                        onFileCreated = { f, p, c -> recordOutputFile(f, p, c) }
                    )

                    ToolRoute.WORD_TO_PDF -> WordToPdfScreen(
                        repository = repository,
                        initialFile = activeFile,
                        defaultPageSize = settings.defaultPageSize,
                        onBack = { navigateBack() },
                        onFileCreated = { f, p, c -> recordOutputFile(f, p, c) },
                        onOpenPdf = { f -> navigateTo(ToolRoute.READER, f) }
                    )

                    ToolRoute.SIGN -> SignPdfScreen(
                        repository = repository,
                        initialFile = activeFile,
                        onPickFile = { pickPdfFor(ToolRoute.SIGN) },
                        onBack = { navigateBack() },
                        onFileCreated = { f, p, c -> recordOutputFile(f, p, c) },
                        onOpenPdf = { f -> navigateTo(ToolRoute.READER, f) },
                        onOpenVerify = { f -> navigateTo(ToolRoute.VERIFY, f) }
                    )

                    ToolRoute.VERIFY -> VerifySignatureScreen(
                        initialFile = activeFile,
                        onPickFile = { pickPdfFor(ToolRoute.VERIFY) },
                        onBack = { navigateBack() }
                    )

                    ToolRoute.MERGE -> MergePdfScreen(
                        repository = repository,
                        onBack = { navigateBack() },
                        onFileCreated = { f, p, c -> recordOutputFile(f, p, c) },
                        onOpenPdf = { f -> navigateTo(ToolRoute.READER, f) }
                    )

                    ToolRoute.SPLIT -> SplitPdfScreen(
                        repository = repository,
                        initialFile = activeFile,
                        onPickFile = { pickPdfFor(ToolRoute.SPLIT) },
                        onBack = { navigateBack() },
                        onFileCreated = { f, p, c -> recordOutputFile(f, p, c) },
                        onOpenPdf = { f -> navigateTo(ToolRoute.READER, f) }
                    )

                    ToolRoute.ORGANIZE -> OrganizePagesScreen(
                        repository = repository,
                        initialFile = activeFile,
                        onPickFile = { pickPdfFor(ToolRoute.ORGANIZE) },
                        onBack = { navigateBack() },
                        onFileCreated = { f, p, c -> recordOutputFile(f, p, c) },
                        onOpenPdf = { f -> navigateTo(ToolRoute.READER, f) }
                    )

                    ToolRoute.WATERMARK -> WatermarkScreen(
                        repository = repository,
                        initialFile = activeFile,
                        onPickFile = { pickPdfFor(ToolRoute.WATERMARK) },
                        onBack = { navigateBack() },
                        onFileCreated = { f, p, c -> recordOutputFile(f, p, c) },
                        onOpenPdf = { f -> navigateTo(ToolRoute.READER, f) }
                    )

                    ToolRoute.PAGE_NUMBERS -> PageNumbersScreen(
                        repository = repository,
                        initialFile = activeFile,
                        onPickFile = { pickPdfFor(ToolRoute.PAGE_NUMBERS) },
                        onBack = { navigateBack() },
                        onFileCreated = { f, p, c -> recordOutputFile(f, p, c) },
                        onOpenPdf = { f -> navigateTo(ToolRoute.READER, f) }
                    )

                    ToolRoute.METADATA -> MetadataScreen(
                        repository = repository,
                        initialFile = activeFile,
                        onPickFile = { pickPdfFor(ToolRoute.METADATA) },
                        onBack = { navigateBack() },
                        onFileCreated = { f, p, c -> recordOutputFile(f, p, c) },
                        onOpenPdf = { f -> navigateTo(ToolRoute.READER, f) }
                    )

                    ToolRoute.EXTRACT_TEXT -> ExtractTextScreen(
                        repository = repository,
                        initialFile = activeFile,
                        onPickFile = { pickPdfFor(ToolRoute.EXTRACT_TEXT) },
                        onBack = { navigateBack() },
                        onFileCreated = { f, p, c -> recordOutputFile(f, p, c) }
                    )
                }
            }
        }
    }
}
