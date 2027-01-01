package com.kreativekoala.pdfgenius.tools

import com.kreativekoala.pdfgenius.feedback.Trail
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

/**
 * Shared "copy a picked SAF Uri into app-private storage" helper, factored out of
 * DocumentListViewModel.importPdf so every tool screen (which each need to pick one
 * or more source PDFs before running an operation) can reuse the exact same pattern
 * instead of re-inventing it per tool.
 */
object PdfFileImporter {

    const val TOOL_INPUTS = "tool_inputs"

    /** Removes temporary tool inputs and outputs left from earlier sessions. */
    fun clearScratch(context: Context) {
        File(context.filesDir, TOOL_INPUTS).deleteRecursively()
        File(context.filesDir, "tool_outputs").deleteRecursively()
        File(context.cacheDir, "converted_images").deleteRecursively()
    }

    /** A readable, unique name for a new PDF, e.g. "Merged 2026-12-18 22.50.31". */
    fun outputName(prefix: String): String =
        "$prefix ${java.text.SimpleDateFormat("yyyy-MM-dd HH.mm.ss", java.util.Locale.US).format(java.util.Date())}"

    suspend fun copyUriToWorkingFile(context: Context, uri: Uri, subDir: String = TOOL_INPUTS): File? =
        withContext(Dispatchers.IO) { copyBlocking(context, uri, subDir) }

    private fun copyBlocking(context: Context, uri: Uri, subDir: String): File? {
        val startedNs = System.nanoTime()
        // Tool inputs get their own folder each, so the original file name is kept as is.
        val dir = if (subDir == TOOL_INPUTS) File(context.filesDir, "$subDir/${UUID.randomUUID()}") else File(context.filesDir, subDir)
        dir.mkdirs()
        val displayName = queryDisplayName(context, uri) ?: "Document_${UUID.randomUUID().toString().take(6)}.pdf"
        var destFile = File(dir, displayName)
        if (destFile.exists()) {
            destFile = File(dir, "${destFile.nameWithoutExtension}_${UUID.randomUUID().toString().take(6)}.pdf")
        }
        return try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                destFile.outputStream().use { output -> input.copyTo(output) }
            } ?: run { com.kreativekoala.pdfgenius.feedback.FeatureEvents.record(com.kreativekoala.pdfgenius.feedback.FeatureEvents.PDF_IMPORT_FAIL); Trail.failed(Trail.IMPORT, Trail.since(startedNs), "no_stream"); return null }
            if (countPdfPages(destFile) <= 0) {
                // Not a readable PDF (wrong type, damaged or password-protected).
                destFile.delete()
                com.kreativekoala.pdfgenius.feedback.FeatureEvents.record(com.kreativekoala.pdfgenius.feedback.FeatureEvents.PDF_IMPORT_FAIL_UNREADABLE)
                Trail.failed(Trail.IMPORT, Trail.since(startedNs), "unreadable")
                return null
            }
            Trail.ok(Trail.IMPORT, Trail.since(startedNs))
            destFile
        } catch (e: Exception) {
            com.kreativekoala.pdfgenius.feedback.FeatureEvents.record(com.kreativekoala.pdfgenius.feedback.FeatureEvents.PDF_IMPORT_FAIL)
            Trail.failed(Trail.IMPORT, Trail.since(startedNs), e)
            null
        }
    }

    private fun queryDisplayName(context: Context, uri: Uri): String? {
        val cursor = context.contentResolver.query(uri, null, null, null, null) ?: return null
        cursor.use {
            val nameIndex = it.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (nameIndex >= 0 && it.moveToFirst()) return it.getString(nameIndex)
        }
        return null
    }

    fun countPdfPages(file: File): Int = try {
        android.os.ParcelFileDescriptor.open(file, android.os.ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
            android.graphics.pdf.PdfRenderer(pfd).use { renderer -> renderer.pageCount }
        }
    } catch (e: Exception) {
        0
    }
}
