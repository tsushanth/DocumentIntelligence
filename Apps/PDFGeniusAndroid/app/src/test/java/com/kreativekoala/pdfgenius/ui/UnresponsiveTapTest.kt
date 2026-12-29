package com.kreativekoala.pdfgenius.ui

import com.kreativekoala.pdfgenius.billing.pendingPurchaseMessage
import com.kreativekoala.pdfgenius.billing.restoreResultMessage
import com.kreativekoala.pdfgenius.tools.convert.convertResultError
import com.kreativekoala.pdfgenius.tools.convert.saveResultError
import com.kreativekoala.pdfgenius.tools.convert.savedMessage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Audit 2026-12-29: every tap ends in navigation, a state change, progress or a message. */
class UnresponsiveTapTest {
    private val src = File("src/main/java/com/kreativekoala/pdfgenius")

    /** Empty content: a PDF that converts to zero pages says so instead of showing the same button again. */
    @Test fun convertWithNoPagesShowsAMessage() {
        assertEquals(Notice.NO_PAGES_CONVERTED, convertResultError(0))
        assertNull(convertResultError(3))
    }

    @Test fun savingZeroImagesIsAnErrorNotSilence() {
        assertEquals(Notice.NOTHING_SAVED, saveResultError(0))
        assertNull(saveResultError(2))
    }

    @Test fun convertSuccessSaysWhereImagesWent() {
        assertEquals("Saved 1 image to Pictures/PDFGenius", savedMessage(1, 33))
        assertEquals("Saved 4 images to PDFGenius's Pictures folder", savedMessage(4, 28))
    }

    @Test fun restoreAlwaysEndsWithAMessage() {
        val offline = restoreResultMessage(connected = false, isPro = false)
        val none = restoreResultMessage(connected = true, isPro = false)
        val pro = restoreResultMessage(connected = true, isPro = true)
        assertTrue(offline.contains("Couldn't reach Google Play"))
        assertTrue(none.contains("No active Pro subscription"))
        assertTrue(pro.contains("Pro is active"))
        assertEquals(3, setOf(offline, none, pro).size)
        assertTrue(pendingPurchaseMessage().contains("pending"))
    }

    /** No picker is launched raw: a disabled Files app would throw ActivityNotFoundException. */
    @Test fun everyPickerGoesThroughNotice() {
        val raw = src.walkTopDown().filter { it.extension == "kt" }
            .filter { Regex("""(picker|importLauncher)\.launch\(""").containsMatchIn(it.readText()) }
            .map { it.name }.toList()
        assertEquals(emptyList<String>(), raw)
    }

    /** No link or intent fails silently (runCatching around startActivity hid "no app" from the person). */
    @Test fun noSilentStartActivity() {
        val silent = src.walkTopDown().filter { it.extension == "kt" }
            .filter { Regex("""runCatching\s*\{\s*context\.startActivity""").containsMatchIn(it.readText()) }
            .map { it.name }.toList()
        assertEquals(emptyList<String>(), silent)
        val viewer = File(src, "ui/viewer/PdfViewerScreen.kt").readText()
        assertFalse(viewer.contains("context.startActivity(Intent.createChooser"))
        assertTrue(viewer.contains("Notice.FILE_MISSING"))
    }

    /** A PDF with no pages ends the viewer's spinner with a message; a page that fails to draw says so. */
    @Test fun viewerNeverSpinsForever() {
        val viewer = File(src, "ui/viewer/PdfViewerScreen.kt").readText()
        assertTrue(viewer.contains("Notice.PDF_HAS_NO_PAGES"))
        assertTrue(viewer.contains("Notice.PAGE_RENDER_FAILED"))
    }

    @Test fun settingsFeedbackFallsBackToAMessage() {
        val settings = File(src, "ui/settings/PDFSettingsScreen.kt").readText()
        assertTrue(settings.contains("Notice.FEEDBACK_UNAVAILABLE"))
        assertNotNull(Regex("""fun onSettingsFeedback\(context: Context\): Boolean""").find(File(src, "feedback/ExitFeedback.kt").readText()))
    }
}
