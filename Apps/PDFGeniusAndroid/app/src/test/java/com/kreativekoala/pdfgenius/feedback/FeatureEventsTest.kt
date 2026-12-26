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
        assertEquals(setOf("tool_opened_merge", "tool_opened_split", "tool_opened_compress", "tool_opened_convert", "tool_opened_ocr", "tool_opened_password", "tool_finished_merge", "tool_finished_split", "tool_finished_compress", "tool_finished_convert", "tool_finished_ocr", "pdf_imported", "pdf_viewed", "pdf_shared", "paywall_shown"), FeatureEvents.STEPS)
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
}
