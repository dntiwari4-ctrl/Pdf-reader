# DocuCraft PDF — Android PDF Reader, Editor & Signature Suite

A modern, privacy-first, **100% on-device** Android PDF reader, editor, converter, and cryptographic signature suite built with **Kotlin**, **Jetpack Compose**, **Material 3**, **PDFBox-Android**, **BouncyCastle**, and **ML Kit Document Scanner**.

No cloud uploads. No subscriptions. All documents, passwords, and private signing keys stay strictly on the user's device.

## Features

| Category | Features |
|---|---|
| **Read & View** | Smooth continuous scrolling (`PdfRenderer`), pinch-to-zoom, Day / Sepia / Night reading modes, in-PDF full-text search with snippets, page thumbnails sheet, bookmarks, page jump slider, **Read Aloud (TTS)**, Print (`PrintManager`), Share (`FileProvider`), and encrypted PDF prompt |
| **Edit & Annotate** | Freehand ink drawing, insert text, highlight, outline rectangles, blackout redaction, preset stamps (`APPROVED`, `CONFIDENTIAL`, `DRAFT`, `PAID`, `VERIFIED`), undo/clear, and permanent PDF flattening |
| **Digital Signatures** | Create on-device **RSA-2048 X.509** certificates (`.p12`) or import existing `.p12`/`.pfx` files, draw handwritten signature on a smooth Bezier pad (or typed style), embed real detached **CMS / PKCS#7 (`adbe.pkcs7.detached`)** signatures incrementally |
| **Verify Signatures** | Inspect every signature dictionary, verify SHA-256 cryptographic integrity, check `/ByteRange` whole-document coverage (tamper detection), validity window, self-signed vs CA status, key size, algorithm, serial number, and SHA-256 fingerprint |
| **Security** | **Unlock Password** (remove encryption with valid password) & **Protect / Lock PDF** (AES-128 encryption with user/owner passwords & granular permissions) |
| **Compress** | Smart image downscaling + JPEG recompression (Light / Balanced / High / Extreme), metadata stripping, and optional Deep Rasterize mode with before/after size comparison |
| **Scan to PDF** | **ML Kit Document Scanner** (auto edge detection & perspective crop on GMS devices) plus built-in Camera/Gallery capture with `Original`, `Magic Color`, `Grayscale`, and `B&W Crisp` filters |
| **Convert** | **Image to PDF** (reorder, rotate, A4/Letter/Legal/Fit, margins, quality), **PDF to Image** (PNG/JPEG, 72/150/300 DPI, Gallery & ZIP export), **PDF to Word (`.docx`)** (valid OOXML with headings, page breaks & optional visual snapshot mode), **Word (`.docx` / `.txt` / `.md`) to PDF** (headings, bold/italic, lists, tables & inline images) |
| **Organize & More** | Merge PDFs, Split PDF (extract ranges or every N pages into ZIP), Organize Pages (rotate, reorder, delete), Watermark, Page Numbers, Metadata Viewer/Editor, Extract Text (copy/export `.txt`), and built-in Sample PDF generator |

## Project Structure

```
app/src/main/java/com/docucraft/pdf/
├── DocuCraftApp.kt              # Initializes PDFBox resources & BouncyCastle provider
├── MainActivity.kt              # Navigation, 4-tab scaffold, deep links & file pickers
├── data/
│   ├── Models.kt                # Domain models, enums & navigation routes
│   └── AppRepository.kt         # Recents, library, bookmarks, saved certs & settings
├── core/
│   ├── FileUtils.kt             # SAF copy, naming, formatting, FileProvider & MediaStore
│   ├── PdfRendererEngine.kt     # Thread-safe PdfRenderer + reading filters + printing
│   ├── PdfSecurityEngine.kt     # Unlock & AES-128 Protect with permissions
│   ├── PdfCompressEngine.kt     # Smart image recompression + rasterize mode
│   ├── PdfSignatureEngine.kt    # X.509 cert gen, .p12 import & PKCS#7 detached signing
│   ├── PdfSignatureVerifier.kt  # Cryptographic signature & tamper verification
│   ├── PdfToolsEngine.kt        # Merge, split, organize, annotate, watermark, metadata, text
│   ├── PdfConversionEngine.kt   # Image <-> PDF & scan enhancement filters
│   ├── PdfToWordEngine.kt       # Lightweight OOXML .docx generator
│   └── WordToPdfEngine.kt       # Pure Kotlin/DOM .docx / .txt / .md -> PDF renderer
└── ui/
    ├── theme/Theme.kt           # Material 3 light & dark themes
    ├── components/CommonComponents.kt
    └── screens/
        ├── HomeScreen.kt
        ├── ToolsScreen.kt
        ├── LibraryScreen.kt
        ├── SettingsScreen.kt
        ├── PdfReaderScreen.kt
        ├── PdfEditorScreen.kt
        ├── SecurityToolsScreens.kt
        ├── SignatureToolsScreens.kt
        ├── ConversionToolsScreens.kt
        └── UtilityToolsScreens.kt
```

## Build & Test

Requires JDK 17+ and Android SDK (`compileSdk 36`, `targetSdk 36` / Android 16+, `minSdk 24`).

```bash
# Run JVM unit tests (covers engines, DOCX round-trip & PKCS#7 sign/verify)
gradle testDebugUnitTest

# Build debug APK
gradle assembleDebug

# Build Android 16+ release APK (set DOCUCRAFT_KEYSTORE_* env vars for your own keystore)
gradle assembleRelease
```

Output APKs:
- Release: `app/build/outputs/apk/release/app-release.apk`
- Debug: `app/build/outputs/apk/debug/app-debug.apk`
