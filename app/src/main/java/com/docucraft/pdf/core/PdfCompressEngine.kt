package com.docucraft.pdf.core

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import com.docucraft.pdf.data.CompressionLevel
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.max
import kotlin.math.roundToInt

object PdfCompressEngine {

    data class CompressResult(
        val outputFile: File,
        val originalBytes: Long,
        val compressedBytes: Long,
        val imagesRecompressed: Int,
        val pageCount: Int,
        val usedRasterizeFallback: Boolean
    ) {
        val savedBytes: Long get() = (originalBytes - compressedBytes).coerceAtLeast(0L)
        val reductionPercent: Int
            get() = if (originalBytes > 0) {
                (((originalBytes - compressedBytes).toDouble() / originalBytes) * 100.0)
                    .roundToInt()
                    .coerceIn(0, 99)
            } else 0
    }

    fun compressPdf(
        inputFile: File,
        outputFile: File,
        level: CompressionLevel,
        rasterizePages: Boolean = false
    ): Result<CompressResult> {
        return try {
            val originalBytes = inputFile.length()
            outputFile.parentFile?.mkdirs()

            if (rasterizePages) {
                return compressViaRasterize(inputFile, outputFile, level, originalBytes)
            }

            var imagesOptimized = 0
            val pageCount: Int
            PDDocument.load(inputFile).use { doc ->
                pageCount = doc.numberOfPages
                // Strip bloated XMP metadata if present
                doc.documentCatalog.metadata = null
                val visited = mutableSetOf<Int>()

                for (page in doc.pages) {
                    val resources = page.resources ?: continue
                    val xObjectNames = resources.xObjectNames?.toList().orEmpty()
                    for (name in xObjectNames) {
                        val xObj = runCatching { resources.getXObject(name) }.getOrNull() ?: continue
                        if (xObj !is PDImageXObject) continue
                        val objHash = xObj.cosObject.hashCode()
                        if (!visited.add(objHash)) continue

                        val bitmap = runCatching { xObj.image }.getOrNull() ?: continue
                        val scaled = downscaleIfNeeded(bitmap, level.maxImageDimension)
                        val jpgBytes = encodeOpaqueJpeg(scaled, level.jpegQuality)
                        val newImage = PDImageXObject.createFromByteArray(doc, jpgBytes, name.name)
                        if (scaled !== bitmap) scaled.recycle()
                        bitmap.recycle()

                        // Replace only if smaller than existing raw stream length
                        val oldLength = xObj.cosObject.getInt(COSName.LENGTH, Int.MAX_VALUE)
                        if (jpgBytes.size < oldLength || level == CompressionLevel.EXTREME) {
                            resources.put(name, newImage)
                            imagesOptimized++
                        }
                    }
                }
                doc.save(outputFile)
            }

            val compressedSize = outputFile.length()
            Result.success(
                CompressResult(
                    outputFile = outputFile,
                    originalBytes = originalBytes,
                    compressedBytes = compressedSize,
                    imagesRecompressed = imagesOptimized,
                    pageCount = pageCount,
                    usedRasterizeFallback = false
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun compressViaRasterize(
        inputFile: File,
        outputFile: File,
        level: CompressionLevel,
        originalBytes: Long
    ): Result<CompressResult> {
        return try {
            val targetWidth = when (level) {
                CompressionLevel.LIGHT -> 1650
                CompressionLevel.BALANCED -> 1240
                CompressionLevel.HIGH -> 960
                CompressionLevel.EXTREME -> 760
            }
            PdfRendererEngine(inputFile).use { renderer ->
                PDDocument().use { outDoc ->
                    for (i in 0 until renderer.pageCount) {
                        val (wPt, hPt) = renderer.getPageSize(i)
                        val page = PDPage(PDRectangle(wPt.toFloat(), hPt.toFloat()))
                        outDoc.addPage(page)
                        val bmp = renderer.renderPage(i, targetWidth) ?: continue
                        val jpg = JPEGFactory.createFromImage(outDoc, bmp, level.jpegQuality / 100f)
                        bmp.recycle()
                        PDPageContentStream(outDoc, page).use { cs ->
                            cs.drawImage(jpg, 0f, 0f, page.mediaBox.width, page.mediaBox.height)
                        }
                    }
                    outDoc.save(outputFile)
                    Result.success(
                        CompressResult(
                            outputFile = outputFile,
                            originalBytes = originalBytes,
                            compressedBytes = outputFile.length(),
                            imagesRecompressed = renderer.pageCount,
                            pageCount = renderer.pageCount,
                            usedRasterizeFallback = true
                        )
                    )
                }
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun downscaleIfNeeded(bitmap: Bitmap, maxDim: Int): Bitmap {
        val largest = max(bitmap.width, bitmap.height)
        if (largest <= maxDim) return bitmap
        val ratio = maxDim.toFloat() / largest.toFloat()
        val newW = (bitmap.width * ratio).toInt().coerceAtLeast(1)
        val newH = (bitmap.height * ratio).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(bitmap, newW, newH, true)
    }

    private fun encodeOpaqueJpeg(bitmap: Bitmap, quality: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val source = if (bitmap.hasAlpha()) {
            val flat = Bitmap.createBitmap(bitmap.width, bitmap.height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(flat)
            canvas.drawColor(Color.WHITE)
            canvas.drawBitmap(bitmap, 0f, 0f, null)
            flat
        } else bitmap
        source.compress(Bitmap.CompressFormat.JPEG, quality.coerceIn(20, 95), out)
        if (source !== bitmap) source.recycle()
        return out.toByteArray()
    }
}
