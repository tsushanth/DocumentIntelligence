package com.kreativekoala.pdfgenius.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.activity.result.ActivityResultLauncher
import com.kreativekoala.pdfgenius.feedback.FeatureEvents

/**
 * One place for "a tap must never do nothing" (audit 2026-12-29). Every failure branch of a tap that has no
 * screen of its own shows a short message here, and the unexpected ones are counted as [FeatureEvents.TAP_FAILED].
 */
object Notice {
    /** No app on the phone can open a link, email or the subscription page. */
    const val NO_APP = "No app on this phone can open that. Install a browser or email app and try again."
    const val NO_EMAIL_APP = "No email app found. Write to support@kreativekoala.llc from any email account."
    const val NO_FILE_PICKER = "Couldn't open the file picker. Check that the Files app is turned on in Settings, then try again."
    const val FILE_MISSING = "This PDF's file is missing. Delete it from the library and import it again."
    const val SHARE_FAILED = "Couldn't share this PDF. Try again, or open it and share from the viewer."
    const val COPIED = "Text copied"
    const val NO_PAGES_CONVERTED = "No pages could be converted from this PDF. Try another file."
    const val NOTHING_SAVED = "No images were saved. Free up some storage space and try again."
    const val PDF_HAS_NO_PAGES = "This PDF has no pages to show."
    const val PAGE_RENDER_FAILED = "Couldn't show this page."
    const val FEEDBACK_UNAVAILABLE = "The feedback form isn't available right now. Write to support@kreativekoala.llc and we'll help."

    fun show(context: Context, message: String) {
        Toast.makeText(context.applicationContext, message, Toast.LENGTH_LONG).show()
    }

    /** Shows [message] and counts the unexpected failure. */
    fun failure(context: Context, message: String) {
        FeatureEvents.record(FeatureEvents.TAP_FAILED)
        show(context, message)
    }

    /** Starts [intent], or tells the person why nothing opened. Returns true when an app opened. */
    fun startActivity(context: Context, intent: Intent, failMessage: String = NO_APP): Boolean = try {
        context.startActivity(intent)
        true
    } catch (e: ActivityNotFoundException) {
        failure(context, failMessage)
        false
    } catch (e: SecurityException) {
        failure(context, failMessage)
        false
    }

    /** Launches a system picker, or tells the person it could not open (a disabled Files app). */
    fun <I> launch(context: Context, launcher: ActivityResultLauncher<I>, input: I) {
        try {
            launcher.launch(input)
        } catch (e: ActivityNotFoundException) {
            failure(context, NO_FILE_PICKER)
        }
    }
}
