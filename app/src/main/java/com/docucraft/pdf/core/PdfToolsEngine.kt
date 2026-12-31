package com.docucraft.pdf.core

import android.graphics.Bitmap
import android.graphics.Color
import com.docucraft.pdf.data.PdfMetadataInfo
import com.docucraft.pdf.data.TextSearchHit
import com.tom_roush.pdfbox.multipdf.PDFMergerUtility
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import com.tom_roush.pdfbox.pdmodel.graphics.state.PDExtendedGraphicsState
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.util.Matrix
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.cos
import kotlin.math.sin

object PdfToolsEngine {

    // --- Edit / Annotation models (normalized 0..1 coordinates from top-left) ---

    sealed class PdfEditAnnotation {
        abstract val pageIndex: Int

        data class TextItem(
            override val pageIndex: Int,
            val text: String,
            val xFraction: Float,
            val yFraction: Float,
            val fontSizePt: Float = 16f,
            val colorArgb: Int = Color.BLACK,
            val isBold: Boolean = false
        ) : PdfEditAnnotation()

        data class InkItem(
            override val pageIndex: Int,
            val points: List<Pair<Float, Float>>, // normalized 0..1
            val strokeWidthPt: Float = 2.5f,
            val colorArgb: Int = Color.rgb(217, 56, 41)
        ) : PdfEditAnnotation()

        data class BoxItem(
            override val pageIndex: Int,
            val left: Float,
            val top: Float,
            val right: Float,
            val bottom: Float,
            val colorArgb: Int = Color.YELLOW,
            val alpha: Float = 0.35f,
            val filled: Boolean = true,
            val strokeWidthPt: Float = 2f
        ) : PdfEditAnnotation()

        data class ImageItem(
            override val pageIndex: Int,
            val bitmap: Bitmap,
            val left: Float,
            val top: Float,
            val widthFraction: Float,
            val heightFraction: Float
        ) : PdfEditAnnotation()
    }

    enum class WatermarkPlacement { DIAGONAL, CENTER, HEADER, FOOTER }
    enum class PageNumberPosition {
        BOTTOM_CENTER, BOTTOM_RIGHT, BOTTOM_LEFT,
        TOP_CENTER, TOP_RIGHT, TOP_LEFT
    }

    data class PagePlanItem(
        val sourcePageIndex: Int,
        val extraRotationDeg: Int = 0
    )

    // --- Merge PDFs ---

    fun mergePdfs(inputFiles: List<File>, outputFile: File): Result<Int> {
        return try {
            require(inputFiles.size >= 2) { "Select at least 2 PDF files to merge." }
            outputFile.parentFile?.mkdirs()
            val merger = PDFMergerUtility().apply {
                destinationFileName = outputFile.absolutePath
                inputFiles.forEach { addSource(it) }
            }
            merger.mergeDocuments(null)
            val pages = PDDocument.load(outputFile).use { it.numberOfPages }
            Result.success(pages)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    // --- Split / Extract Pages ---

    fun parsePageRange(rangeExpr: String, maxPages: Int): List<Int> {
        if (rangeExpr.isBlank()) return (0 until maxPages).toList()
        val result = mutableSetOf<Int>()
        rangeExpr.split(",").map { it.trim() }.filter { it.isNotEmpty() }.forEach { token ->
            if (token.contains("-")) {
                val parts = token.split("-").mapNotNull { it.trim().toIntOrNull() }
                if (parts.size == 2) {
                    val start = parts[0].coerceIn(1, maxPages)
                    val end = parts[1].coerceIn(1, maxPages)
                    val range = if (start <= end) start..end else end..start
                    for (p in range) result.add(p - 1)
                }
            } else {
                token.toIntOrNull()?.let { p ->
                    if (p in 1..maxPages) result.add(p - 1)
                }
            }
        }
        return result.toList().sorted()
    }

    fun extractPagesToPdf(inputFile: File, pageIndices: List<Int>, outputFile: File): Result<Int> {
        return try {
            outputFile.parentFile?.mkdirs()
            PDDocument.load(inputFile).use { src ->
                val valid = pageIndices.filter { it in 0 until src.numberOfPages }
                require(valid.isNotEmpty()) { "No valid pages selected." }
                PDDocument().use { dst ->
                    valid.forEach { idx -> dst.importPage(src.getPage(idx)) }
                    dst.save(outputFile)
                }
                Result.success(valid.size)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun splitEveryNPagesToZip(inputFile: File, chunkSize: Int, outputZip: File): Result<Int> {
        return try {
            val safeChunk = chunkSize.coerceAtLeast(1)
            outputZip.parentFile?.mkdirs()
            val baseName = FileUtils.stripExtension(inputFile.name)
            var partCount = 0
            PDDocument.load(inputFile).use { src ->
                ZipOutputStream(BufferedOutputStream(FileOutputStream(outputZip))).use { zos ->
                    var start = 0
                    while (start < src.numberOfPages) {
                        val end = (start + safeChunk).coerceAtMost(src.numberOfPages)
                        partCount++
                        val entryName = "${baseName}_part${partCount}_p${start + 1}-${end}.pdf"
                        zos.putNextEntry(ZipEntry(entryName))
                        val baos = java.io.ByteArrayOutputStream()
                        PDDocument().use { partDoc ->
                            for (i in start until end) partDoc.importPage(src.getPage(i))
                            partDoc.save(baos)
                        }
                        zos.write(baos.toByteArray())
                        zos.closeEntry()
                        start = end
                    }
                }
            }
            Result.success(partCount)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    // --- Organize / Rotate / Delete / Reorder Pages ---

    fun organizePages(inputFile: File, plan: List<PagePlanItem>, outputFile: File): Result<Int> {
        return try {
            require(plan.isNotEmpty()) { "Document must keep at least 1 page." }
            outputFile.parentFile?.mkdirs()
            PDDocument.load(inputFile).use { src ->
                PDDocument().use { dst ->
                    plan.forEach { item ->
                        if (item.sourcePageIndex in 0 until src.numberOfPages) {
                            val imported = dst.importPage(src.getPage(item.sourcePageIndex))
                            val newRot = (imported.rotation + item.extraRotationDeg) % 360
                            imported.rotation = if (newRot < 0) newRot + 360 else newRot
                        }
                    }
                    dst.save(outputFile)
                    Result.success(dst.numberOfPages)
                }
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    // --- Apply Editor Annotations ---

    fun applyAnnotations(
        inputFile: File,
        annotations: List<PdfEditAnnotation>,
        outputFile: File
    ): Result<Int> {
        return try {
            outputFile.parentFile?.mkdirs()
            PDDocument.load(inputFile).use { doc ->
                val byPage = annotations.groupBy { it.pageIndex }
                byPage.forEach { (pageIdx, items) ->
                    if (pageIdx !in 0 until doc.numberOfPages) return@forEach
                    val page = doc.getPage(pageIdx)
                    val box = page.cropBox ?: page.mediaBox
                    val pw = box.width
                    val ph = box.height

                    PDPageContentStream(
                        doc,
                        page,
                        PDPageContentStream.AppendMode.APPEND,
                        true,
                        true
                    ).use { cs ->
                        items.forEach { ann ->
                            when (ann) {
                                is PdfEditAnnotation.BoxItem -> {
                                    val x = minOf(ann.left, ann.right) * pw
                                    val w = kotlin.math.abs(ann.right - ann.left) * pw
                                    val yTop = minOf(ann.top, ann.bottom) * ph
                                    val h = kotlin.math.abs(ann.bottom - ann.top) * ph
                                    val y = ph - yTop - h

                                    cs.saveGraphicsState()
                                    val gs = PDExtendedGraphicsState().apply {
                                        nonStrokingAlphaConstant = ann.alpha.coerceIn(0.05f, 1f)
                                        strokingAlphaConstant = ann.alpha.coerceIn(0.05f, 1f)
                                    }
                                    cs.setGraphicsStateParameters(gs)
                                    val r = Color.red(ann.colorArgb)
                                    val g = Color.green(ann.colorArgb)
                                    val b = Color.blue(ann.colorArgb)
                                    if (ann.filled) {
                                        cs.setNonStrokingColor(r, g, b)
                                        cs.addRect(x, y, w, h)
                                        cs.fill()
                                    } else {
                                        cs.setStrokingColor(r, g, b)
                                        cs.setLineWidth(ann.strokeWidthPt)
                                        cs.addRect(x, y, w, h)
                                        cs.stroke()
                                    }
                                    cs.restoreGraphicsState()
                                }

                                is PdfEditAnnotation.InkItem -> {
                                    if (ann.points.size >= 2) {
                                        cs.saveGraphicsState()
                                        cs.setStrokingColor(
                                            Color.red(ann.colorArgb),
                                            Color.green(ann.colorArgb),
                                            Color.blue(ann.colorArgb)
                                        )
                                        cs.setLineWidth(ann.strokeWidthPt)
                                        cs.setLineCapStyle(1)
                                        cs.setLineJoinStyle(1)
                                        val first = ann.points.first()
                                        cs.moveTo(first.first * pw, ph - (first.second * ph))
                                        for (i in 1 until ann.points.size) {
                                            val pt = ann.points[i]
                                            cs.lineTo(pt.first * pw, ph - (pt.second * ph))
                                        }
                                        cs.stroke()
                                        cs.restoreGraphicsState()
                                    }
                                }

                                is PdfEditAnnotation.TextItem -> {
                                    val font = if (ann.isBold) PDType1Font.HELVETICA_BOLD else PDType1Font.HELVETICA
                                    val x = ann.xFraction * pw
                                    val y = ph - (ann.yFraction * ph) - ann.fontSizePt * 0.85f
                                    cs.saveGraphicsState()
                                    cs.setNonStrokingColor(
                                        Color.red(ann.colorArgb),
                                        Color.green(ann.colorArgb),
                                        Color.blue(ann.colorArgb)
                                    )
                                    val lines = ann.text.split("\n")
                                    lines.forEachIndexed { lineIdx, raw ->
                                        val safe = sanitizeWinAnsi(raw)
                                        cs.beginText()
                                        cs.setFont(font, ann.fontSizePt)
                                        cs.newLineAtOffset(x, y - lineIdx * (ann.fontSizePt * 1.25f))
                                        cs.showText(safe)
                                        cs.endText()
                                    }
                                    cs.restoreGraphicsState()
                                }

                                is PdfEditAnnotation.ImageItem -> {
                                    val pdImg = LosslessFactory.createFromImage(doc, ann.bitmap)
                                    val x = ann.left * pw
                                    val w = ann.widthFraction * pw
                                    val h = ann.heightFraction * ph
                                    val y = ph - (ann.top * ph) - h
                                    cs.drawImage(pdImg, x, y, w, h)
                                }
                            }
                        }
                    }
                }
                doc.save(outputFile)
                Result.success(doc.numberOfPages)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    // --- Watermark ---

    fun addWatermark(
        inputFile: File,
        outputFile: File,
        text: String,
        fontSize: Float = 44f,
        opacity: Float = 0.25f,
        colorArgb: Int = Color.rgb(180, 30, 30),
        placement: WatermarkPlacement = WatermarkPlacement.DIAGONAL,
        pageRangeExpr: String = ""
    ): Result<Int> {
        return try {
            val safeText = sanitizeWinAnsi(text.trim())
            require(safeText.isNotEmpty()) { "Enter watermark text." }
            outputFile.parentFile?.mkdirs()

            PDDocument.load(inputFile).use { doc ->
                val targets = parsePageRange(pageRangeExpr, doc.numberOfPages).toSet()
                val font = PDType1Font.HELVETICA_BOLD
                val textWidth = font.getStringWidth(safeText) / 1000f * fontSize

                for (i in 0 until doc.numberOfPages) {
                    if (i !in targets) continue
                    val page = doc.getPage(i)
                    val box = page.cropBox ?: page.mediaBox
                    val cx = box.width / 2f
                    val cy = box.height / 2f

                    PDPageContentStream(
                        doc,
                        page,
                        PDPageContentStream.AppendMode.APPEND,
                        true,
                        true
                    ).use { cs ->
                        cs.saveGraphicsState()
                        val gs = PDExtendedGraphicsState().apply {
                            nonStrokingAlphaConstant = opacity.coerceIn(0.05f, 0.9f)
                        }
                        cs.setGraphicsStateParameters(gs)
                        cs.setNonStrokingColor(
                            Color.red(colorArgb),
                            Color.green(colorArgb),
                            Color.blue(colorArgb)
                        )
                        cs.beginText()
                        cs.setFont(font, fontSize)
                        when (placement) {
                            WatermarkPlacement.DIAGONAL -> {
                                val rad = Math.toRadians(45.0)
                                val dx = -(textWidth / 2f) * cos(rad).toFloat()
                                val dy = -(textWidth / 2f) * sin(rad).toFloat()
                                cs.setTextMatrix(Matrix.getRotateInstance(rad, cx + dx, cy + dy))
                            }
                            WatermarkPlacement.CENTER -> {
                                cs.newLineAtOffset(cx - textWidth / 2f, cy)
                            }
                            WatermarkPlacement.HEADER -> {
                                cs.newLineAtOffset(cx - textWidth / 2f, box.height - 42f)
                            }
                            WatermarkPlacement.FOOTER -> {
                                cs.newLineAtOffset(cx - textWidth / 2f, 28f)
                            }
                        }
                        cs.showText(safeText)
                        cs.endText()
                        cs.restoreGraphicsState()
                    }
                }
                doc.save(outputFile)
                Result.success(targets.size)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    // --- Page Numbers ---

    fun addPageNumbers(
        inputFile: File,
        outputFile: File,
        position: PageNumberPosition = PageNumberPosition.BOTTOM_CENTER,
        formatTemplate: String = "Page %d of %d",
        startNumber: Int = 1,
        fontSize: Float = 10f
    ): Result<Int> {
        return try {
            outputFile.parentFile?.mkdirs()
            PDDocument.load(inputFile).use { doc ->
                val total = doc.numberOfPages
                val font = PDType1Font.HELVETICA
                val margin = 28f

                for (i in 0 until total) {
                    val page = doc.getPage(i)
                    val box = page.cropBox ?: page.mediaBox
                    val displayNum = startNumber + i
                    val label = sanitizeWinAnsi(
                        when {
                            formatTemplate.contains("%d") && formatTemplate.indexOf("%d") != formatTemplate.lastIndexOf("%d") ->
                                formatTemplate.format(displayNum, total + startNumber - 1)
                            formatTemplate.contains("%d") ->
                                formatTemplate.format(displayNum)
                            else -> "$displayNum"
                        }
                    )
                    val textW = font.getStringWidth(label) / 1000f * fontSize
                    val x = when (position) {
                        PageNumberPosition.BOTTOM_LEFT, PageNumberPosition.TOP_LEFT -> margin
                        PageNumberPosition.BOTTOM_CENTER, PageNumberPosition.TOP_CENTER -> (box.width - textW) / 2f
                        PageNumberPosition.BOTTOM_RIGHT, PageNumberPosition.TOP_RIGHT -> box.width - margin - textW
                    }
                    val y = when (position) {
                        PageNumberPosition.BOTTOM_LEFT, PageNumberPosition.BOTTOM_CENTER, PageNumberPosition.BOTTOM_RIGHT -> 22f
                        PageNumberPosition.TOP_LEFT, PageNumberPosition.TOP_CENTER, PageNumberPosition.TOP_RIGHT -> box.height - 28f
                    }
                    PDPageContentStream(
                        doc,
                        page,
                        PDPageContentStream.AppendMode.APPEND,
                        true,
                        true
                    ).use { cs ->
                        cs.setNonStrokingColor(80, 88, 102)
                        cs.beginText()
                        cs.setFont(font, fontSize)
                        cs.newLineAtOffset(x, y)
                        cs.showText(label)
                        cs.endText()
                    }
                }
                doc.save(outputFile)
                Result.success(total)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    // --- Extract Text & Search ---

    fun extractText(inputFile: File, password: String? = null): Result<String> {
        return try {
            val doc = if (!password.isNullOrEmpty()) {
                PDDocument.load(inputFile, password)
            } else {
                PDDocument.load(inputFile)
            }
            doc.use {
                val stripper = PDFTextStripper()
                Result.success(stripper.getText(it).trim())
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun searchInPdf(inputFile: File, query: String): Result<List<TextSearchHit>> {
        if (query.isBlank()) return Result.success(emptyList())
        return try {
            val needle = query.trim().lowercase(Locale.getDefault())
            PDDocument.load(inputFile).use { doc ->
                val stripper = PDFTextStripper()
                val hits = mutableListOf<TextSearchHit>()
                for (i in 1..doc.numberOfPages) {
                    stripper.startPage = i
                    stripper.endPage = i
                    val text = stripper.getText(doc)
                    val lower = text.lowercase(Locale.getDefault())
                    val firstIdx = lower.indexOf(needle)
                    if (firstIdx >= 0) {
                        var count = 0
                        var cursor = 0
                        while (true) {
                            val found = lower.indexOf(needle, cursor)
                            if (found < 0) break
                            count++
                            cursor = found + needle.length
                        }
                        val snipStart = (firstIdx - 32).coerceAtLeast(0)
                        val snipEnd = (firstIdx + needle.length + 52).coerceAtMost(text.length)
                        val snippet = text.substring(snipStart, snipEnd)
                            .replace(Regex("\\s+"), " ")
                            .trim()
                        hits.add(TextSearchHit(i - 1, snippet, count))
                    }
                }
                Result.success(hits)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    // --- Metadata Read & Write ---

    fun readMetadata(inputFile: File, password: String? = null): Result<PdfMetadataInfo> {
        return try {
            val doc = if (!password.isNullOrEmpty()) {
                PDDocument.load(inputFile, password)
            } else {
                PDDocument.load(inputFile)
            }
            val fmt = SimpleDateFormat("MMM d, yyyy HH:mm", Locale.getDefault())
            doc.use {
                val info = it.documentInformation
                Result.success(
                    PdfMetadataInfo(
                        title = info.title ?: "",
                        author = info.author ?: "",
                        subject = info.subject ?: "",
                        keywords = info.keywords ?: "",
                        creator = info.creator ?: "",
                        producer = info.producer ?: "",
                        creationDate = info.creationDate?.time?.let { d -> fmt.format(d) } ?: "",
                        modificationDate = info.modificationDate?.time?.let { d -> fmt.format(d) } ?: "",
                        pageCount = it.numberOfPages,
                        fileSizeBytes = inputFile.length(),
                        isEncrypted = it.isEncrypted,
                        signatureCount = it.signatureDictionaries.size,
                        pdfVersion = it.version.toString()
                    )
                )
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun updateMetadata(
        inputFile: File,
        outputFile: File,
        title: String,
        author: String,
        subject: String,
        keywords: String
    ): Result<Unit> {
        return try {
            outputFile.parentFile?.mkdirs()
            PDDocument.load(inputFile).use { doc ->
                val info = doc.documentInformation
                info.title = title
                info.author = author
                info.subject = subject
                info.keywords = keywords
                info.modificationDate = Calendar.getInstance()
                doc.documentInformation = info
                doc.save(outputFile)
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    // --- Sample PDF Generator ---

    fun createSamplePdf(outputFile: File): Result<File> {
        return try {
            outputFile.parentFile?.mkdirs()
            PDDocument().use { doc ->
                val info = doc.documentInformation
                info.title = "DocuCraft PDF Sample Agreement"
                info.author = "DocuCraft PDF Suite"
                info.subject = "Feature Demonstration Document"
                info.keywords = "sample, pdf, signature, compress, word"
                info.creator = "DocuCraft PDF Android"
                info.creationDate = Calendar.getInstance()

                // Page 1
                val page1 = PDPage(PDRectangle.A4)
                doc.addPage(page1)
                PDPageContentStream(doc, page1).use { cs ->
                    // Top header banner
                    cs.setNonStrokingColor(217, 56, 41)
                    cs.addRect(0f, 770f, 595f, 72f)
                    cs.fill()

                    cs.beginText()
                    cs.setNonStrokingColor(255, 255, 255)
                    cs.setFont(PDType1Font.HELVETICA_BOLD, 22f)
                    cs.newLineAtOffset(48f, 800f)
                    cs.showText("DocuCraft PDF - Sample Document")
                    cs.endText()

                    cs.beginText()
                    cs.setNonStrokingColor(255, 220, 216)
                    cs.setFont(PDType1Font.HELVETICA, 10.5f)
                    cs.newLineAtOffset(48f, 782f)
                    cs.showText("On-Device PDF Reader, Editor, Converter & Digital Signature Suite")
                    cs.endText()

                    var y = 720f
                    cs.setNonStrokingColor(20, 25, 38)
                    cs.beginText()
                    cs.setFont(PDType1Font.HELVETICA_BOLD, 15f)
                    cs.newLineAtOffset(48f, y)
                    cs.showText("1. Document Overview")
                    cs.endText()
                    y -= 24f

                    val paragraphs = listOf(
                        "This sample PDF lets you immediately explore every tool inside DocuCraft PDF.",
                        "Try searching for keywords like 'signature', 'security', or 'compression', switching",
                        "to Night or Sepia reading mode, adding annotations, exporting to Word (.docx), or",
                        "signing this document with a real PKCS#7 / CMS cryptographic digital signature.",
                        "",
                        "2. Included Capabilities",
                        "- Read & Search: Fast rendering, pinch-zoom, bookmarks, thumbnails, Read Aloud TTS.",
                        "- Edit & Annotate: Add text, freehand ink, highlights, redaction boxes, and stamps.",
                        "- Security: Lock with AES-128 passwords, unlock password-protected PDFs cleanly.",
                        "- Digital Signatures: Generate RSA-2048 certs, sign visibly, and verify integrity.",
                        "- Conversions: Image to PDF, PDF to Image (PNG/JPEG/ZIP), PDF <-> Word (.docx).",
                        "- Organize: Merge, split, rotate, reorder, delete pages, watermarks, page numbers.",
                        "",
                        "3. Privacy & Offline Guarantee",
                        "All operations run 100% locally on your Android device. No documents, passwords,",
                        "or private signing keys are ever uploaded to an external server."
                    )

                    paragraphs.forEach { line ->
                        if (line.isBlank()) {
                            y -= 12f
                        } else {
                            val isHeading = line.startsWith("2. ") || line.startsWith("3. ")
                            cs.beginText()
                            cs.setFont(if (isHeading) PDType1Font.HELVETICA_BOLD else PDType1Font.HELVETICA, if (isHeading) 14f else 11.2f)
                            cs.setNonStrokingColor(if (isHeading) 20 else 50, if (isHeading) 25 else 58, if (isHeading) 38 else 72)
                            cs.newLineAtOffset(48f, y)
                            cs.showText(line)
                            cs.endText()
                            y -= if (isHeading) 22f else 17f
                        }
                    }

                    // Signature box area
                    cs.setStrokingColor(59, 91, 219)
                    cs.setLineWidth(1.2f)
                    cs.addRect(310f, 120f, 237f, 92f)
                    cs.stroke()
                    cs.beginText()
                    cs.setNonStrokingColor(59, 91, 219)
                    cs.setFont(PDType1Font.HELVETICA_BOLD, 10f)
                    cs.newLineAtOffset(322f, 195f)
                    cs.showText("DIGITAL SIGNATURE ZONE")
                    cs.endText()
                    cs.beginText()
                    cs.setNonStrokingColor(110, 120, 140)
                    cs.setFont(PDType1Font.HELVETICA, 9f)
                    cs.newLineAtOffset(322f, 134f)
                    cs.showText("Use 'Sign PDF' tool to place signature here")
                    cs.endText()

                    // Footer
                    cs.beginText()
                    cs.setNonStrokingColor(130, 138, 152)
                    cs.setFont(PDType1Font.HELVETICA, 9f)
                    cs.newLineAtOffset(48f, 36f)
                    cs.showText("DocuCraft PDF  |  Sample Document  |  Page 1 of 2")
                    cs.endText()
                }

                // Page 2
                val page2 = PDPage(PDRectangle.A4)
                doc.addPage(page2)
                PDPageContentStream(doc, page2).use { cs ->
                    cs.setNonStrokingColor(59, 91, 219)
                    cs.addRect(0f, 795f, 595f, 47f)
                    cs.fill()

                    cs.beginText()
                    cs.setNonStrokingColor(255, 255, 255)
                    cs.setFont(PDType1Font.HELVETICA_BOLD, 15f)
                    cs.newLineAtOffset(48f, 812f)
                    cs.showText("Appendix: Security & Verification Checklist")
                    cs.endText()

                    var y = 740f
                    val items = listOf(
                        "Step 1: Open 'Sign PDF' from the Tools tab and create a free on-device RSA certificate.",
                        "Step 2: Draw your handwritten signature and place it inside the Signature Zone on Page 1.",
                        "Step 3: Open the newly signed PDF in 'Verify Signature' to inspect its SHA-256 fingerprint.",
                        "Step 4: Try editing the signed PDF — Verify Signature will warn that it was modified!",
                        "Step 5: Use 'Protect PDF' to add an AES-128 password, then test 'Unlock Password'."
                    )
                    items.forEach { text ->
                        cs.setNonStrokingColor(244, 246, 252)
                        cs.addRect(48f, y - 10f, 499f, 36f)
                        cs.fill()
                        cs.beginText()
                        cs.setNonStrokingColor(30, 41, 59)
                        cs.setFont(PDType1Font.HELVETICA, 10.5f)
                        cs.newLineAtOffset(60f, y + 4f)
                        cs.showText(text)
                        cs.endText()
                        y -= 50f
                    }

                    cs.beginText()
                    cs.setNonStrokingColor(130, 138, 152)
                    cs.setFont(PDType1Font.HELVETICA, 9f)
                    cs.newLineAtOffset(48f, 36f)
                    cs.showText("DocuCraft PDF  |  Sample Document  |  Page 2 of 2")
                    cs.endText()
                }
                doc.save(outputFile)
            }
            Result.success(outputFile)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun sanitizeWinAnsi(input: String): String {
        val sb = StringBuilder(input.length)
        for (ch in input) {
            when (ch) {
                '\t' -> sb.append("    ")
                '\r', '\n' -> sb.append(' ')
                '\u2013', '\u2014' -> sb.append('-')
                '\u2018', '\u2019' -> sb.append('\'')
                '\u201C', '\u201D' -> sb.append('"')
                '\u2022' -> sb.append('-')
                '\u2026' -> sb.append("...")
                '\u00A0' -> sb.append(' ')
                else -> if (ch.code in 32..126 || ch.code in 160..255) {
                    sb.append(ch)
                } else {
                    sb.append(' ')
                }
            }
        }
        return sb.toString()
    }
}
