package com.kreativekoala.pdfgenius.feedback

import android.content.Context
import android.os.Build
import com.kreativekoala.pdfgenius.BuildConfig
import com.kreativekoala.usersignal.CounterEvent
import com.kreativekoala.usersignal.FormFamily
import com.kreativekoala.usersignal.LifecycleEvent
import com.kreativekoala.usersignal.Payload
import com.kreativekoala.usersignal.TransportResult
import com.kreativekoala.usersignal.Transports
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.Executors

/**
 * Which PDFGenius features get used? Id-free daily feature counters (owner Yes 2026-12-26, dashboard row 31 "feature events").
 *
 * Each step name (see [STEPS]) is sent at most once per install per UTC day as the counter `step.<name>`, so a day's count
 * is the number of installs that used that feature that day. Same endpoint, key and body as [Activation] and [RatingCounters]
 * (Supabase app_lifecycle.prompt_counters, family pulse, event shown) with the WireExtras device facts for robot filtering;
 * robots and non-Play installs are tagged ".robot" on the trigger. No install id, no content, no file or document names, no
 * free text: only the fixed step names below. Debug builds send nothing. A send that fails for a network reason is retried
 * later the same day (next use or next app start); a day that has passed is dropped, never sent under the wrong day.
 * Same design as the other apps' FeatureEvents (Sketchly, BabyChrono, Moments, NutriWise).
 */
object FeatureEvents {
    const val PREFIX = "step."
    private const val PREFS = "feature_step_counters"
    private const val PENDING = "pending:"

    /** Merge tool opened. */
    const val TOOL_OPENED_MERGE = "tool_opened_merge"
    /** Split tool opened. */
    const val TOOL_OPENED_SPLIT = "tool_opened_split"
    /** Compress tool opened. */
    const val TOOL_OPENED_COMPRESS = "tool_opened_compress"
    /** Convert tool opened. */
    const val TOOL_OPENED_CONVERT = "tool_opened_convert"
    /** OCR tool opened. */
    const val TOOL_OPENED_OCR = "tool_opened_ocr"
    /** Password tool opened (coming soon screen: a demand count). */
    const val TOOL_OPENED_PASSWORD = "tool_opened_password"
    /** Merge saved a PDF. */
    const val TOOL_FINISHED_MERGE = "tool_finished_merge"
    /** Split saved a PDF. */
    const val TOOL_FINISHED_SPLIT = "tool_finished_split"
    /** Compress saved a PDF. */
    const val TOOL_FINISHED_COMPRESS = "tool_finished_compress"
    /** Convert saved page images. */
    const val TOOL_FINISHED_CONVERT = "tool_finished_convert"
    /** OCR extracted text. */
    const val TOOL_FINISHED_OCR = "tool_finished_ocr"
    /** A PDF was added to the library. */
    const val PDF_IMPORTED = "pdf_imported"
    /** A PDF was opened in the viewer. */
    const val PDF_VIEWED = "pdf_viewed"
    /** A PDF was shared. */
    const val PDF_SHARED = "pdf_shared"
    /** The Pro sheet opened (OCR free allowance used up, or from Settings). */
    const val PAYWALL_SHOWN = "paywall_shown"

    // Failure counters (owner 2026-12-26 "add the failure counts"): a broken feature must look different from an unused one.
    /** A picked file could not be copied in (no stream or a read error), in the library or in a tool. */
    const val PDF_IMPORT_FAIL = "pdf_import_fail"
    /** A picked file is not a readable PDF (wrong type, damaged or password-protected). */
    const val PDF_IMPORT_FAIL_UNREADABLE = "pdf_import_fail_unreadable"
    /** Merge showed an error instead of saving. */
    const val TOOL_FAILED_MERGE = "tool_failed_merge"
    /** Split showed an error instead of saving. */
    const val TOOL_FAILED_SPLIT = "tool_failed_split"
    /** Compress (or saving its result) showed an error. */
    const val TOOL_FAILED_COMPRESS = "tool_failed_compress"
    /** Convert (or saving its images) showed an error. */
    const val TOOL_FAILED_CONVERT = "tool_failed_convert"
    /** OCR showed an error. */
    const val TOOL_FAILED_OCR = "tool_failed_ocr"
    /** OCR ran but found no text. */
    const val OCR_NO_TEXT = "ocr_no_text"
    /** The viewer could not open the PDF's pages. */
    const val PDF_VIEW_FAIL = "pdf_view_fail"
    /** The viewer was opened for a document that is no longer in the library. */
    const val PDF_VIEW_FAIL_MISSING = "pdf_view_fail_missing"
    /** A purchase completed (Play returned OK with a purchased item). */
    const val PURCHASE_OK = "purchase_ok"
    /** Play returned OK but the purchase is still pending. */
    const val PURCHASE_PENDING = "purchase_pending"
    /** The person backed out of Play's purchase sheet. */
    const val PURCHASE_CANCELLED = "purchase_cancelled"
    /** Play said the item is already owned (purchases are reloaded). */
    const val PURCHASE_OWNED = "purchase_owned"
    /** Billing was unreachable (network, service down or disconnected, billing unavailable). */
    const val PURCHASE_FAIL_NETWORK = "purchase_fail_network"
    /** Any other billing error (developer error, item unavailable, error, feature not supported). */
    const val PURCHASE_FAIL_OTHER = "purchase_fail_other"

    /** A tap hit a failure that now shows a message instead of doing nothing (no app for a link, picker missing, page render failed, nothing saved). */
    const val TAP_FAILED = "tap_failed"

    /** In-app update events (RatingKit-Android :update), names only: Play's update dialog or the update card shown/answered,
     *  an update installed, the Play Store page opened instead, the What's new card shown/dismissed. */
    val UPDATE_STEPS: Set<String> = setOf(
        "update_prompt_shown", "update_accepted", "update_dismissed", "update_installed", "fallback_store_opened",
        "whats_new_shown", "whats_new_dismissed",
    )

    /** The fixed step names this app sends. Nothing else is accepted. */
    val STEPS: Set<String> = setOf(TOOL_OPENED_MERGE, TOOL_OPENED_SPLIT, TOOL_OPENED_COMPRESS, TOOL_OPENED_CONVERT, TOOL_OPENED_OCR, TOOL_OPENED_PASSWORD, TOOL_FINISHED_MERGE, TOOL_FINISHED_SPLIT, TOOL_FINISHED_COMPRESS, TOOL_FINISHED_CONVERT, TOOL_FINISHED_OCR, PDF_IMPORTED, PDF_VIEWED, PDF_SHARED, PAYWALL_SHOWN,
        PDF_IMPORT_FAIL, PDF_IMPORT_FAIL_UNREADABLE, TOOL_FAILED_MERGE, TOOL_FAILED_SPLIT, TOOL_FAILED_COMPRESS, TOOL_FAILED_CONVERT, TOOL_FAILED_OCR, OCR_NO_TEXT,
        PDF_VIEW_FAIL, PDF_VIEW_FAIL_MISSING, PURCHASE_OK, PURCHASE_PENDING, PURCHASE_CANCELLED, PURCHASE_OWNED, PURCHASE_FAIL_NETWORK, PURCHASE_FAIL_OTHER, TAP_FAILED) + UPDATE_STEPS

    /** The step for a Play Billing response code (BillingClient.BillingResponseCode values). [purchased]: an item came back PURCHASED. */
    fun purchaseStep(responseCode: Int, purchased: Boolean = false): String = when (responseCode) {
        0 -> if (purchased) PURCHASE_OK else PURCHASE_PENDING // OK
        1 -> PURCHASE_CANCELLED // USER_CANCELED
        7 -> PURCHASE_OWNED // ITEM_ALREADY_OWNED
        -1, 2, 3, 12 -> PURCHASE_FAIL_NETWORK // SERVICE_DISCONNECTED, SERVICE_UNAVAILABLE, BILLING_UNAVAILABLE, NETWORK_ERROR
        else -> PURCHASE_FAIL_OTHER
    }

    /** After OCR ran: counts a run that found no text (a run with text is counted as tool_finished_ocr on the result screen). */
    fun recordOcrResult(text: String) {
        if (!ocrFoundText(text)) record(OCR_NO_TEXT)
    }

    /** True when OCR produced real text (not blank and not the engine's "no text" message). */
    fun ocrFoundText(text: String): Boolean = text.isNotBlank() && text != com.kreativekoala.pdfgenius.tools.PdfToolsEngine.NO_TEXT_MESSAGE

    /** Counts [step] for a caught failure, but not for a coroutine cancelled because the screen closed. */
    fun recordFailure(step: String, e: Throwable) {
        if (e is java.util.concurrent.CancellationException) return
        record(step)
    }

    /** Tests only: sees every step passed to [record], even with no tracker (debug/JVM), so a test can check a failure path fires. */
    @Volatile internal var testSink: ((String) -> Unit)? = null

    /** The counter trigger for [step], or null when the step is not in [STEPS]. */
    fun trigger(step: String): String? = if (step in STEPS) PREFIX + step else null

    /** Pure once-per-day logic (unit tested). [send] returns true when the item is done (sent or refused for good). */
    class Tracker(
        private val store: Activation.Store,
        private val allowed: Set<String>,
        private val today: () -> String,
        private val send: (String) -> Boolean,
    ) {
        fun step(name: String) {
            if (name !in allowed) return
            val day = today()
            if (store.get(name) == day) return
            if (send(PREFIX + name)) {
                store.put(name, day)
                store.put(PENDING + name, "")
            } else {
                store.put(PENDING + name, day)
            }
        }

        /** Re-sends today's steps whose send failed; older ones are dropped. */
        fun flush() {
            val day = today()
            for (name in allowed) {
                val p = store.get(PENDING + name)
                if (p.isNullOrEmpty()) continue
                if (p != day) { store.put(PENDING + name, ""); continue }
                step(name)
            }
        }
    }

    private val io = Executors.newSingleThreadExecutor { r -> Thread(r, "feature-step-counters").apply { isDaemon = true } }
    @Volatile private var tracker: Tracker? = null

    /** Call once from app start (after the WireExtras supplier is set). Never throws, never blocks. */
    fun init(context: Context) {
        try {
            if (tracker != null) return
            if (BuildConfig.DEBUG || Build.VERSION.SDK_INT < 26 || BuildConfig.EXIT_FEEDBACK_KEY.isBlank()) return
            val app = context.applicationContext
            val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val store = object : Activation.Store {
                override fun get(key: String): String? = prefs.getString(key, null)
                override fun put(key: String, value: String) { prefs.edit().putString(key, value).apply() }
            }
            val robot = com.kreativekoala.ratingkit.RobotDevice.reason(app)
            val t = Tracker(store, STEPS, ::utcDay) { trigger -> deliver(com.kreativekoala.ratingkit.RobotDevice.tagTrigger(trigger, robot)) }
            tracker = t
            io.execute { try { t.flush() } catch (_: Throwable) {} }
        } catch (_: Throwable) {
        }
    }

    /** A feature was used ([step] is one of [STEPS]; anything else is dropped). Safe from any thread; never throws. */
    fun record(step: String) {
        testSink?.let { try { it(step) } catch (_: Throwable) {} }
        val t = tracker ?: return
        try { io.execute { try { t.step(step) } catch (_: Throwable) {} } } catch (_: Throwable) {}
    }

    private fun utcDay(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }.format(Date())

    private fun deliver(trigger: String): Boolean {
        val payload = Payload.CounterPayload(CounterEvent(RatingCounters.APP_ID, utcDay(), FormFamily.PULSE, trigger, LifecycleEvent.SHOWN))
        return when (Transports.create(RatingCounters.BASE_URL, BuildConfig.EXIT_FEEDBACK_KEY).send(payload)) {
            is TransportResult.Retry -> false
            else -> true
        }
    }
}
