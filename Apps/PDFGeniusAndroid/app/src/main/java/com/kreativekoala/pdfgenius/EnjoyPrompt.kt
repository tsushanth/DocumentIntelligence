package com.kreativekoala.pdfgenius

import android.app.Activity
import android.content.Context
import com.kreativekoala.enjoy.Enjoy

/**
 * App glue for "Enjoying PDFGenius?" (RatingKit-Android `:enjoy`). The module owns eligibility (3 tool results on 3 different
 * days, or 5 in total; once per install; never after an answer or two dismissals) and stays away in a session where
 * RatingKit asked for a review or the WhatsNew card showed.
 *
 * A success is a tool that produced a file: merge, split or compress saving a new PDF, or convert saving images as PDF.
 * Offered only at calm moments: the viewer showing the PDF a tool just saved ([PLACEMENT_AFTER_TOOL_SAVE]) and the
 * document list ([PLACEMENT_DOCUMENTS]). Never inside a tool, the paywall or while a file is being processed.
 *
 * Card first (owner rule): Enjoying? is never offered before Google's review card was asked at least once on this install
 * ([noteCardAsked], set from RatingKit's AskAttempted event in RatingCounters). RatingKit asks on the first tool success
 * (minMoments 1, minDays 0), so the card always comes first; Enjoy never gates the card.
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

    /** Delay before offering, so the new PDF (or the list) is on screen first. */
    const val SHOW_DELAY_MS = 2000L

    private const val PREFS = "enjoy_prompt"
    private const val KEY_CARD_ASKED = "rating_card_asked"

    @Volatile private var viewerOffer = false

    /** RatingKit launched the Play review flow (whether or not Google drew the card). Persisted. */
    fun noteCardAsked(context: Context) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_CARD_ASKED, true).apply()
    }

    fun cardAskedOnce(context: Context): Boolean =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_CARD_ASKED, false)

    /** Enjoying? may be offered only after the review card was asked at least once (never before it). */
    fun mayOffer(cardAskedOnce: Boolean): Boolean = cardAskedOnce

    fun recordToolSuccess(context: Context, offerInViewer: Boolean) {
        // The same success feeds Google's review card (RatingKit) and Enjoying?; the card is asked first, see the KDoc.
        com.kreativekoala.ratingkit.RatingKit.recordSuccess(context)
        Enjoy.recordSuccess(context)
        if (offerInViewer) viewerOffer = true
    }

    /** True once after a tool saved a PDF and opened it in the viewer. */
    @Synchronized
    fun takeViewerOffer(): Boolean = viewerOffer.also { viewerOffer = false }

    fun maybeShow(activity: Activity, placement: String): Boolean {
        if (!mayOffer(cardAskedOnce(activity))) return false
        return Enjoy.maybeShow(activity, placement)
    }
}
