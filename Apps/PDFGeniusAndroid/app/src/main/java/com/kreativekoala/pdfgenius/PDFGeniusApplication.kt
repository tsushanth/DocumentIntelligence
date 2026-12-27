package com.kreativekoala.pdfgenius

import android.app.Application
import com.kreativekoala.pdfgenius.tools.PdfFileImporter
import com.kreativekoala.ratingkit.RatingKit
import dagger.hilt.android.HiltAndroidApp

@HiltAndroidApp
class PDFGeniusApplication : Application() {

    companion object {
        /** Ask on the first tool success, same day (as the apps that do ask: MeetingMind, RiddleVerse, TidyMail), so the card comes before Enjoying?. */
        val RATING_CONFIG = com.kreativekoala.ratingkit.RatingPolicy.Config(minMoments = 1, minDaysSinceFirstOpen = 0)
    }

    override fun onCreate() {
        super.onCreate()
        // Device facts on every UserSignalKit answer and counter (robot filtering, owner 2026-12-25). Evaluated on the sender's thread.
        com.kreativekoala.usersignal.WireExtras.supplier = { com.kreativekoala.ratingkit.DeviceTags.fields(this) }

        // Mirrors iOS PDFGeniusApp.init()'s RatingKit.configure(appId: "pdfgenius", ...)
        // and RatingKit.shared.trackAppOpen(). RatingKit-Android's trigger model
        // (trackAppOpen / trackAction / trackPurchase) mirrors the iOS one directly.
        // Review card and "Enjoying?" events as id-free daily counters (app_lifecycle.prompt_counters, family pulse). Before RatingKit.init.
        com.kreativekoala.pdfgenius.feedback.RatingCounters.init(this)
        // First open and first core action (a finished PDF tool) as two once-per-install, id-free counters (Activation.kt, dashboard row 26).
        com.kreativekoala.pdfgenius.feedback.Activation.start(this)
        // Feature use (each tool opened/finished, import, view, share, paywall) as id-free daily counters (FeatureEvents.kt, dashboard row 31).
        com.kreativekoala.pdfgenius.feedback.FeatureEvents.init(this)
        RatingKit.init(this, appId = "pdfgenius_android", config = RATING_CONFIG)
        com.kreativekoala.whatsnew.WhatsNew.init(this)
        // "Enjoying PDFGenius?" (RatingKit-Android :enjoy): answers and No reasons (never typed text) to /api/feedback, the email step as before (feedback/ReasonsSink.kt).
        com.kreativekoala.enjoy.Enjoy.init(this, com.kreativekoala.enjoy.Enjoy.Config(appName = EnjoyPrompt.APP_NAME, sink = com.kreativekoala.pdfgenius.feedback.ReasonsSink(EnjoyPrompt.SUPPORT_EMAIL), replyEmail = "support@kreativekoala.llc"))

        // Temporary copies made by the tools are only needed while a tool is open.
        Thread { PdfFileImporter.clearScratch(this) }.start()

        // TODO(business decision): iOS wires TikTok Events SDK, Facebook SDK, and
        // Apple Search Ads attribution (AttributionService) in PDFGeniusApp.init().
        // Android equivalents (Meta/TikTok Android SDKs, Google Play install
        // referrer / Play Install Referrer API for attribution) are deliberately
        // NOT wired here — those require fresh app-level credentials per platform
        // and are a business/marketing decision, not something to fabricate.

        // TODO(business decision): iOS configures StoreManager.shared.configure(...)
        // (StoreKit 2 via PaywallKit) and PromoOfferKit.configure(...) pointing at
        // https://paywallkit-api.fly.dev with real product IDs
        // (pdfgenius_pro_annual / pdfgenius_pro_monthly). The Android equivalent
        // needs: (1) a Play Console app + real subscription product IDs, and
        // (2) a Google Play Billing client wired to PaywallKit-Android's
        // PaywallManager. Left as TODO in SubscriptionRepository — do not invent
        // product IDs or a RevenueCat/PaywallKit-API project here.
    }
}
