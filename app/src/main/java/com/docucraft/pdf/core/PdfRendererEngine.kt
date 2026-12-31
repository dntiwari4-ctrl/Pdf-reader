package com.docucraft.pdf.core

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.pdf.PdfRenderer
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import com.docucraft.pdf.data.ReadingMode
import java.io.Closeable
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

class PdfRendererEngine(private val file: File) : Closeable {

    private val lock = Any()
    private var descriptor: ParcelFileDescriptor? = null
    private var renderer: PdfRenderer? = null

    val pageCount: Int
        get() = synchronized(lock) { renderer?.pageCount ?: 0 }

    init {
        descriptor = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        renderer = PdfRenderer(descriptor!!)
    }

    fun getPageSize(pageIndex: Int): Pair<Int, Int> = synchronized(lock) {
        val r = renderer ?: return 595 to 842
        if (pageIndex !in 0 until r.pageCount) return 595 to 842
        r.openPage(pageIndex).use { page -> page.width to page.height }
    }

    fun renderPage(
        pageIndex: Int,
        targetWidthPx: Int,
        readingMode: ReadingMode = ReadingMode.NORMAL
    ): Bitmap? = synchronized(lock) {
        val r = renderer ?: return null
        if (pageIndex !in 0 until r.pageCount) return null
        r.openPage(pageIndex).use { page ->
            val safeWidth = targetWidthPx.coerceIn(120, 2600)
            val aspect = page.height.toFloat() / page.width.coerceAtLeast(1).toFloat()
            val targetHeight = (safeWidth * aspect).toInt().coerceIn(120, 3800)
            val bitmap = Bitmap.createBitmap(safeWidth, targetHeight, Bitmap.Config.ARGB_8888)
            bitmap.eraseColor(Color.WHITE)
            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            if (readingMode == ReadingMode.NORMAL) {
                bitmap
            } else {
                applyReadingFilter(bitmap, readingMode)
            }
        }
    }

    private fun applyReadingFilter(source: Bitmap, mode: ReadingMode): Bitmap {
        val output = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        val matrix = when (mode) {
            ReadingMode.NIGHT -> ColorMatrix(
                floatArrayOf(
                    -0.88f, 0f, 0f, 0f, 232f,
                    0f, -0.88f, 0f, 0f, 232f,
                    0f, 0f, -0.88f, 0f, 238f,
                    0f, 0f, 0f, 1f, 0f
                )
            )
            ReadingMode.SEPIA -> ColorMatrix(
                floatArrayOf(
                    0.96f, 0.08f, 0.04f, 0f, 0f,
                    0.06f, 0.88f, 0.04f, 0f, 0f,
                    0.04f, 0.08f, 0.72f, 0f, 0f,
                    0f, 0f, 0f, 1f, 0f
                )
            )
            ReadingMode.NORMAL -> ColorMatrix()
        }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(matrix)
        }
        canvas.drawBitmap(source, 0f, 0f, paint)
        source.recycle()
        return output
    }

    override fun close() {
        synchronized(lock) {
            runCatching { renderer?.close() }
            runCatching { descriptor?.close() }
            renderer = null
            descriptor = null
        }
    }

    companion object {
        fun printPdf(context: Context, file: File) {
            val printManager = context.getSystemService(Context.PRINT_SERVICE) as PrintManager
            val adapter = object : PrintDocumentAdapter() {
                override fun onLayout(
                    oldAttributes: PrintAttributes?,
                    newAttributes: PrintAttributes,
                    cancellationSignal: CancellationSignal?,
                    callback: LayoutResultCallback,
                    extras: Bundle?
                ) {
                    if (cancellationSignal?.isCanceled == true) {
                        callback.onLayoutCancelled()
                        return
                    }
                    val info = PrintDocumentInfo.Builder(file.name)
                        .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                        .setPageCount(PrintDocumentInfo.PAGE_COUNT_UNKNOWN)
                        .build()
                    callback.onLayoutFinished(info, true)
                }

                override fun onWrite(
                    pages: Array<out PageRange>?,
                    destination: android.os.ParcelFileDescriptor,
                    cancellationSignal: CancellationSignal?,
                    callback: WriteResultCallback
                ) {
                    try {
                        FileInputStream(file).use { input ->
                            FileOutputStream(destination.fileDescriptor).use { output ->
                                input.copyTo(output)
                            }
                        }
                        callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
                    } catch (e: Exception) {
                        callback.onWriteFailed(e.message)
                    }
                }
            }
            printManager.print(file.nameWithoutExtension, adapter, PrintAttributes.Builder().build())
        }
    }
}
