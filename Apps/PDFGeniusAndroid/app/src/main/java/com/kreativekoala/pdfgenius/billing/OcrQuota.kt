package com.kreativekoala.pdfgenius.billing

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.YearMonth
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Free-tier allowance for OCR, the one heavy tool. Everything else is unlimited and free.
 * The count resets at the start of each calendar month.
 */
@Singleton
class OcrQuota @Inject constructor(@ApplicationContext context: Context) {

    companion object {
        const val FREE_PER_MONTH = 10
        private const val KEY_MONTH = "ocr_month"
        private const val KEY_COUNT = "ocr_count"
    }

    private val prefs = context.getSharedPreferences("pdfgenius_quota", Context.MODE_PRIVATE)

    private fun thisMonth() = YearMonth.now().toString()

    fun usedThisMonth(): Int =
        if (prefs.getString(KEY_MONTH, null) == thisMonth()) prefs.getInt(KEY_COUNT, 0) else 0

    fun remaining(): Int = (FREE_PER_MONTH - usedThisMonth()).coerceAtLeast(0)

    fun recordUse() {
        prefs.edit()
            .putString(KEY_MONTH, thisMonth())
            .putInt(KEY_COUNT, usedThisMonth() + 1)
            .apply()
    }
}
