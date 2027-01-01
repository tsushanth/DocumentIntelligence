package com.kreativekoala.pdfgenius.feedback

import com.kreativekoala.enjoy.EmailSink
import com.kreativekoala.enjoy.Feedback
import com.kreativekoala.enjoy.FeedbackSink
import com.kreativekoala.enjoy.HttpSink
import com.kreativekoala.enjoy.SessionTrail

/**
 * Where "Enjoying PDFGenius?" answers go (row 24 feedback coverage, owner approved 2026-12-27).
 *
 * Every answer also goes to our feedback endpoint (kreativekoala.llc/api/feedback, the same [HttpSink] every other app uses):
 * Yes or No, where the card was shown, the random per-card prompt id, the No reasons picked from the fixed list, the last
 * finished action and a recent error code, with the device facts the kit adds. Typed text is NEVER sent there: [serverCopy]
 * drops it. The email step is unchanged: the full answer, typed text included, still goes to [email], which opens the mail app
 * addressed to support only when there are reasons or text, exactly as before. No new screen and no new text.
 *
 * The kit attaches the context provider's values ([SessionTrail.snapshot], set in PDFGeniusApplication) only to its own
 * HttpSink, not to a wrapping sink like this one, so the server copy adds [context] itself when the kit left it empty: the
 * last actions (import, tool runs and saves), their outcome, short code and wait (feedback/Trail.kt). Ids and timings only.
 */
class ReasonsSink(
    private val email: FeedbackSink,
    private val server: FeedbackSink = HttpSink(),
    private val context: () -> Map<String, String> = { SessionTrail.snapshot() },
) : FeedbackSink {
    constructor(supportEmail: String) : this(EmailSink(supportEmail), HttpSink())

    override fun send(feedback: Feedback) {
        try { server.send(withContext(serverCopy(feedback))) } catch (_: Throwable) { }
        try { email.send(feedback) } catch (_: Throwable) { }
    }

    private fun withContext(feedback: Feedback): Feedback {
        if (feedback.context.isNotEmpty()) return feedback
        val ctx = try { context() } catch (_: Throwable) { emptyMap() }
        return if (ctx.isEmpty()) feedback else feedback.copy(context = ctx)
    }

    companion object {
        /** What the server gets: the answer without any typed text. */
        fun serverCopy(feedback: Feedback): Feedback = feedback.copy(text = null)
    }
}
