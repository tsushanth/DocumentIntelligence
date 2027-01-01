package com.kreativekoala.pdfgenius.feedback

import com.kreativekoala.enjoy.SessionTrail
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.util.concurrent.CancellationException

/**
 * A plain "Enjoying PDFGenius?" No (no reasons, no text) used to arrive with placement only (fix harness h-db7886b2b1): the app
 * never set a context provider, so nothing said what the person had just done. These check the trail is wired and says it.
 */
class TrailTest {
    private val records = mutableListOf<List<Any?>>()
    private val original = Trail.sink

    @Before fun capture() { Trail.sink = { a, o, d, c -> records += listOf(a, o, d, c) } }
    @After fun restore() { Trail.sink = original }

    @Test fun errorCodesAreShortAndStable() {
        assertEquals("not_found", Trail.code(FileNotFoundException("/data/user/0/Tax return 2026.pdf")))
        assertEquals("io", Trail.code(IOException("x")))
        assertEquals("oom", Trail.code(OutOfMemoryError("y")))
        assertEquals("IllegalStateException", Trail.code(IllegalStateException("private message")))
        assertEquals("error", Trail.code(null))
        assertEquals("a_b", Trail.sanitize("a b"))
    }

    @Test fun neverCarriesAMessage() {
        Trail.failed(Trail.MERGE, 1200, IllegalStateException("Bank statement.pdf"))
        assertEquals(listOf(Trail.MERGE, SessionTrail.FAILED, 1200L, "IllegalStateException"), records.single())
    }

    @Test fun closedScreenIsCancelledNotFailed() {
        Trail.failed(Trail.OCR, 50, CancellationException("left"))
        assertEquals(listOf(Trail.OCR, SessionTrail.CANCELLED, 50L, null), records.single())
    }

    @Test fun recordsReachSessionTrailSnapshot() {
        Trail.sink = original
        Trail.failed(Trail.COMPRESS, 2500, "io")
        val snap = SessionTrail.snapshot()
        assertEquals(Trail.COMPRESS, snap["last_action"])
        assertEquals(SessionTrail.FAILED, snap["last_outcome"])
        assertEquals("io", snap["last_error_code"])
    }

    /** The trail rides on Yes / No only if the app hands it to Enjoy, and only if the main actions record into it. */
    @Test fun wiredIntoTheAppAndEveryMainAction() {
        val root = "src/main/java/com/kreativekoala/pdfgenius/"
        val app = File(root + "PDFGeniusApplication.kt").readText()
        assertTrue(app.contains("com.kreativekoala.enjoy.SessionTrail.init(this)"))
        assertTrue(app.contains("com.kreativekoala.enjoy.Enjoy.setContextProvider { com.kreativekoala.enjoy.SessionTrail.snapshot() }"))
        assertTrue(app.indexOf("Enjoy.setContextProvider") > app.indexOf("Enjoy.init("))
        for ((file, action) in listOf(
            "tools/merge/MergeToolViewModel.kt" to "MERGE",
            "tools/split/SplitToolViewModel.kt" to "SPLIT",
            "tools/compress/CompressToolViewModel.kt" to "COMPRESS",
            "tools/compress/CompressToolViewModel.kt" to "COMPRESS_SAVE",
            "tools/convert/ConvertToolViewModel.kt" to "CONVERT",
            "tools/convert/ConvertToolViewModel.kt" to "CONVERT_SAVE",
            "tools/ocr/OcrToolViewModel.kt" to "OCR",
            "tools/PdfFileImporter.kt" to "IMPORT",
        )) {
            val src = File(root + file).readText()
            assertTrue("$file ok $action", src.contains("Trail.ok(Trail.$action,"))
            assertTrue("$file failed $action", src.contains("Trail.failed(Trail.$action, Trail.since(startedNs), e)"))
        }
    }
}
