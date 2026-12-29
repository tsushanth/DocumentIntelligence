package com.kreativekoala.pdfgenius.ui.settings

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import com.kreativekoala.pdfgenius.BuildConfig
import com.kreativekoala.pdfgenius.billing.BillingManager
import com.kreativekoala.pdfgenius.billing.OcrQuota
import com.kreativekoala.pdfgenius.billing.PaywallSheet
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(
    val billing: BillingManager,
    val quota: OcrQuota,
) : ViewModel()

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PDFSettingsScreen(viewModel: SettingsViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val isPro by viewModel.billing.isPro.collectAsState()
    var showPaywall by remember { mutableStateOf(false) }

    fun open(url: String) {
        val fail = if (url.startsWith("mailto:")) com.kreativekoala.pdfgenius.ui.Notice.NO_EMAIL_APP else com.kreativekoala.pdfgenius.ui.Notice.NO_APP
        com.kreativekoala.pdfgenius.ui.Notice.startActivity(context, Intent(Intent.ACTION_VIEW, Uri.parse(url)), fail)
    }
    var restoring by remember { mutableStateOf(false) }

    Scaffold(topBar = { TopAppBar(title = { Text("Settings") }) }) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())) {
            ListItem(
                headlineContent = { Text(if (isPro) "PDFGenius Pro" else "Free plan") },
                supportingContent = {
                    Text(
                        if (isPro) "Unlimited OCR is active. Thank you!"
                        else "Merge, split, compress and convert are unlimited. OCR: ${viewModel.quota.remaining()} of " +
                            "${OcrQuota.FREE_PER_MONTH} free extractions left this month.",
                    )
                },
            )
            if (!isPro) {
                ListItem(
                    headlineContent = { Text("Upgrade to Pro") },
                    supportingContent = { Text("Unlimited OCR text extraction") },
                    modifier = Modifier.clickable { showPaywall = true },
                )
            }
            ListItem(
                headlineContent = { Text("Restore purchases") },
                supportingContent = { Text(if (restoring) "Checking Google Play..." else "Check Google Play for an active Pro subscription") },
                modifier = Modifier.clickable(enabled = !restoring) {
                    restoring = true
                    viewModel.billing.refresh { connected ->
                        restoring = false
                        com.kreativekoala.pdfgenius.ui.Notice.show(context, com.kreativekoala.pdfgenius.billing.restoreResultMessage(connected, viewModel.billing.isPro.value))
                    }
                },
            )
            ListItem(
                headlineContent = { Text("Manage subscription") },
                supportingContent = { Text("Change or cancel in Google Play") },
                modifier = Modifier.clickable {
                    // Opens Play first; "Why are you cancelling?" is asked only when the user comes back.
                    val opened = com.kreativekoala.pdfgenius.ui.Notice.startActivity(
                        context,
                        Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/account/subscriptions?package=${context.packageName}")),
                        "Couldn't open Google Play. Open the Play Store app, then Payments & subscriptions.",
                    )
                    if (opened) com.kreativekoala.pdfgenius.feedback.ExitFeedback.onSubscriptionPageOpened(context)
                },
            )
            HorizontalDivider()
            ListItem(
                headlineContent = { Text("Something not working?") },
                supportingContent = { Text("Tell us in two taps") },
                modifier = Modifier.clickable {
                    if (!com.kreativekoala.pdfgenius.feedback.ExitFeedback.onSettingsFeedback(context)) {
                        com.kreativekoala.pdfgenius.ui.Notice.show(context, com.kreativekoala.pdfgenius.ui.Notice.FEEDBACK_UNAVAILABLE)
                    }
                },
            )
            ListItem(
                headlineContent = { Text("Contact support") },
                supportingContent = { Text("support@kreativekoala.llc") },
                modifier = Modifier.clickable { open("mailto:support@kreativekoala.llc?subject=PDFGenius%20Android") },
            )
            ListItem(
                headlineContent = { Text("Website") },
                supportingContent = { Text("kreativekoala.llc") },
                modifier = Modifier.clickable { open("https://kreativekoala.llc") },
            )
            ListItem(
                headlineContent = { Text("Privacy policy") },
                modifier = Modifier.clickable { open("https://kreativekoala.llc/privacy") },
            )
            ListItem(
                headlineContent = { Text("Version") },
                supportingContent = { Text("${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})") },
            )
        }
    }
    if (showPaywall) {
        PaywallSheet(billing = viewModel.billing, onDismiss = { showPaywall = false }, reachedLimit = false)
    }
}
