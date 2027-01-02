package com.kreativekoala.pdfgenius.tools

import android.content.Context
import androidx.annotation.StringRes
import com.kreativekoala.pdfgenius.R

/** A PDF tool failure the person can act on: the screen shows [messageRes] instead of the tool's generic message. */
class PdfToolException(val reason: Reason, cause: Throwable? = null) : Exception(reason.name, cause) {
    enum class Reason(@StringRes val messageRes: Int) {
        /** The file needs a password to open. */
        PASSWORD(R.string.tool_err_password),
        /** Neither PDFBox nor Android's own reader could read the file. */
        DAMAGED(R.string.tool_err_damaged),
    }

    companion object {
        /** The sentence to show for [e]: a specific one for a [PdfToolException], else [fallbackRes]. */
        fun message(context: Context, e: Throwable, @StringRes fallbackRes: Int): String =
            context.getString((e as? PdfToolException)?.reason?.messageRes ?: fallbackRes)
    }
}
