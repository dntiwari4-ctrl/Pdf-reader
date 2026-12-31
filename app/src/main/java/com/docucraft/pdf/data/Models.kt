package com.docucraft.pdf.data

enum class DocCategory(val label: String) {
    ALL("All"),
    EDITED("Edited"),
    SIGNED("Signed"),
    CONVERTED("Converted"),
    COMPRESSED("Compressed"),
    SCANNED("Scanned"),
    SECURITY("Security"),
    ORGANIZED("Organized")
}

data class RecentDocument(
    val id: String,
    val name: String,
    val path: String,
    val sizeBytes: Long,
    val pageCount: Int,
    val lastOpenedMs: Long,
    val category: DocCategory = DocCategory.ALL,
    val isPasswordProtected: Boolean = false,
    val isSigned: Boolean = false
)

data class SavedCertInfo(
    val id: String,
    val alias: String,
    val displayName: String,
    val email: String,
    val organization: String,
    val filePath: String,
    val createdAtMs: Long,
    val expiresAtMs: Long
)

enum class ThemeMode(val label: String) {
    SYSTEM("System"),
    LIGHT("Light"),
    DARK("Dark")
}

enum class ReadingMode(val label: String) {
    NORMAL("Day"),
    SEPIA("Sepia"),
    NIGHT("Night")
}

enum class CompressionLevel(
    val label: String,
    val subtitle: String,
    val maxImageDimension: Int,
    val jpegQuality: Int
) {
    LIGHT("Light", "Best quality, slight reduction", 2200, 88),
    BALANCED("Balanced", "Great quality & smaller size", 1600, 72),
    HIGH("High", "Much smaller, crisp text", 1200, 52),
    EXTREME("Extreme", "Smallest possible size", 900, 35)
}

enum class PageSizePreset(val label: String, val widthPt: Float, val heightPt: Float) {
    A4("A4", 595f, 842f),
    LETTER("Letter", 612f, 792f),
    LEGAL("Legal", 612f, 1008f),
    FIT("Fit Image", 0f, 0f)
}

enum class ScanFilter(val label: String) {
    ORIGINAL("Original"),
    MAGIC_COLOR("Magic Color"),
    GRAYSCALE("Grayscale"),
    BLACK_AND_WHITE("B&W Crisp")
}

data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val defaultPageSize: PageSizePreset = PageSizePreset.A4,
    val defaultCompression: CompressionLevel = CompressionLevel.BALANCED,
    val defaultReadingMode: ReadingMode = ReadingMode.NORMAL,
    val defaultAuthorName: String = ""
)

data class SignatureVerificationResult(
    val fieldName: String,
    val signerName: String,
    val reason: String,
    val location: String,
    val signingTime: String,
    val subFilter: String,
    val coversWholeDocument: Boolean,
    val signatureValid: Boolean,
    val certificateValidNow: Boolean,
    val certificateSelfSigned: Boolean,
    val subjectDn: String,
    val issuerDn: String,
    val email: String,
    val organization: String,
    val serialNumber: String,
    val algorithm: String,
    val keySizeBits: Int,
    val validFrom: String,
    val validTo: String,
    val sha256Fingerprint: String,
    val errorMessage: String? = null
) {
    val overallStatus: SignatureStatus
        get() = when {
            errorMessage != null || !signatureValid -> SignatureStatus.INVALID
            !coversWholeDocument -> SignatureStatus.MODIFIED_AFTER_SIGNING
            !certificateValidNow -> SignatureStatus.EXPIRED
            certificateSelfSigned -> SignatureStatus.VALID_SELF_SIGNED
            else -> SignatureStatus.VALID
        }
}

enum class SignatureStatus(val label: String) {
    VALID("Valid Signature"),
    VALID_SELF_SIGNED("Cryptographically Valid (Self-Signed)"),
    MODIFIED_AFTER_SIGNING("Modified After Signing"),
    EXPIRED("Valid, Certificate Expired"),
    INVALID("Invalid / Tampered")
}

data class PdfMetadataInfo(
    val title: String = "",
    val author: String = "",
    val subject: String = "",
    val keywords: String = "",
    val creator: String = "",
    val producer: String = "",
    val creationDate: String = "",
    val modificationDate: String = "",
    val pageCount: Int = 0,
    val fileSizeBytes: Long = 0L,
    val isEncrypted: Boolean = false,
    val signatureCount: Int = 0,
    val pdfVersion: String = "1.7"
)

data class TextSearchHit(
    val pageIndex: Int,
    val snippet: String,
    val matchCount: Int
)

enum class ToolRoute(val route: String) {
    HOME("home"),
    TOOLS("tools"),
    LIBRARY("library"),
    SETTINGS("settings"),
    READER("reader"),
    EDITOR("editor"),
    COMPRESS("compress"),
    UNLOCK("unlock"),
    PROTECT("protect"),
    SCAN("scan"),
    IMAGE_TO_PDF("image_to_pdf"),
    PDF_TO_IMAGE("pdf_to_image"),
    PDF_TO_WORD("pdf_to_word"),
    WORD_TO_PDF("word_to_pdf"),
    SIGN("sign"),
    VERIFY("verify"),
    MERGE("merge"),
    SPLIT("split"),
    ORGANIZE("organize"),
    WATERMARK("watermark"),
    PAGE_NUMBERS("page_numbers"),
    METADATA("metadata"),
    EXTRACT_TEXT("extract_text")
}
