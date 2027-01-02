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
import android.content.Context
import android.util.Log
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import dagger.hilt.android.qualifiers.ApplicationContext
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
 * PDF tools. Merge, Split and Compress copy pages with PDFBox ([TextPdf]), so text stays selectable and
 * searchable. Convert and OCR use the stock PdfRenderer plus ML Kit's bundled on-device text recognizer.
 *
 * The old picture path (render each page to a bitmap and place it on a new page) is kept for two cases only:
 * a file PDFBox cannot parse (PdfRenderer often still can), and Compress's explicit "Smallest file" option.
 * A password-protected file gets [PdfToolException] with [PdfToolException.Reason.PASSWORD].
 *
 * All work runs on Dispatchers.Default, off the main thread.
 */
@Singleton
class PdfToolsEngine @Inject constructor(@ApplicationContext private val appContext: Context) {
    companion object {
        /** What extractText returns when OCR found no text (shown as is on the result screen). */
        const val NO_TEXT_MESSAGE = "No text could be extracted from this PDF."
    }

    /** What a merge / split produced: [keptText] is false when the file could only be copied as page pictures. */
    data class ToolOutput(val keptText: Boolean)

    init {
        // PDFBox reads its font and CMap tables from the app's assets.
        PDFBoxResourceLoader.init(appContext)
    }

    /**
     * Runs the text-keeping [textPath]; a password stops with a clear reason, any other read failure falls back to
     * [rasterPath]. If both fail, the file is reported as damaged.
     */
    private inline fun keepTextOrFallBack(outFile: File, textPath: () -> Unit, rasterPath: () -> Unit): Boolean {
        try {
            textPath()
            return true
        } catch (e: InvalidPasswordException) {
            outFile.delete()
            throw PdfToolException(PdfToolException.Reason.PASSWORD, e)
        } catch (e: kotlinx.coroutines.CancellationException) {
            outFile.delete()
            throw e
        } catch (e: Throwable) {
            if (e !is Exception && e !is OutOfMemoryError && e !is StackOverflowError) throw e
            outFile.delete()
            Log.w("PdfToolsEngine", "text-keeping path failed (${e.javaClass.simpleName}), using page pictures")
            try {
                rasterPath()
            } catch (r: SecurityException) {
                throw PdfToolException(PdfToolException.Reason.PASSWORD, r)
            } catch (r: kotlinx.coroutines.CancellationException) {
                throw r
            } catch (r: Exception) {
                throw PdfToolException(PdfToolException.Reason.DAMAGED, r)
            }
            return false
        }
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

    /** Merge: combine pages from all [sourceFiles] in order into one new PDF, keeping text. */
    suspend fun merge(sourceFiles: List<File>, outFile: File): ToolOutput = withContext(Dispatchers.Default) {
        require(sourceFiles.size >= 2) { "Merge requires at least 2 files" }
        ToolOutput(keepTextOrFallBack(outFile, { TextPdf.merge(sourceFiles, outFile) }) { rasterMerge(sourceFiles, outFile) })
    }

    /** The old picture path for merge (fallback only). */
    internal fun rasterMerge(sourceFiles: List<File>, outFile: File) = writePdf(outFile) { doc ->
        for (f in sourceFiles) {
            forEachPage(f) { _, bmp, w, h -> doc.addBitmapPage(bmp, w, h) }
        }
    }

    /** Split: extract the given zero-based [pageIndices] from [sourceFile] into one new PDF, keeping text. */
    suspend fun split(sourceFile: File, pageIndices: List<Int>, outFile: File): ToolOutput = withContext(Dispatchers.Default) {
        require(pageIndices.isNotEmpty()) { "Split requires at least 1 page selected" }
        val wanted = pageIndices.toSet()
        ToolOutput(keepTextOrFallBack(outFile, { TextPdf.split(sourceFile, wanted, outFile) }) {
            writePdf(outFile) { doc ->
                forEachPage(sourceFile, pageFilter = { it in wanted }) { _, bmp, w, h -> doc.addBitmapPage(bmp, w, h) }
            }
        })
    }

    /**
     * Compress. By default ([keepText] true) text and vector content stay as they are and only large embedded images are
     * scaled down and re-saved at [quality] (1-100). With [keepText] false ("Smallest file"), every page is rendered to a
     * JPEG picture at a resolution set by [quality]: smaller for scanned files, but text can no longer be selected.
     * The output size is measured, not assumed; callers should check [CompressResult.isSmaller] before keeping the result.
     */
    suspend fun compress(sourceFile: File, quality: Int, outFile: File, keepText: Boolean = true): CompressResult = withContext(Dispatchers.Default) {
        val originalSize = sourceFile.length()
        val kept = if (keepText) {
            keepTextOrFallBack(outFile, { TextPdf.compressKeepingText(sourceFile, quality, outFile) }) { rasterCompress(sourceFile, quality, outFile) }
        } else {
            try { rasterCompress(sourceFile, quality, outFile) } catch (e: SecurityException) { throw PdfToolException(PdfToolException.Reason.PASSWORD, e) }
            false
        }
        CompressResult(originalSize = originalSize, compressedSize = outFile.length(), keptText = kept)
    }

    /** Every page as a JPEG picture (the "Smallest file" option, and the fallback for files PDFBox cannot read). */
    private fun rasterCompress(sourceFile: File, quality: Int, outFile: File) {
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
    }

    data class CompressResult(val originalSize: Long, val compressedSize: Long, val keptText: Boolean = true) {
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
