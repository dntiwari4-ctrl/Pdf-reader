package com.docucraft.pdf.core

import android.graphics.BitmapFactory
import com.docucraft.pdf.data.PageSizePreset
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDFont
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import org.w3c.dom.Element
import org.w3c.dom.Node
import java.io.ByteArrayInputStream
import java.io.File
import java.util.zip.ZipInputStream
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Pure Kotlin/Android DOCX (OOXML) and TXT/MD -> PDF converter.
 * Parses headings, bold/italic runs, lists, tables, alignment, page breaks, and inline images.
 */
object WordToPdfEngine {

    private sealed class Block {
        data class Paragraph(
            val text: String,
            val fontSizePt: Float,
            val isBold: Boolean,
            val isItalic: Boolean,
            val alignment: String = "left",
            val spaceBefore: Float = 0f,
            val spaceAfter: Float = 8f,
            val isListItem: Boolean = false
        ) : Block()

        data class Table(val rows: List<List<String>>) : Block()
        data class ImageBlock(val imageBytes: ByteArray) : Block()
        object PageBreak : Block()
    }

    fun convertToPdf(
        inputFile: File,
        outputPdf: File,
        pageSize: PageSizePreset = PageSizePreset.A4
    ): Result<Int> {
        return try {
            val ext = inputFile.extension.lowercase()
            val blocks = when (ext) {
                "docx" -> parseDocxBlocks(inputFile)
                "txt", "md", "csv", "log" -> parsePlainTextBlocks(inputFile)
                else -> error("Unsupported format '.$ext'. Select a .docx or .txt file.")
            }
            outputPdf.parentFile?.mkdirs()
            val pages = renderBlocksToPdf(blocks, outputPdf, pageSize)
            Result.success(pages)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun parsePlainTextBlocks(file: File): List<Block> {
        val text = file.readText(Charsets.UTF_8)
        return text.split(Regex("\\r?\\n")).map { line ->
            when {
                line.startsWith("# ") -> Block.Paragraph(line.removePrefix("# ").trim(), 18f, isBold = true, isItalic = false, spaceBefore = 10f, spaceAfter = 6f)
                line.startsWith("## ") -> Block.Paragraph(line.removePrefix("## ").trim(), 14f, isBold = true, isItalic = false, spaceBefore = 8f, spaceAfter = 5f)
                line.startsWith("- ") || line.startsWith("* ") -> Block.Paragraph("• " + line.drop(2).trim(), 11f, isBold = false, isItalic = false, spaceAfter = 4f, isListItem = true)
                line.isBlank() -> Block.Paragraph("", 11f, isBold = false, isItalic = false, spaceAfter = 6f)
                else -> Block.Paragraph(line, 11f, isBold = false, isItalic = false, spaceAfter = 5f)
            }
        }
    }

    private fun parseDocxBlocks(docxFile: File): List<Block> {
        var documentXml: ByteArray? = null
        var relsXml: ByteArray? = null
        val media = mutableMapOf<String, ByteArray>()

        ZipInputStream(docxFile.inputStream().buffered()).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                when {
                    entry.name.equals("word/document.xml", ignoreCase = true) -> {
                        documentXml = zis.readBytes()
                    }
                    entry.name.equals("word/_rels/document.xml.rels", ignoreCase = true) -> {
                        relsXml = zis.readBytes()
                    }
                    entry.name.startsWith("word/media/", ignoreCase = true) && !entry.isDirectory -> {
                        val fileName = entry.name.substringAfterLast('/')
                        media[fileName] = zis.readBytes()
                    }
                }
                entry = zis.nextEntry
            }
        }

        val xmlBytes = documentXml ?: error("Invalid .docx file: missing word/document.xml")
        val relMap = relsXml?.let { parseRelationships(it) }.orEmpty()

        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = true
        }
        val doc = factory.newDocumentBuilder().parse(ByteArrayInputStream(xmlBytes))
        val bodyNodes = doc.getElementsByTagNameNS("*", "body")
        if (bodyNodes.length == 0) return emptyList()
        val body = bodyNodes.item(0)

        val blocks = mutableListOf<Block>()
        val children = body.childNodes
        for (i in 0 until children.length) {
            val node = children.item(i)
            if (node.nodeType != Node.ELEMENT_NODE) continue
            val elem = node as Element
            when (elem.localName) {
                "p" -> parseParagraphBlocks(elem, relMap, media, blocks)
                "tbl" -> parseTableBlock(elem)?.let { blocks.add(it) }
            }
        }
        return blocks
    }

    private fun parseRelationships(relsBytes: ByteArray): Map<String, String> {
        val map = mutableMapOf<String, String>()
        runCatching {
            val factory = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
            val doc = factory.newDocumentBuilder().parse(ByteArrayInputStream(relsBytes))
            val rels = doc.getElementsByTagName("Relationship")
            for (i in 0 until rels.length) {
                val el = rels.item(i) as? Element ?: continue
                val id = el.getAttribute("Id")
                val target = el.getAttribute("Target")
                if (id.isNotBlank() && target.isNotBlank()) {
                    map[id] = target.substringAfterLast('/')
                }
            }
        }
        return map
    }

    private fun parseParagraphBlocks(
        pElem: Element,
        relMap: Map<String, String>,
        media: Map<String, ByteArray>,
        out: MutableList<Block>
    ) {
        var styleVal = ""
        var align = "left"
        var isList = false
        val pPr = childByLocalName(pElem, "pPr")
        if (pPr != null) {
            childByLocalName(pPr, "pStyle")?.getAttributeNS("*", "val")?.let { styleVal = it }
            if (styleVal.isBlank()) {
                childByLocalName(pPr, "pStyle")?.getAttribute("w:val")?.let { styleVal = it }
            }
            val jc = childByLocalName(pPr, "jc")
            val jcVal = jc?.getAttributeNS("*", "val")?.ifBlank { jc.getAttribute("w:val") }
            if (!jcVal.isNullOrBlank()) align = jcVal.lowercase()
            isList = childByLocalName(pPr, "numPr") != null
        }

        val textBuf = StringBuilder()
        var anyBold = false
        var anyItalic = false
        var maxSizePt = 0f
        var hasPageBreak = false

        val childNodes = pElem.childNodes
        for (i in 0 until childNodes.length) {
            val child = childNodes.item(i)
            if (child.nodeType != Node.ELEMENT_NODE) continue
            val el = child as Element
            if (el.localName == "r" || el.localName == "hyperlink") {
                val runs = if (el.localName == "r") listOf(el) else elementsByLocalName(el, "r")
                runs.forEach { r ->
                    val rPr = childByLocalName(r, "rPr")
                    if (rPr != null) {
                        if (childByLocalName(rPr, "b") != null) anyBold = true
                        if (childByLocalName(rPr, "i") != null) anyItalic = true
                        val sz = childByLocalName(rPr, "sz")
                        val szVal = sz?.getAttributeNS("*", "val")?.ifBlank { sz.getAttribute("w:val") }
                        szVal?.toFloatOrNull()?.let { halfPts ->
                            maxSizePt = maxOf(maxSizePt, halfPts / 2f)
                        }
                    }
                    val rChildren = r.childNodes
                    for (j in 0 until rChildren.length) {
                        val rc = rChildren.item(j)
                        if (rc.nodeType != Node.ELEMENT_NODE) continue
                        val rel = rc as Element
                        when (rel.localName) {
                            "t" -> textBuf.append(rel.textContent ?: "")
                            "tab" -> textBuf.append("    ")
                            "br" -> {
                                val brType = rel.getAttributeNS("*", "type").ifBlank { rel.getAttribute("w:type") }
                                if (brType == "page") {
                                    hasPageBreak = true
                                } else {
                                    textBuf.append("\n")
                                }
                            }
                            "drawing", "pict" -> {
                                val blips = elementsByLocalName(rel, "blip")
                                blips.forEach { blip ->
                                    val embed = blip.getAttributeNS("http://schemas.openxmlformats.org/officeDocument/2006/relationships", "embed")
                                        .ifBlank { blip.getAttribute("r:embed") }
                                    val targetFile = relMap[embed]
                                    val bytes = targetFile?.let { media[it] }
                                    if (bytes != null) {
                                        if (textBuf.isNotBlank()) {
                                            out.add(buildParagraph(textBuf.toString(), styleVal, maxSizePt, anyBold, anyItalic, align, isList))
                                            textBuf.clear()
                                        }
                                        out.add(Block.ImageBlock(bytes))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        val text = textBuf.toString()
        if (text.isNotBlank()) {
            out.add(buildParagraph(text, styleVal, maxSizePt, anyBold, anyItalic, align, isList))
        }
        if (hasPageBreak) out.add(Block.PageBreak)
    }

    private fun buildParagraph(
        rawText: String,
        styleVal: String,
        maxSizePt: Float,
        anyBold: Boolean,
        anyItalic: Boolean,
        align: String,
        isList: Boolean
    ): Block.Paragraph {
        val styleLower = styleVal.lowercase()
        val isTitle = styleLower.contains("title")
        val isH1 = styleLower.contains("heading1") || styleLower == "heading 1"
        val isH2 = styleLower.contains("heading2") || styleLower == "heading 2"
        val isH3 = styleLower.contains("heading3") || styleLower == "heading 3"

        val size = when {
            isTitle -> 21f
            isH1 -> 17f
            isH2 -> 14f
            isH3 -> 12.5f
            maxSizePt >= 7f -> maxSizePt.coerceAtMost(28f)
            else -> 11f
        }
        val bold = anyBold || isTitle || isH1 || isH2 || isH3
        val text = if (isList && !rawText.trimStart().startsWith("•")) "• ${rawText.trim()}" else rawText
        return Block.Paragraph(
            text = text,
            fontSizePt = size,
            isBold = bold,
            isItalic = anyItalic,
            alignment = align,
            spaceBefore = if (isTitle || isH1) 10f else if (isH2 || isH3) 7f else 0f,
            spaceAfter = if (isTitle || isH1 || isH2) 6f else 5f,
            isListItem = isList
        )
    }

    private fun parseTableBlock(tblElem: Element): Block.Table? {
        val rows = mutableListOf<List<String>>()
        val trs = tblElem.childNodes
        for (i in 0 until trs.length) {
            val tr = trs.item(i) as? Element ?: continue
            if (tr.localName != "tr") continue
            val cells = mutableListOf<String>()
            val tcs = tr.childNodes
            for (j in 0 until tcs.length) {
                val tc = tcs.item(j) as? Element ?: continue
                if (tc.localName != "tc") continue
                val cellText = elementsByLocalName(tc, "t")
                    .joinToString(" ") { it.textContent ?: "" }
                    .replace(Regex("\\s+"), " ")
                    .trim()
                cells.add(cellText)
            }
            if (cells.isNotEmpty()) rows.add(cells)
        }
        return if (rows.isNotEmpty()) Block.Table(rows) else null
    }

    private fun renderBlocksToPdf(
        blocks: List<Block>,
        outputPdf: File,
        preset: PageSizePreset
    ): Int {
        val rect = if (preset == PageSizePreset.FIT) {
            PDRectangle.A4
        } else {
            PDRectangle(preset.widthPt, preset.heightPt)
        }
        val marginX = 48f
        val marginTop = 52f
        val marginBottom = 48f
        val contentWidth = rect.width - marginX * 2f

        PDDocument().use { doc ->
            var page = PDPage(rect)
            doc.addPage(page)
            var cs = PDPageContentStream(doc, page)
            var y = rect.height - marginTop

            fun newPage() {
                cs.close()
                page = PDPage(rect)
                doc.addPage(page)
                cs = PDPageContentStream(doc, page)
                y = rect.height - marginTop
            }

            for (block in blocks) {
                when (block) {
                    is Block.PageBreak -> newPage()

                    is Block.Paragraph -> {
                        val font: PDFont = when {
                            block.isBold && block.isItalic -> PDType1Font.HELVETICA_BOLD_OBLIQUE
                            block.isBold -> PDType1Font.HELVETICA_BOLD
                            block.isItalic -> PDType1Font.HELVETICA_OBLIQUE
                            else -> PDType1Font.HELVETICA
                        }
                        val lineHeight = block.fontSizePt * 1.38f
                        val indent = if (block.isListItem) 14f else 0f
                        val wrapWidth = contentWidth - indent
                        y -= block.spaceBefore

                        val safeParagraph = PdfToolsEngine.sanitizeWinAnsi(block.text)
                        val wrappedLines = if (safeParagraph.isEmpty()) {
                            listOf("")
                        } else {
                            wrapText(safeParagraph, font, block.fontSizePt, wrapWidth)
                        }

                        for (line in wrappedLines) {
                            if (y - lineHeight < marginBottom) newPage()
                            if (line.isNotEmpty()) {
                                val textW = font.getStringWidth(line) / 1000f * block.fontSizePt
                                val x = when (block.alignment) {
                                    "center" -> marginX + (contentWidth - textW) / 2f
                                    "right" -> marginX + contentWidth - textW
                                    else -> marginX + indent
                                }
                                cs.beginText()
                                cs.setNonStrokingColor(24, 30, 44)
                                cs.setFont(font, block.fontSizePt)
                                cs.newLineAtOffset(x, y - block.fontSizePt)
                                cs.showText(line)
                                cs.endText()
                            }
                            y -= lineHeight
                        }
                        y -= block.spaceAfter
                    }

                    is Block.Table -> {
                        val colCount = block.rows.maxOfOrNull { it.size } ?: 1
                        val colW = contentWidth / colCount
                        val pad = 5f
                        val fontSize = 9.5f
                        val lineH = fontSize * 1.3f

                        block.rows.forEachIndexed { rowIdx, row ->
                            val cellLines = row.map { cellText ->
                                wrapText(PdfToolsEngine.sanitizeWinAnsi(cellText), PDType1Font.HELVETICA, fontSize, colW - pad * 2)
                            }
                            val maxLines = cellLines.maxOfOrNull { it.size }?.coerceAtLeast(1) ?: 1
                            val rowH = maxLines * lineH + pad * 2
                            if (y - rowH < marginBottom) newPage()

                            for (c in 0 until colCount) {
                                val cx = marginX + c * colW
                                if (rowIdx == 0) {
                                    cs.setNonStrokingColor(236, 240, 248)
                                    cs.addRect(cx, y - rowH, colW, rowH)
                                    cs.fill()
                                }
                                cs.setStrokingColor(180, 188, 204)
                                cs.setLineWidth(0.6f)
                                cs.addRect(cx, y - rowH, colW, rowH)
                                cs.stroke()

                                val lines = cellLines.getOrNull(c).orEmpty()
                                val font = if (rowIdx == 0) PDType1Font.HELVETICA_BOLD else PDType1Font.HELVETICA
                                lines.forEachIndexed { lIdx, txt ->
                                    cs.beginText()
                                    cs.setNonStrokingColor(25, 32, 48)
                                    cs.setFont(font, fontSize)
                                    cs.newLineAtOffset(cx + pad, y - pad - fontSize - lIdx * lineH)
                                    cs.showText(txt)
                                    cs.endText()
                                }
                            }
                            y -= rowH
                        }
                        y -= 10f
                    }

                    is Block.ImageBlock -> {
                        val bmp = runCatching {
                            BitmapFactory.decodeByteArray(block.imageBytes, 0, block.imageBytes.size)
                        }.getOrNull() ?: continue
                        val maxH = (rect.height - marginTop - marginBottom) * 0.65f
                        val scale = minOf(contentWidth / bmp.width.coerceAtLeast(1), maxH / bmp.height.coerceAtLeast(1), 1.5f)
                        val drawW = bmp.width * scale
                        val drawH = bmp.height * scale
                        if (y - drawH < marginBottom) newPage()
                        val pdImg = JPEGFactory.createFromImage(doc, bmp, 0.85f)
                        bmp.recycle()
                        cs.drawImage(pdImg, marginX + (contentWidth - drawW) / 2f, y - drawH, drawW, drawH)
                        y -= (drawH + 10f)
                    }
                }
            }
            cs.close()
            doc.save(outputPdf)
            return doc.numberOfPages
        }
    }

    private fun wrapText(text: String, font: PDFont, fontSize: Float, maxWidth: Float): List<String> {
        val result = mutableListOf<String>()
        text.split("\n").forEach { segment ->
            val words = segment.split(Regex("\\s+")).filter { it.isNotEmpty() }
            if (words.isEmpty()) {
                result.add("")
                return@forEach
            }
            var current = StringBuilder()
            for (word in words) {
                val candidate = if (current.isEmpty()) word else "$current $word"
                val w = font.getStringWidth(candidate) / 1000f * fontSize
                if (w <= maxWidth) {
                    current = StringBuilder(candidate)
                } else {
                    if (current.isNotEmpty()) result.add(current.toString())
                    current = StringBuilder(word)
                }
            }
            if (current.isNotEmpty()) result.add(current.toString())
        }
        return result
    }

    private fun childByLocalName(parent: Element, localName: String): Element? {
        val nodes = parent.childNodes
        for (i in 0 until nodes.length) {
            val n = nodes.item(i)
            if (n.nodeType == Node.ELEMENT_NODE && n.localName == localName) {
                return n as Element
            }
        }
        return null
    }

    private fun elementsByLocalName(parent: Element, localName: String): List<Element> {
        val list = mutableListOf<Element>()
        val nodes = parent.getElementsByTagNameNS("*", localName)
        for (i in 0 until nodes.length) {
            (nodes.item(i) as? Element)?.let { list.add(it) }
        }
        return list
    }
}
