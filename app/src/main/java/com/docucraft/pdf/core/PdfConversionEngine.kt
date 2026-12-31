package com.docucraft.pdf.core

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.media.ExifInterface
import com.docucraft.pdf.data.PageSizePreset
import com.docucraft.pdf.data.ScanFilter
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.max
import kotlin.math.min

object PdfConversionEngine {

    enum class OrientationMode(val label: String) {
        AUTO("Auto"),
        PORTRAIT("Portrait"),
        LANDSCAPE("Landscape")
    }

    enum class MarginPreset(val label: String, val points: Float) {
        NONE("None", 0f),
        SMALL("Small", 18f),
        MEDIUM("Medium", 36f)
    }

    data class ImagePageInput(
        val file: File,
        val rotationDeg: Int = 0,
        val filter: ScanFilter = ScanFilter.ORIGINAL
    )

    enum class ImageExportFormat(val label: String, val extension: String, val mimeType: String) {
        PNG("PNG (Crisp)", "png", "image/png"),
        JPEG("JPEG (Smaller)", "jpg", "image/jpeg")
    }

    data class PdfToImagesResult(
        val imageFiles: List<File>,
        val zipFile: File?
    )

    fun imagesToPdf(
        inputs: List<ImagePageInput>,
        outputFile: File,
        pageSize: PageSizePreset = PageSizePreset.A4,
        orientation: OrientationMode = OrientationMode.AUTO,
        margin: MarginPreset = MarginPreset.SMALL,
        jpegQuality: Int = 85
    ): Result<Int> {
        return try {
            require(inputs.isNotEmpty()) { "Add at least one image." }
            outputFile.parentFile?.mkdirs()

            PDDocument().use { doc ->
                inputs.forEach { item ->
                    var bmp = decodeSampledBitmap(item.file, 2200) ?: return@forEach
                    val exifRot = readExifRotation(item.file)
                    val totalRot = (exifRot + item.rotationDeg) % 360
                    if (totalRot != 0) {
                        val rotated = rotateBitmap(bmp, totalRot.toFloat())
                        bmp.recycle()
                        bmp = rotated
                    }
                    if (item.filter != ScanFilter.ORIGINAL) {
                        val filtered = applyScanFilter(bmp, item.filter)
                        bmp.recycle()
                        bmp = filtered
                    }

                    val isImgLandscape = bmp.width > bmp.height
                    val pageRect = when {
                        pageSize == PageSizePreset.FIT -> {
                            // Scale to max 842pt longest side for clean print/view dimensions
                            val scale = 842f / max(bmp.width, bmp.height).coerceAtLeast(1)
                            PDRectangle(bmp.width * scale, bmp.height * scale)
                        }
                        orientation == OrientationMode.LANDSCAPE -> {
                            PDRectangle(pageSize.heightPt, pageSize.widthPt)
                        }
                        orientation == OrientationMode.AUTO && isImgLandscape -> {
                            PDRectangle(pageSize.heightPt, pageSize.widthPt)
                        }
                        else -> {
                            PDRectangle(pageSize.widthPt, pageSize.heightPt)
                        }
                    }

                    val page = PDPage(pageRect)
                    doc.addPage(page)

                    val m = if (pageSize == PageSizePreset.FIT) 0f else margin.points
                    val availW = (pageRect.width - m * 2f).coerceAtLeast(10f)
                    val availH = (pageRect.height - m * 2f).coerceAtLeast(10f)
                    val scale = min(availW / bmp.width, availH / bmp.height)
                    val drawW = bmp.width * scale
                    val drawH = bmp.height * scale
                    val x = m + (availW - drawW) / 2f
                    val y = m + (availH - drawH) / 2f

                    val pdImg = JPEGFactory.createFromImage(doc, bmp, jpegQuality.coerceIn(40, 96) / 100f)
                    bmp.recycle()

                    PDPageContentStream(doc, page).use { cs ->
                        cs.drawImage(pdImg, x, y, drawW, drawH)
                    }
                }
                require(doc.numberOfPages > 0) { "No valid images could be decoded." }
                doc.save(outputFile)
                Result.success(doc.numberOfPages)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun pdfToImages(
        pdfFile: File,
        outputDir: File,
        format: ImageExportFormat = ImageExportFormat.PNG,
        dpi: Int = 150,
        jpegQuality: Int = 88,
        pageRangeExpr: String = "",
        createZip: Boolean = true
    ): Result<PdfToImagesResult> {
        return try {
            outputDir.mkdirs()
            val baseName = FileUtils.stripExtension(pdfFile.name)
            val generatedFiles = mutableListOf<File>()

            PdfRendererEngine(pdfFile).use { renderer ->
                val indices = PdfToolsEngine.parsePageRange(pageRangeExpr, renderer.pageCount)
                require(indices.isNotEmpty()) { "No valid pages selected." }

                indices.forEach { pageIdx ->
                    val (wPt, _) = renderer.getPageSize(pageIdx)
                    val targetWidth = ((wPt / 72f) * dpi).toInt().coerceIn(400, 2400)
                    val bmp = renderer.renderPage(pageIdx, targetWidth) ?: return@forEach
                    val outFile = FileUtils.makeUniqueFile(
                        outputDir,
                        "${baseName}_page_${pageIdx + 1}.${format.extension}"
                    )
                    FileOutputStream(outFile).use { fos ->
                        val compressFormat = if (format == ImageExportFormat.PNG) {
                            Bitmap.CompressFormat.PNG
                        } else {
                            Bitmap.CompressFormat.JPEG
                        }
                        bmp.compress(compressFormat, jpegQuality.coerceIn(45, 100), fos)
                    }
                    bmp.recycle()
                    generatedFiles.add(outFile)
                }
            }

            val zipFile = if (createZip && generatedFiles.isNotEmpty()) {
                val zFile = FileUtils.makeUniqueFile(
                    outputDir,
                    FileUtils.timestampName("${baseName}_images", "zip")
                )
                ZipOutputStream(BufferedOutputStream(FileOutputStream(zFile))).use { zos ->
                    generatedFiles.forEach { img ->
                        zos.putNextEntry(ZipEntry(img.name))
                        img.inputStream().use { it.copyTo(zos) }
                        zos.closeEntry()
                    }
                }
                zFile
            } else null

            Result.success(PdfToImagesResult(generatedFiles, zipFile))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun decodeSampledBitmap(file: File, maxDimension: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (max(bounds.outWidth / sample, bounds.outHeight / sample) > maxDimension) {
            sample *= 2
        }
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return BitmapFactory.decodeFile(file.absolutePath, opts)
    }

    fun rotateBitmap(source: Bitmap, degrees: Float): Bitmap {
        val matrix = Matrix().apply { postRotate(degrees) }
        return Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
    }

    fun applyScanFilter(source: Bitmap, filter: ScanFilter): Bitmap {
        if (filter == ScanFilter.ORIGINAL) return source.copy(Bitmap.Config.ARGB_8888, false)
        val out = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        when (filter) {
            ScanFilter.GRAYSCALE -> {
                val cm = ColorMatrix().apply { setSaturation(0f) }
                paint.colorFilter = ColorMatrixColorFilter(cm)
                canvas.drawBitmap(source, 0f, 0f, paint)
            }
            ScanFilter.MAGIC_COLOR -> {
                // Boost contrast and lift bright paper background slightly
                val contrast = 1.32f
                val brightness = 16f
                val cm = ColorMatrix(
                    floatArrayOf(
                        contrast, 0f, 0f, 0f, brightness - 128f * (contrast - 1f),
                        0f, contrast, 0f, 0f, brightness - 128f * (contrast - 1f),
                        0f, 0f, contrast, 0f, brightness - 128f * (contrast - 1f),
                        0f, 0f, 0f, 1f, 0f
                    )
                )
                paint.colorFilter = ColorMatrixColorFilter(cm)
                canvas.drawBitmap(source, 0f, 0f, paint)
            }
            ScanFilter.BLACK_AND_WHITE -> {
                // High-contrast crisp document binarization approximation via matrix
                val c = 3.2f
                val t = -220f
                val cm = ColorMatrix(
                    floatArrayOf(
                        0.299f * c, 0.587f * c, 0.114f * c, 0f, t,
                        0.299f * c, 0.587f * c, 0.114f * c, 0f, t,
                        0.299f * c, 0.587f * c, 0.114f * c, 0f, t,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
                paint.colorFilter = ColorMatrixColorFilter(cm)
                canvas.drawBitmap(source, 0f, 0f, paint)
            }
            ScanFilter.ORIGINAL -> canvas.drawBitmap(source, 0f, 0f, null)
        }
        return out
    }

    private fun readExifRotation(file: File): Int {
        return try {
            val exif = ExifInterface(file.absolutePath)
            when (exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90
                ExifInterface.ORIENTATION_ROTATE_180 -> 180
                ExifInterface.ORIENTATION_ROTATE_270 -> 270
                else -> 0
            }
        } catch (_: Exception) {
            0
        }
    }
}
