package com.kreativekoala.pdfgenius.tools

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.pdf.PdfDocument as AndroidPdfDocument
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import javax.inject.Inject
import javax.inject.Singleton

/**
 * PDF tools built on the stock android.graphics.pdf package (PdfRenderer for reading,
 * PdfDocument for writing) plus ML Kit's bundled on-device text recognizer for OCR.
 *
 * Android's PdfRenderer can only rasterize pages; it cannot copy a page's vector/text
 * content into a new document. So Merge and Split render each source page to a bitmap
 * (2x) and place it on an output page of the same size in points. Output looks the same,
 * but pages become images (text is no longer selectable).
 *
 * Pages are processed one at a time, so memory stays flat however long the document is,
 * and all work runs on Dispatchers.Default, off the main thread.
 */
@Singleton
class PdfToolsEngine @Inject constructor() {
    companion object {
        /** What extractText returns when OCR found no text (shown as is on the result screen). */
        const val NO_TEXT_MESSAGE = "No text could be extracted from this PDF."
    }


    private val renderScale = 2.0f
    private val drawPaint = Paint(Paint.FILTER_BITMAP_FLAG)

    /** Calls [onPage] with each page of [file] rendered at [scale]x, plus the page size in points. */
    private inline fun forEachPage(
        file: File,
        scale: Float = renderScale,
        pageFilter: (Int) -> Boolean = { true },
        onPage: (index: Int, bitmap: Bitmap, widthPt: Int, heightPt: Int) -> Unit,
    ) {
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
            PdfRenderer(pfd).use { renderer ->
                for (i in 0 until renderer.pageCount) {
                    if (!pageFilter(i)) continue
                    renderer.openPage(i).use { page ->
                        val bmp = Bitmap.createBitmap(
                            (page.width * scale).toInt().coerceAtLeast(1),
                            (page.height * scale).toInt().coerceAtLeast(1),
                            Bitmap.Config.ARGB_8888,
                        )
                        Canvas(bmp).drawColor(Color.WHITE)
                        page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        try {
                            onPage(i, bmp, page.width, page.height)
                        } finally {
                            bmp.recycle()
                        }
                    }
                }
            }
        }
    }

    /** Adds [bmp] as a new page of [widthPt] x [heightPt] points, scaled to fill it. */
    private fun AndroidPdfDocument.addBitmapPage(bmp: Bitmap, widthPt: Int, heightPt: Int) {
        val info = AndroidPdfDocument.PageInfo.Builder(widthPt, heightPt, pages.size + 1).create()
        val page = startPage(info)
        val m = Matrix().apply { setScale(widthPt.toFloat() / bmp.width, heightPt.toFloat() / bmp.height) }
        page.canvas.drawBitmap(bmp, m, drawPaint)
        finishPage(page)
    }

    private inline fun writePdf(outFile: File, build: (AndroidPdfDocument) -> Unit) {
        val doc = AndroidPdfDocument()
        try {
            build(doc)
            if (doc.pages.isEmpty()) throw IllegalStateException("No pages to write.")
            FileOutputStream(outFile).use { out -> doc.writeTo(out) }
        } catch (e: Throwable) {
            outFile.delete()
            throw e
        } finally {
            doc.close()
        }
    }

    /** Merge: combine pages from all [sourceFiles] in order into one new PDF. */
    suspend fun merge(sourceFiles: List<File>, outFile: File) = withContext(Dispatchers.Default) {
        require(sourceFiles.size >= 2) { "Merge requires at least 2 files" }
        writePdf(outFile) { doc ->
            for (f in sourceFiles) {
                forEachPage(f) { _, bmp, w, h -> doc.addBitmapPage(bmp, w, h) }
            }
        }
    }

    /** Split: extract the given zero-based [pageIndices] from [sourceFile] into one new PDF. */
    suspend fun split(sourceFile: File, pageIndices: List<Int>, outFile: File) = withContext(Dispatchers.Default) {
        require(pageIndices.isNotEmpty()) { "Split requires at least 1 page selected" }
        val wanted = pageIndices.toSet()
        writePdf(outFile) { doc ->
            forEachPage(sourceFile, pageFilter = { it in wanted }) { _, bmp, w, h -> doc.addBitmapPage(bmp, w, h) }
        }
    }

    /**
     * Compress: rasterize each page at a resolution set by [quality] (1-100), re-encode it
     * through JPEG, and rebuild the PDF. The output size is measured, not assumed; callers
     * should check [CompressResult.isSmaller] before keeping the result.
     */
    suspend fun compress(sourceFile: File, quality: Int, outFile: File): CompressResult = withContext(Dispatchers.Default) {
        val originalSize = sourceFile.length()
        // Lower quality also lowers resolution: 1.0x at the low end, 1.5x at the top.
        val scale = 1.0f + 0.5f * (quality.coerceIn(1, 100) / 100f)
        writePdf(outFile) { doc ->
            forEachPage(sourceFile, scale = scale) { _, bmp, w, h ->
                val baos = ByteArrayOutputStream()
                bmp.compress(Bitmap.CompressFormat.JPEG, quality, baos)
                val opts = BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.RGB_565 }
                val jpeg = BitmapFactory.decodeByteArray(baos.toByteArray(), 0, baos.size(), opts)
                try {
                    doc.addBitmapPage(jpeg, w, h)
                } finally {
                    jpeg.recycle()
                }
            }
        }
        CompressResult(originalSize = originalSize, compressedSize = outFile.length())
    }

    data class CompressResult(val originalSize: Long, val compressedSize: Long) {
        val isSmaller: Boolean get() = compressedSize in 1 until originalSize
        val savingsPercent: Double
            get() = if (originalSize <= 0) 0.0 else (originalSize - compressedSize) * 100.0 / originalSize
    }

    /** Convert: render every page of [sourceFile] to a standalone PNG file inside [outDir]. */
    suspend fun convertToImages(sourceFile: File, outDir: File): List<File> = withContext(Dispatchers.Default) {
        outDir.mkdirs()
        val files = mutableListOf<File>()
        forEachPage(sourceFile) { index, bmp, _, _ ->
            val f = File(outDir, "${sourceFile.nameWithoutExtension}_page${index + 1}.png")
            FileOutputStream(f).use { out -> bmp.compress(Bitmap.CompressFormat.PNG, 100, out) }
            files += f
        }
        files
    }

    /**
     * OCR: rasterize each page and run ML Kit's bundled on-device Latin text recognizer
     * over it. No page leaves the device.
     */
    suspend fun extractText(sourceFile: File): String = withContext(Dispatchers.Default) {
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        val sb = StringBuilder()
        try {
            ParcelFileDescriptor.open(sourceFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { renderer ->
                    for (i in 0 until renderer.pageCount) {
                        val bmp = renderer.openPage(i).use { page ->
                            Bitmap.createBitmap(
                                (page.width * renderScale).toInt().coerceAtLeast(1),
                                (page.height * renderScale).toInt().coerceAtLeast(1),
                                Bitmap.Config.ARGB_8888,
                            ).also {
                                Canvas(it).drawColor(Color.WHITE)
                                page.render(it, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            }
                        }
                        try {
                            val result = recognizer.process(InputImage.fromBitmap(bmp, 0)).await()
                            if (result.text.isNotBlank()) {
                                sb.append("--- Page ${i + 1} ---\n").append(result.text).append("\n\n")
                            }
                        } finally {
                            bmp.recycle()
                        }
                    }
                }
            }
        } finally {
            recognizer.close()
        }
        if (sb.isBlank()) NO_TEXT_MESSAGE else sb.toString()
    }
}
