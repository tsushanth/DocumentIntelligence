package com.kreativekoala.pdfgenius.feedback

import com.kreativekoala.usersignal.Answer
import com.kreativekoala.usersignal.FormFamily
import com.kreativekoala.usersignal.Origin
import com.kreativekoala.usersignal.Payload
import com.kreativekoala.usersignal.PromptContext
import com.kreativekoala.usersignal.PromptResult
import com.kreativekoala.usersignal.SignalStores
import com.kreativekoala.usersignal.Transport
import com.kreativekoala.usersignal.TransportResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExitFeedbackTest {
    private class Capture : Transport {
        val sent = ArrayList<Map<String, Any?>>()
        override val enabled = true
        override fun send(payload: Payload): TransportResult { sent.add(payload.toWire()); return TransportResult.Success }
    }

    @Test fun configIsValidAndSendsNoIds() {
        val c = ExitFeedback.config()
        assertEquals(emptyList<String>(), c.errors)
        assertEquals("pdfgenius", c.app)
        assertFalse(c.sendSigId)
        assertTrue(c.ctxKeys.isEmpty())
    }

    @Test fun cancelQuestionIsAskedOnceAndSendsNoId() {
        val t = Capture()
        val s = ExitFeedback.create(SignalStores.inMemory(), t)
        s.onSessionStart()
        val r = s.requestPrompt(ExitFeedback.TRIGGER_CANCEL, Origin.USER_ACTION, FormFamily.EXIT, PromptContext())
        assertTrue(r is PromptResult.Granted)
        (r as PromptResult.Granted).handle.answer(Answer(chips = listOf(ExitFeedback.LEAVING_REASONS.first().first)))
        s.flush()
        val answer = t.sent.single { it["type"] == "answer" }
        assertEquals("pdfgenius", answer["app"])
        assertEquals("exit", answer["form"])
        assertEquals(ExitFeedback.TRIGGER_CANCEL, answer["trigger"])
        assertNull(answer["sig_id"])
        assertTrue(s.requestPrompt(ExitFeedback.TRIGGER_CANCEL, Origin.USER_ACTION, FormFamily.EXIT, PromptContext()) is PromptResult.Denied)
    }

    @Test fun settingsRowOpens() {
        val s = ExitFeedback.create(SignalStores.inMemory(), Capture())
        s.onSessionStart()
        assertTrue(s.requestPrompt(ExitFeedback.TRIGGER_SETTINGS, Origin.USER_REQUESTED, FormFamily.EXIT, PromptContext()) is PromptResult.Granted)
    }

    @Test fun configHasTheThreeForms() {
        val forms = ExitFeedback.config().forms.associateBy { it.id }
        assertEquals(setOf("exit_cancel", "exit_settings", "return_after_gap"), forms.keys)
        assertEquals(setOf(ExitFeedback.TRIGGER_CANCEL), forms.getValue("exit_cancel").triggers)
        assertEquals(1, forms.getValue("exit_cancel").maxShows)
        assertEquals(setOf(ExitFeedback.TRIGGER_SETTINGS), forms.getValue("exit_settings").triggers)
        assertEquals(FormFamily.RETURN, forms.getValue("return_after_gap").family)
        assertEquals(setOf(ExitFeedback.TRIGGER_RETURN), forms.getValue("return_after_gap").triggers)
        assertEquals(1, forms.getValue("return_after_gap").maxShows)
    }

    @Test fun returnQuestionIsAutomaticOnceAndSendsTheTrigger() {
        val t = Capture()
        val s = ExitFeedback.create(SignalStores.inMemory(), t)
        s.onSessionStart()
        // Automatic questions stay quiet in the first seconds of a session (the app retries after 25 s).
        val early = s.requestPrompt(ExitFeedback.TRIGGER_RETURN, Origin.AUTOMATIC, FormFamily.RETURN, PromptContext())
        assertTrue(early is PromptResult.Denied)
        // As the user, the same form opens: proves the trigger routes to the RETURN form.
        val r = s.requestPrompt(ExitFeedback.TRIGGER_RETURN, Origin.USER_ACTION, FormFamily.RETURN, PromptContext())
        assertTrue(r is PromptResult.Granted)
        (r as PromptResult.Granted).handle.answer(Answer(chips = listOf("forgot")))
        s.flush()
        val answer = t.sent.single { it["type"] == "answer" }
        assertEquals("return", answer["form"])
        assertEquals(ExitFeedback.TRIGGER_RETURN, answer["trigger"])
        assertNull(answer["sig_id"])
    }

    @Test fun daysAway() {
        val day = 24L * 60 * 60 * 1000
        assertNull(ExitFeedback.daysAway(0L, 5 * day))
        assertNull(ExitFeedback.daysAway(10 * day, 5 * day))
        assertEquals(13L, ExitFeedback.daysAway(day, 14 * day + 1))
        assertEquals(14L, ExitFeedback.daysAway(day, 15 * day))
    }

    @Test fun versionLabel() {
        assertEquals("1.0", ExitFeedback.versionLabel("1.0", false))
        assertEquals("1.0+debug", ExitFeedback.versionLabel("1.0", true))
    }
}
