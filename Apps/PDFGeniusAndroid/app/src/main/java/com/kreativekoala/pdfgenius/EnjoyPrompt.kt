package com.kreativekoala.pdfgenius

import android.app.Activity
import android.content.Context
import com.kreativekoala.enjoy.Enjoy

/**
 * App glue for "Enjoying PDFGenius?" (RatingKit-Android `:enjoy`). The module owns eligibility: any tool result counts, from
 * the first one; at most once per app session and only in a session with a tool result; after Yes 14 days, after No 3 days,
 * after a dismissal the next session. Never in a session where RatingKit asked for a review or the WhatsNew card showed.
 *
 * A success is a tool that produced a result: merge, split or compress saving a new PDF, convert saving images as PDF
 * ([recordToolSuccess], which also feeds RatingKit), or OCR extracting text ([recordOcrSuccess], Enjoy only, so the review
 * card's schedule does not change). Offered only at calm moments, each right after RatingKit.askIfPending: the viewer showing
 * the PDF a tool just saved ([PLACEMENT_AFTER_TOOL_SAVE]), the OCR result ([PLACEMENT_AFTER_OCR]) and the document list
 * ([PLACEMENT_DOCUMENTS]). Never inside a tool while it works, on the paywall or while a file is being processed.
 *
 * The Enjoy answer never decides anything about Google's review card.
 *
 * Sink: EmailSink. Nothing is sent to a server: Yes and Skip go nowhere, and a typed "What could be better?" note opens the
 * mail app addressed to support, which the person sends themselves. HttpSink (kreativekoala.llc/api/feedback) needs Play
 * Data safety to declare App activity for this app first, which was not confirmed on 2026-12-19.
 */
object EnjoyPrompt {
    const val SUPPORT_EMAIL = "support@kreativekoala.llc"

    const val APP_NAME = "PDFGenius"
    const val PLACEMENT_AFTER_TOOL_SAVE = "after_tool_save"
    const val PLACEMENT_DOCUMENTS = "documents"
    const val PLACEMENT_AFTER_OCR = "after_ocr"

    /** Delay before offering, so the new PDF (or the list) is on screen first. */
    const val SHOW_DELAY_MS = 2000L

    @Volatile private var viewerOffer = false

    fun recordToolSuccess(context: Context, offerInViewer: Boolean) {
        // The same success feeds Google's review card (RatingKit) and Enjoying?; each placement asks RatingKit first.
        com.kreativekoala.pdfgenius.feedback.Activation.coreDone()
        com.kreativekoala.ratingkit.RatingKit.recordSuccess(context)
        Enjoy.recordSuccess(context, "tool_finished")
        if (offerInViewer) viewerOffer = true
    }

    /** OCR extracted text: an Enjoy success only (OCR never fed the review card, and its schedule stays as it is). */
    fun recordOcrSuccess(context: Context) = Enjoy.recordSuccess(context, "ocr_done")

    /** True once after a tool saved a PDF and opened it in the viewer. */
    @Synchronized
    fun takeViewerOffer(): Boolean = viewerOffer.also { viewerOffer = false }

    fun maybeShow(activity: Activity, placement: String): Boolean {
        return Enjoy.maybeShow(activity, placement)
    }
}
