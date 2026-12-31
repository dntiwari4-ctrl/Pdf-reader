package com.docucraft.pdf.core

import android.graphics.Bitmap
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Real OOXML (.docx) generator built with zero heavy dependencies.
 * Opens cleanly in Microsoft Word, Google Docs, and LibreOffice Writer.
 */
object PdfToWordEngine {

    data class ConvertOptions(
        val includePageImages: Boolean = false,
        val preservePageBreaks: Boolean = true,
        val password: String? = null
    )

    data class ConvertResult(
        val outputFile: File,
        val pageCount: Int,
        val wordCount: Int
    )

    private data class DocLine(
        val text: String,
        val fontSizePt: Float,
        val isBold: Boolean
    )

    private class StructuredPdfStripper : PDFTextStripper() {
        val lines = mutableListOf<DocLine>()

        init {
            sortByPosition = true
        }

        override fun writeString(text: String?, textPositions: MutableList<TextPosition>?) {
            val cleaned = text?.trimEnd().orEmpty()
            if (cleaned.isNotBlank()) {
                val avgFont = textPositions
                    ?.map { it.fontSizeInPt }
                    ?.filter { it > 1f }
                    ?.average()
                    ?.toFloat() ?: 11f
                val boldCount = textPositions?.count { pos ->
                    val name = pos.font?.name?.lowercase().orEmpty()
                    name.contains("bold") || name.contains("black") || name.contains("heavy")
                } ?: 0
                val isBold = textPositions != null && textPositions.isNotEmpty() &&
                    boldCount.toFloat() / textPositions.size > 0.5f
                lines.add(DocLine(cleaned.trim(), avgFont, isBold))
            }
            super.writeString(text, textPositions)
        }
    }

    fun convertPdfToDocx(
        pdfFile: File,
        outputDocx: File,
        options: ConvertOptions = ConvertOptions()
    ): Result<ConvertResult> {
        return try {
            outputDocx.parentFile?.mkdirs()

            val doc = if (!options.password.isNullOrEmpty()) {
                PDDocument.load(pdfFile, options.password)
            } else {
                PDDocument.load(pdfFile)
            }

            val pagesLines = mutableListOf<List<DocLine>>()
            var totalWords = 0
            val pageCount: Int

            doc.use { pdDoc ->
                pageCount = pdDoc.numberOfPages
                for (p in 1..pageCount) {
                    val stripper = StructuredPdfStripper().apply {
                        startPage = p
                        endPage = p
                    }
                    stripper.getText(pdDoc)
                    val merged = mergeShortWrappedLines(stripper.lines)
                    totalWords += merged.sumOf { it.text.split(Regex("\\s+")).count { w -> w.isNotBlank() } }
                    pagesLines.add(merged)
                }
            }

            // Optional embedded page image snapshots for scanned / layout-heavy PDFs
            val pageImages = mutableListOf<Pair<String, ByteArray>>()
            if (options.includePageImages) {
                runCatching {
                    PdfRendererEngine(pdfFile).use { renderer ->
                        for (i in 0 until renderer.pageCount) {
                            val bmp = renderer.renderPage(i, 1200) ?: continue
                            val baos = ByteArrayOutputStream()
                            bmp.compress(Bitmap.CompressFormat.JPEG, 82, baos)
                            bmp.recycle()
                            pageImages.add("page_${i + 1}.jpg" to baos.toByteArray())
                        }
                    }
                }
            }

            writeDocxZip(
                outputDocx = outputDocx,
                title = FileUtils.stripExtension(pdfFile.name),
                pagesLines = pagesLines,
                pageImages = pageImages,
                preservePageBreaks = options.preservePageBreaks
            )

            Result.success(ConvertResult(outputDocx, pageCount, totalWords))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Merges consecutive lines into natural paragraphs while keeping headings and bullets distinct.
     */
    private fun mergeShortWrappedLines(raw: List<DocLine>): List<DocLine> {
        if (raw.isEmpty()) return emptyList()
        val medianSize = raw.map { it.fontSizePt }.sorted()[raw.size / 2]
        val merged = mutableListOf<DocLine>()
        val current = StringBuilder()
        var currentSize = medianSize
        var currentBold = false

        fun flush() {
            val txt = current.toString().trim()
            if (txt.isNotEmpty()) {
                merged.add(DocLine(txt, currentSize, currentBold))
            }
            current.clear()
        }

        for (line in raw) {
            val t = line.text.trim()
            if (t.isEmpty()) continue
            val isHeading = line.fontSizePt >= medianSize + 2.2f || (line.isBold && t.length < 90)
            val isBullet = t.startsWith("-") || t.startsWith("•") || t.startsWith("*") ||
                Regex("^\\d+[.)]\\s+").containsMatchIn(t)

            if (isHeading || isBullet) {
                flush()
                merged.add(line)
            } else {
                if (current.isEmpty()) {
                    currentSize = line.fontSizePt
                    currentBold = line.isBold
                    current.append(t)
                } else {
                    val prevEndedSentence = current.endsWith(".") || current.endsWith(":") ||
                        current.endsWith("!") || current.endsWith("?")
                    if (prevEndedSentence && t.first().isUpperCase() && current.length > 120) {
                        flush()
                        currentSize = line.fontSizePt
                        currentBold = line.isBold
                        current.append(t)
                    } else {
                        current.append(' ').append(t)
                    }
                }
            }
        }
        flush()
        return merged
    }

    private fun writeDocxZip(
        outputDocx: File,
        title: String,
        pagesLines: List<List<DocLine>>,
        pageImages: List<Pair<String, ByteArray>>,
        preservePageBreaks: Boolean
    ) {
        ZipOutputStream(BufferedOutputStream(FileOutputStream(outputDocx))).use { zos ->
            fun putText(name: String, xml: String) {
                zos.putNextEntry(ZipEntry(name))
                zos.write(xml.toByteArray(Charsets.UTF_8))
                zos.closeEntry()
            }

            putText("[Content_Types].xml", buildContentTypesXml(pageImages.isNotEmpty()))
            putText("_rels/.rels", ROOT_RELS_XML)
            putText("docProps/core.xml", buildCorePropsXml(title))
            putText("word/styles.xml", STYLES_XML)
            putText("word/_rels/document.xml.rels", buildDocumentRelsXml(pageImages))
            putText("word/document.xml", buildDocumentXml(pagesLines, pageImages, preservePageBreaks))

            pageImages.forEach { (name, bytes) ->
                zos.putNextEntry(ZipEntry("word/media/$name"))
                zos.write(bytes)
                zos.closeEntry()
            }
        }
    }

    private fun buildDocumentXml(
        pagesLines: List<List<DocLine>>,
        pageImages: List<Pair<String, ByteArray>>,
        preservePageBreaks: Boolean
    ): String {
        val sb = StringBuilder()
        sb.append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        sb.append(
            """<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main" """ +
                """xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships" """ +
                """xmlns:wp="http://schemas.openxmlformats.org/drawingml/2006/wordprocessingDrawing" """ +
                """xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" """ +
                """xmlns:pic="http://schemas.openxmlformats.org/drawingml/2006/picture"><w:body>"""
        )

        val allSizes = pagesLines.flatten().map { it.fontSizePt }.sorted()
        val medianSize = if (allSizes.isNotEmpty()) allSizes[allSizes.size / 2] else 11f

        pagesLines.forEachIndexed { pageIdx, lines ->
            if (pageIdx > 0 && preservePageBreaks) {
                sb.append("""<w:p><w:r><w:br w:type="page"/></w:r></w:p>""")
            }

            if (pageIdx < pageImages.size) {
                val relId = "rIdImg${pageIdx + 1}"
                val docPrId = pageIdx + 1
                // Fit A4 content width (~6.2in = 5669280 EMU, height ~8.2in = 7500000 EMU)
                sb.append(
                    """<w:p><w:r><w:drawing><wp:inline distT="0" distB="0" distL="0" distR="0">""" +
                        """<wp:extent cx="5669280" cy="7500000"/>""" +
                        """<wp:docPr id="$docPrId" name="Page ${pageIdx + 1}"/>""" +
                        """<a:graphic><a:graphicData uri="http://schemas.openxmlformats.org/drawingml/2006/picture">""" +
                        """<pic:pic><pic:nvPicPr><pic:cNvPr id="$docPrId" name="page_${pageIdx + 1}.jpg"/><pic:cNvPicPr/></pic:nvPicPr>""" +
                        """<pic:blipFill><a:blip r:embed="$relId"/><a:stretch><a:fillRect/></a:stretch></pic:blipFill>""" +
                        """<pic:spPr><a:xfrm><a:off x="0" y="0"/><a:ext cx="5669280" cy="7500000"/></a:xfrm>""" +
                        """<a:prstGeom prst="rect"><a:avLst/></a:prstGeom></pic:spPr>""" +
                        """</pic:pic></a:graphicData></a:graphic></wp:inline></w:drawing></w:r></w:p>"""
                )
            } else if (lines.isEmpty()) {
                sb.append("""<w:p><w:r><w:t xml:space="preserve"></w:t></w:r></w:p>""")
            } else {
                lines.forEach { line ->
                    val halfPts = (line.fontSizePt.coerceIn(8f, 36f) * 2).toInt()
                    val isH1 = line.fontSizePt >= medianSize + 5f
                    val isH2 = !isH1 && line.fontSizePt >= medianSize + 2.2f
                    sb.append("<w:p><w:pPr>")
                    when {
                        isH1 -> sb.append("""<w:pStyle w:val="Heading1"/><w:spacing w:before="200" w:after="100"/>""")
                        isH2 -> sb.append("""<w:pStyle w:val="Heading2"/><w:spacing w:before="140" w:after="80"/>""")
                        else -> sb.append("""<w:spacing w:after="100" w:line="276" w:lineRule="auto"/>""")
                    }
                    sb.append("</w:pPr><w:r><w:rPr>")
                    if (line.isBold || isH1 || isH2) sb.append("<w:b/>")
                    sb.append("""<w:sz w:val="$halfPts"/><w:szCs w:val="$halfPts"/>""")
                    sb.append("</w:rPr><w:t xml:space=\"preserve\">")
                    sb.append(escapeXml(line.text))
                    sb.append("</w:t></w:r></w:p>")
                }
            }
        }

        // Page size A4 with 1-inch margins
        sb.append(
            """<w:sectPr><w:pgSz w:w="11906" w:h="16838"/>""" +
                """<w:pgMar w:top="1134" w:right="1134" w:bottom="1134" w:left="1134" w:header="708" w:footer="708" w:gutter="0"/>""" +
                """</w:sectPr></w:body></w:document>"""
        )
        return sb.toString()
    }

    private fun buildContentTypesXml(hasImages: Boolean): String {
        val imgType = if (hasImages) {
            """<Default Extension="jpg" ContentType="image/jpeg"/>"""
        } else ""
        return """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
  <Default Extension="xml" ContentType="application/xml"/>
  $imgType
  <Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/>
  <Override PartName="/word/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.styles+xml"/>
  <Override PartName="/docProps/core.xml" ContentType="application/vnd.openxmlformats-package.core-properties+xml"/>
</Types>"""
    }

    private fun buildDocumentRelsXml(pageImages: List<Pair<String, ByteArray>>): String {
        val imgRels = pageImages.mapIndexed { idx, (name, _) ->
            """<Relationship Id="rIdImg${idx + 1}" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/image" Target="media/$name"/>"""
        }.joinToString("\n  ")
        return """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>
  $imgRels
</Relationships>"""
    }

    private fun buildCorePropsXml(title: String): String =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<cp:coreProperties xmlns:cp="http://schemas.openxmlformats.org/package/2006/metadata/core-properties" xmlns:dc="http://purl.org/dc/elements/1.1/">
  <dc:title>${escapeXml(title)}</dc:title>
  <dc:creator>DocuCraft PDF</dc:creator>
</cp:coreProperties>"""

    internal fun escapeXml(input: String): String = buildString(input.length) {
        for (ch in input) {
            when (ch) {
                '&' -> append("&amp;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '"' -> append("&quot;")
                '\'' -> append("&apos;")
                else -> if (ch.code == 0x9 || ch.code == 0xA || ch.code == 0xD || ch.code in 0x20..0xD7FF || ch.code in 0xE000..0xFFFD) {
                    append(ch)
                }
            }
        }
    }

    private const val ROOT_RELS_XML =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/>
  <Relationship Id="rId2" Type="http://schemas.openxmlformats.org/package/2006/relationships/metadata/core-properties" Target="docProps/core.xml"/>
</Relationships>"""

    private const val STYLES_XML =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<w:styles xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
  <w:style w:type="paragraph" w:default="1" w:styleId="Normal">
    <w:name w:val="Normal"/>
    <w:rPr><w:rFonts w:ascii="Calibri" w:hAnsi="Calibri"/><w:sz w:val="22"/><w:szCs w:val="22"/></w:rPr>
  </w:style>
  <w:style w:type="paragraph" w:styleId="Heading1">
    <w:name w:val="heading 1"/><w:basedOn w:val="Normal"/>
    <w:pPr><w:keepNext/></w:pPr>
    <w:rPr><w:b/><w:color w:val="1A202C"/><w:sz w:val="32"/><w:szCs w:val="32"/></w:rPr>
  </w:style>
  <w:style w:type="paragraph" w:styleId="Heading2">
    <w:name w:val="heading 2"/><w:basedOn w:val="Normal"/>
    <w:pPr><w:keepNext/></w:pPr>
    <w:rPr><w:b/><w:color w:val="2D3748"/><w:sz w:val="26"/><w:szCs w:val="26"/></w:rPr>
  </w:style>
</w:styles>"""
}
