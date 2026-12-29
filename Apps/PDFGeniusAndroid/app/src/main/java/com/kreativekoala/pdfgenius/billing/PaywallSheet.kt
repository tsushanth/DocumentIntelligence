package com.kreativekoala.pdfgenius.billing

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/**
 * Shown only when a free user reaches the monthly OCR allowance, or opens it from
 * Settings. Prices come from Google Play; if Play can't supply them the sheet says so
 * and the rest of the app keeps working.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PaywallSheet(billing: BillingManager, onDismiss: () -> Unit, reachedLimit: Boolean = true) {
    val plans by billing.plans.collectAsState()
    val loaded by billing.loaded.collectAsState()
    val isPro by billing.isPro.collectAsState()
    val message by billing.message.collectAsState()
    val context = LocalContext.current

    LaunchedEffect(Unit) {
        com.kreativekoala.pdfgenius.feedback.FeatureEvents.record(com.kreativekoala.pdfgenius.feedback.FeatureEvents.PAYWALL_SHOWN)
        if (plans.isEmpty()) billing.refresh()
    }
    LaunchedEffect(isPro) { if (isPro) onDismiss() }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("PDFGenius Pro", style = MaterialTheme.typography.headlineSmall)
            Text(
                if (reachedLimit) {
                    "You've used this month's ${OcrQuota.FREE_PER_MONTH} free OCR extractions. " +
                        "Pro gives you unlimited OCR."
                } else {
                    "Free accounts get ${OcrQuota.FREE_PER_MONTH} OCR extractions a month. " +
                        "Pro gives you unlimited OCR."
                },
                textAlign = TextAlign.Center,
            )
            Text(
                "Merge, split, compress, convert and the viewer stay free for everyone.",
                style = MaterialTheme.typography.bodySmall,
                textAlign = TextAlign.Center,
            )
            when {
                plans.isNotEmpty() -> {
                    plans.forEach { plan ->
                        val primary = plan.productId == BillingManager.ANNUAL
                        val label = "${plan.label}: ${plan.formattedPrice} / ${plan.period}"
                        val onClick = {
                            val activity = context.findActivity()
                            if (activity != null) billing.purchase(activity, plan)
                            else com.kreativekoala.pdfgenius.ui.Notice.failure(context, "Couldn't start the purchase. Please try again.")
                            Unit
                        }
                        if (primary) {
                            Button(onClick = onClick, modifier = Modifier.fillMaxWidth()) { Text(label) }
                        } else {
                            OutlinedButton(onClick = onClick, modifier = Modifier.fillMaxWidth()) { Text(label) }
                        }
                    }
                    Text(
                        "Renews automatically. Cancel anytime in Google Play.",
                        style = MaterialTheme.typography.bodySmall,
                        textAlign = TextAlign.Center,
                    )
                }
                !loaded -> CircularProgressIndicator()
                else -> {
                    Text(
                        "Subscriptions aren't available right now. Check your connection and " +
                            "that Google Play is signed in, then try again.",
                        textAlign = TextAlign.Center,
                    )
                    OutlinedButton(onClick = { billing.refresh() }) { Text("Try Again") }
                }
            }
            message?.let { Text(it, color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center) }
            TextButton(onClick = onDismiss) { Text("Not now") }
        }
    }
}
