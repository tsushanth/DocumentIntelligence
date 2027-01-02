package com.kreativekoala.pdfgenius.feedback

import com.kreativekoala.enjoy.SessionTrail
import java.io.FileNotFoundException
import java.io.IOException

/**
 * PDFGenius's glue for RatingKit-Android's [SessionTrail]: what the person just did (which tool, ok or failed, a short code,
 * how long it took) rides on an "Enjoying PDFGenius?" Yes / No, so a plain No without reasons still says what happened
 * (fix harness h-db7886b2b1, reference SurfSense #118).
 *
 * Action ids, outcomes, short codes and timings only: never a file name, a document title, extracted text or an exception
 * message. Memory only, like [SessionTrail.record]: no disk, no network of its own.
 */
object Trail {
    /** A picked file copied in (library or a tool). */
    const val IMPORT = "import"
    const val MERGE = "merge"
    const val SPLIT = "split"
    const val COMPRESS = "compress"
    /** Saving the compressed copy to the library. */
    const val COMPRESS_SAVE = "compress_save"
    const val CONVERT = "convert"
    /** Saving the converted page images to the gallery. */
    const val CONVERT_SAVE = "convert_save"
    const val OCR = "ocr"

    private val CODE_CHARS = Regex("[^A-Za-z0-9_.:-]")

    /** Where records go. Tests swap it; the app always uses [SessionTrail.record]. */
    @Volatile internal var sink: (action: String, outcome: String, durationMs: Long, code: String?) -> Unit =
        { a, o, d, c -> SessionTrail.record(a, o, d, c) }

    /** A short, stable code for [t]: `not_found`, `io`, `oom`, or the class name. Never the message. */
    fun code(t: Throwable?): String {
        if (t == null) return "error"
        val raw = when (t) {
            is FileNotFoundException -> "not_found"
            is IOException -> "io"
            is OutOfMemoryError -> "oom"
            is SecurityException -> "security"
            else -> t.javaClass.simpleName.ifEmpty { "error" }
        }
        return sanitize(raw)
    }

    internal fun sanitize(raw: String): String = raw.replace(CODE_CHARS, "_").take(40).ifEmpty { "error" }

    /** Milliseconds since [startNs] (a [System.nanoTime] value). */
    fun since(startNs: Long): Long = (System.nanoTime() - startNs) / 1_000_000L

    fun ok(action: String, durationMs: Long) = record(action, SessionTrail.OK, durationMs, null)

    /** Finished, with a note such as `raster_fallback` (the file could only be copied as page pictures). */
    fun ok(action: String, durationMs: Long, code: String) = record(action, SessionTrail.OK, durationMs, sanitize(code))

    fun failed(action: String, durationMs: Long, code: String) = record(action, SessionTrail.FAILED, durationMs, sanitize(code))

    /** A caught failure; a coroutine cancelled because the screen closed is recorded as cancelled, not failed. */
    fun failed(action: String, durationMs: Long, error: Throwable?) =
        if (error is java.util.concurrent.CancellationException) record(action, SessionTrail.CANCELLED, durationMs, null)
        else failed(action, durationMs, code(error))

    private fun record(action: String, outcome: String, durationMs: Long, code: String?) {
        try { sink(action, outcome, durationMs.coerceAtLeast(0L), code) } catch (_: Throwable) {}
    }
}
