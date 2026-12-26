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

    /** The fixed step names this app sends. Nothing else is accepted. */
    val STEPS: Set<String> = setOf(TOOL_OPENED_MERGE, TOOL_OPENED_SPLIT, TOOL_OPENED_COMPRESS, TOOL_OPENED_CONVERT, TOOL_OPENED_OCR, TOOL_OPENED_PASSWORD, TOOL_FINISHED_MERGE, TOOL_FINISHED_SPLIT, TOOL_FINISHED_COMPRESS, TOOL_FINISHED_CONVERT, TOOL_FINISHED_OCR, PDF_IMPORTED, PDF_VIEWED, PDF_SHARED, PAYWALL_SHOWN)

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
