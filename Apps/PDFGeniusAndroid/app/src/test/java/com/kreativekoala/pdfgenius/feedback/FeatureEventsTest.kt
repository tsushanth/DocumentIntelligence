package com.kreativekoala.pdfgenius.feedback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FeatureEventsTest {
    private class MapStore : Activation.Store {
        val m = mutableMapOf<String, String>()
        override fun get(key: String) = m[key]
        override fun put(key: String, value: String) { m[key] = value }
    }

    private val any = FeatureEvents.STEPS.first()

    @Test fun knownStepsMapToStepPrefixedTriggers() {
        for (s in FeatureEvents.STEPS) assertEquals("step.$s", FeatureEvents.trigger(s))
    }

    @Test fun unknownStepsAreDropped() {
        assertNull(FeatureEvents.trigger("my_document.pdf"))
        assertNull(FeatureEvents.trigger(""))
        val sent = mutableListOf<String>()
        FeatureEvents.Tracker(MapStore(), FeatureEvents.STEPS, { "2026-12-26" }) { sent += it; true }.step("free text")
        assertEquals(emptyList<String>(), sent)
    }

    @Test fun triggersFitTheServerRule() {
        // app_lifecycle ingest: ^[A-Za-z0-9][A-Za-z0-9_.-]{0,47}$, with room for the ".robot" / ".prtest" tag.
        val rule = Regex("^[A-Za-z0-9][A-Za-z0-9_.-]{0,40}$")
        for (s in FeatureEvents.STEPS) assertTrue(s, rule.matches(FeatureEvents.trigger(s)!!))
    }

    @Test fun eachStepOncePerDay() {
        val store = MapStore(); val sent = mutableListOf<String>(); var day = "2026-12-26"
        val t = FeatureEvents.Tracker(store, FeatureEvents.STEPS, { day }) { sent += it; true }
        t.step(any); t.step(any)
        day = "2026-12-27"; t.step(any)
        assertEquals(listOf("step.$any", "step.$any"), sent)
    }

    @Test fun failedSendRetriesSameDayOnly() {
        val store = MapStore(); val sent = mutableListOf<String>(); var online = false; var day = "2026-12-26"
        val t = FeatureEvents.Tracker(store, FeatureEvents.STEPS, { day }) { if (online) { sent += it; true } else false }
        t.step(any)
        online = true; t.flush()
        assertEquals(listOf("step.$any"), sent)
        online = false; day = "2026-12-27"; t.step(any)
        online = true; day = "2026-12-28"; t.flush()
        assertEquals(listOf("step.$any"), sent) // the 27th's failed send is dropped, not sent under the 28th
    }

    @Test fun stepListIsComplete() {
        assertEquals(setOf("tool_opened_merge", "tool_opened_split", "tool_opened_compress", "tool_opened_convert", "tool_opened_ocr", "tool_opened_password", "tool_finished_merge", "tool_finished_split", "tool_finished_compress", "tool_finished_convert", "tool_finished_ocr", "pdf_imported", "pdf_viewed", "pdf_shared", "paywall_shown",
            "pdf_import_fail", "pdf_import_fail_unreadable", "tool_failed_merge", "tool_failed_split", "tool_failed_compress", "tool_failed_convert", "tool_failed_ocr", "ocr_no_text",
            "pdf_view_fail", "pdf_view_fail_missing", "purchase_ok", "purchase_pending", "purchase_cancelled", "purchase_owned", "purchase_fail_network", "purchase_fail_other", "tap_failed",
            "update_prompt_shown", "update_accepted", "update_dismissed", "update_installed", "fallback_store_opened",
            "whats_new_shown", "whats_new_dismissed"), FeatureEvents.STEPS)
    }

    @Test fun everyToolRouteHasOpenedAndFinishedSteps() {
        val routes = listOf(
            com.kreativekoala.pdfgenius.ui.tools.ToolRoute.MERGE, com.kreativekoala.pdfgenius.ui.tools.ToolRoute.SPLIT,
            com.kreativekoala.pdfgenius.ui.tools.ToolRoute.COMPRESS, com.kreativekoala.pdfgenius.ui.tools.ToolRoute.CONVERT,
            com.kreativekoala.pdfgenius.ui.tools.ToolRoute.OCR, com.kreativekoala.pdfgenius.ui.tools.ToolRoute.PASSWORD,
        )
        for (r in routes) {
            val tool = r.removePrefix("tool_")
            assertTrue(r, "tool_opened_$tool" in FeatureEvents.STEPS)
            // Password is a coming-soon screen: it can be opened but never finishes.
            if (tool != "password") assertTrue(r, "tool_finished_$tool" in FeatureEvents.STEPS)
        }
    }

    // ---- failure counters (owner 2026-12-26) ----

    private fun captured(block: () -> Unit): List<String> {
        val seen = mutableListOf<String>()
        FeatureEvents.testSink = { seen += it }
        try { block() } finally { FeatureEvents.testSink = null }
        return seen
    }

    @Test fun everyToolThatCanFinishCanAlsoFail() {
        for (s in FeatureEvents.STEPS.filter { it.startsWith("tool_finished_") }) {
            assertTrue(s, s.replace("tool_finished_", "tool_failed_") in FeatureEvents.STEPS)
        }
    }

    @Test fun caughtToolErrorIsCountedButCancellationIsNot() {
        assertEquals(listOf("tool_failed_merge"), captured { FeatureEvents.recordFailure(FeatureEvents.TOOL_FAILED_MERGE, IllegalStateException("x")) })
        assertEquals(emptyList<String>(), captured { FeatureEvents.recordFailure(FeatureEvents.TOOL_FAILED_MERGE, kotlinx.coroutines.CancellationException("closed")) })
    }

    @Test fun ocrWithNoTextIsCountedAndTextIsNot() {
        assertEquals(listOf("ocr_no_text"), captured { FeatureEvents.recordOcrResult("  \n ") })
        assertEquals(emptyList<String>(), captured { FeatureEvents.recordOcrResult("Invoice 42") })
        // The engine returns a fixed message, not "", when nothing was found (seen on the phone test).
        assertEquals(listOf("ocr_no_text"), captured { FeatureEvents.recordOcrResult(com.kreativekoala.pdfgenius.tools.PdfToolsEngine.NO_TEXT_MESSAGE) })
        assertTrue(FeatureEvents.ocrFoundText("Invoice 42"))
        assertTrue(!FeatureEvents.ocrFoundText(com.kreativekoala.pdfgenius.tools.PdfToolsEngine.NO_TEXT_MESSAGE))
    }

    @Test fun purchaseResponseCodesMapToFixedBuckets() {
        val c = com.android.billingclient.api.BillingClient.BillingResponseCode::class.java
        fun code(name: String) = c.getField(name).getInt(null)
        assertEquals("purchase_ok", FeatureEvents.purchaseStep(code("OK"), purchased = true))
        assertEquals("purchase_pending", FeatureEvents.purchaseStep(code("OK"), purchased = false))
        assertEquals("purchase_cancelled", FeatureEvents.purchaseStep(code("USER_CANCELED")))
        assertEquals("purchase_owned", FeatureEvents.purchaseStep(code("ITEM_ALREADY_OWNED")))
        for (n in listOf("SERVICE_DISCONNECTED", "SERVICE_UNAVAILABLE", "BILLING_UNAVAILABLE", "NETWORK_ERROR")) assertEquals(n, "purchase_fail_network", FeatureEvents.purchaseStep(code(n)))
        for (n in listOf("ERROR", "DEVELOPER_ERROR", "ITEM_UNAVAILABLE", "FEATURE_NOT_SUPPORTED", "ITEM_NOT_OWNED")) assertEquals(n, "purchase_fail_other", FeatureEvents.purchaseStep(code(n)))
        for (code in -3..12) assertTrue("$code", FeatureEvents.purchaseStep(code) in FeatureEvents.STEPS)
    }

    @Test fun failureStepsAreSentOnlyOncePerDayLikeTheOthers() {
        val sent = mutableListOf<String>()
        val t = FeatureEvents.Tracker(MapStore(), FeatureEvents.STEPS, { "2026-12-26" }) { sent += it; true }
        t.step(FeatureEvents.PDF_IMPORT_FAIL_UNREADABLE); t.step(FeatureEvents.PDF_IMPORT_FAIL_UNREADABLE); t.step(FeatureEvents.PURCHASE_FAIL_NETWORK)
        assertEquals(listOf("step.pdf_import_fail_unreadable", "step.purchase_fail_network"), sent)
    }
}
