package com.kreativekoala.pdfgenius.feedback

import android.content.Context
import android.os.Build
import com.kreativekoala.pdfgenius.BuildConfig
import com.kreativekoala.usersignal.AndroidSignalStores
import com.kreativekoala.usersignal.BusyReason
import com.kreativekoala.usersignal.DeviceInfo
import com.kreativekoala.usersignal.FieldMode
import com.kreativekoala.usersignal.FormConfig
import com.kreativekoala.usersignal.FormFamily
import com.kreativekoala.usersignal.HostState
import com.kreativekoala.usersignal.Localized
import com.kreativekoala.usersignal.Option
import com.kreativekoala.usersignal.Origin
import com.kreativekoala.usersignal.PromptContext
import com.kreativekoala.usersignal.PromptHandle
import com.kreativekoala.usersignal.PromptResult
import com.kreativekoala.usersignal.Question
import com.kreativekoala.usersignal.QuestionType
import com.kreativekoala.usersignal.SignalConfig
import com.kreativekoala.usersignal.SignalEngine
import com.kreativekoala.usersignal.SignalStores
import com.kreativekoala.usersignal.Signals
import com.kreativekoala.usersignal.Transport
import com.kreativekoala.usersignal.Transports
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Exit questions (UserSignalKit, same server as VoxKey and GymLog: Supabase app_lifecycle.feedback, app id "pdfgenius",
 * own key in Keychain LIFECYCLE_KEY_PDFGENIUS).
 *
 * - "Why are you cancelling?" when the user comes back from Google Play's subscription page opened from Settings
 *   (it never stands between the user and cancelling).
 * - "What is not working for you?" from the Settings "Something not working?" row.
 *
 * The cancel question is shown at most once, always dismissible, and "Don't ask again" stops all of them. Nothing identifies
 * the person: no install id (sendSigId = false), no context keys, no free-text note. Only the chosen option id, app version
 * (+debug for debug builds), Android SDK and language. A blank key (debug and test builds) sends nothing.
 */
object ExitFeedback {
    const val APP_ID = "pdfgenius"
    const val TRIGGER_CANCEL = "cancel_subscription"
    const val TRIGGER_SETTINGS = "settings_feedback"
    const val BASE_URL = "https://shufmkocfnjnlwshqrue.supabase.co/functions/v1/lifecycle"

    private const val PREFS = "exit_feedback"
    private const val KEY_PENDING_TRIGGER = "pending_trigger"

    /** No free-text note: only the chosen option leaves the phone. */
    private val NOTE_MODE = FieldMode.OFF

    private fun chips(id: String, prompt: String, options: List<Pair<String, String>>) = Question(
        id = id, type = QuestionType.CHIPS, prompt = Localized.en(prompt),
        options = options.map { (oid, label) -> Option(oid, Localized.en(label)) },
    )

    /** Why people cancel Pro. Option ids are what the server stores. */
    val LEAVING_REASONS: List<Pair<String, String>> = listOf(
        "price" to "The price",
        "not_needed" to "I no longer need it",
        "ocr_quality" to "Text extraction was not good enough",
        "not_working" to "It did not work well",
        "missing_feature" to "A tool I need is missing",
        "other_app" to "I found another app",
        "other" to "Something else",
    )

    val NOT_WORKING_REASONS: List<Pair<String, String>> = listOf(
        "merge_split" to "Merge or split",
        "compress" to "Compress",
        "convert" to "Convert to PDF",
        "ocr" to "Text extraction (OCR)",
        "viewer" to "Viewing PDFs",
        "price" to "The price",
        "missing_feature" to "Something is missing",
        "other" to "Something else",
    )

    fun config(): SignalConfig = SignalConfig(
        app = APP_ID,
        forms = listOf(
            FormConfig(
                id = "exit_cancel", family = FormFamily.EXIT, triggers = setOf(TRIGGER_CANCEL),
                questions = listOf(chips("why_cancel", "Why are you cancelling?", LEAVING_REASONS)),
                maxShows = 1, note = NOTE_MODE,
            ),
            FormConfig(
                id = "exit_settings", family = FormFamily.EXIT, triggers = setOf(TRIGGER_SETTINGS),
                questions = listOf(chips("not_working", "What is not working for you?", NOT_WORKING_REASONS)),
                maxShows = 3, note = NOTE_MODE,
            ),
        ),
        ctxKeys = emptyList(),
        sendSigId = false,
    )

    private val _pending = MutableStateFlow<PromptHandle?>(null)
    val pending: StateFlow<PromptHandle?> = _pending.asStateFlow()

    /** Set by the app: true while a tool is processing a file. Holds back an automatic question. */
    @Volatile var busy: () -> Boolean = { false }

    @Volatile private var signals: Signals? = null

    /** For tests: build the engine over any stores and transport. */
    fun create(stores: SignalStores, transport: Transport, device: DeviceInfo = DeviceInfo()): Signals =
        SignalEngine(
            config = config(), stores = stores, transport = transport, device = device,
            host = HostState { if (busy()) setOf(BusyReason.RECORDING) else emptySet() },
        )

    /** "1.2.3" in release, "1.2.3+debug" in debug builds, so test answers are easy to tell apart (and delete). */
    fun versionLabel(versionName: String, debug: Boolean): String = if (debug) "$versionName+debug" else versionName

    private fun engine(context: Context): Signals? {
        signals?.let { return it }
        // UserSignalKit needs Android 8 (java.time); on older phones the questions are simply off.
        if (Build.VERSION.SDK_INT < 26) return null
        return synchronized(this) {
            signals ?: try {
                create(
                    stores = AndroidSignalStores.create(context.applicationContext, "exit_feedback_signals"),
                    transport = Transports.create(BASE_URL, BuildConfig.EXIT_FEEDBACK_KEY),
                    device = DeviceInfo(
                        appVersion = versionLabel(BuildConfig.VERSION_NAME, BuildConfig.DEBUG),
                        osSdk = Build.VERSION.SDK_INT,
                        locale = java.util.Locale.getDefault().toLanguageTag(),
                    ),
                ).also { signals = it }
            } catch (_: Throwable) {
                null
            }
        }
    }

    /** Call from the main Activity's onCreate when savedInstanceState == null (a fresh launch, not a rotation). */
    fun onColdStart(context: Context) {
        val e = engine(context) ?: return
        try { e.onSessionStart() } catch (_: Throwable) {}
        flushAsync()
    }

    /** Call from the main Activity's onResume / onPause. Nothing is ever raised while the app is in the background. */
    fun onVisible(context: Context, isVisible: Boolean) {
        if (!isVisible) return
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val pendingTrigger = prefs.getString(KEY_PENDING_TRIGGER, null) ?: return
        prefs.edit().remove(KEY_PENDING_TRIGGER).apply()
        engine(context)
        request(pendingTrigger, FormFamily.EXIT, Origin.USER_ACTION)
    }

    /** The user is about to open Google Play's subscription page (cancel / manage). The question waits until they come back. */
    fun onSubscriptionPageOpened(context: Context) {
        engine(context)
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_PENDING_TRIGGER, TRIGGER_CANCEL).apply()
    }

    /** The user tapped "Something not working?" in Settings. False when no form could be shown (the caller then says so). */
    fun onSettingsFeedback(context: Context): Boolean {
        engine(context)
        return request(TRIGGER_SETTINGS, FormFamily.EXIT, Origin.USER_REQUESTED) is PromptResult.Granted
    }

    fun finished(handle: PromptHandle) {
        if (_pending.value === handle) _pending.value = null
        flushAsync()
    }

    private fun request(trigger: String, family: FormFamily, origin: Origin): PromptResult? {
        val e = signals ?: return null
        val r = try { e.requestPrompt(trigger, origin, family, PromptContext()) } catch (_: Throwable) { return null }
        if (r is PromptResult.Granted) {
            _pending.value?.ignore()
            _pending.value = r.handle
        }
        return r
    }

    private fun flushAsync() {
        val e = signals ?: return
        Thread { try { e.flush() } catch (_: Throwable) {} }.apply { isDaemon = true }.start()
    }
}
