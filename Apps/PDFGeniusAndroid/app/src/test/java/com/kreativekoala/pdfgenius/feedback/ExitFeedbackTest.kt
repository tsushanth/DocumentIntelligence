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

    @Test fun versionLabel() {
        assertEquals("1.0", ExitFeedback.versionLabel("1.0", false))
        assertEquals("1.0+debug", ExitFeedback.versionLabel("1.0", true))
    }
}
