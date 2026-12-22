package com.kreativekoala.pdfgenius

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import com.kreativekoala.pdfgenius.ui.nav.PDFGeniusNavHost
import com.kreativekoala.pdfgenius.ui.theme.PDFGeniusTheme
import com.kreativekoala.ratingkit.RatingKit
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        // Mirrors iOS PDFContentView's per-open tracking that feeds its app-open
        // paywall trigger; RatingKit-Android's trackAppOpen additionally drives the
        // Play In-App Review prompt (the Android equivalent of iOS RatingKit).
        RatingKit.trackAppOpen(this)
        if (savedInstanceState == null) com.kreativekoala.pdfgenius.feedback.ExitFeedback.onColdStart(this)

        // "Open with PDFGenius" from a file manager, browser or mail app. Only on a fresh
        // start, so a rotation doesn't import the same file twice.
        val incoming: Uri? = if (savedInstanceState == null && intent?.action == Intent.ACTION_VIEW) intent.data else null

        setContent {
            var pending by remember { mutableStateOf(incoming) }
            PDFGeniusTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    PDFGeniusNavHost(incomingPdf = pending, onIncomingHandled = { pending = null })
                    com.kreativekoala.pdfgenius.feedback.ExitFeedbackHost()
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // "Why are you cancelling?" when the user comes back from Google Play's subscription page.
        com.kreativekoala.pdfgenius.feedback.ExitFeedback.onVisible(this, true)
    }

    override fun onPause() {
        com.kreativekoala.pdfgenius.feedback.ExitFeedback.onVisible(this, false)
        super.onPause()
    }
}
