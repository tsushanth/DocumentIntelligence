package com.kreativekoala.pdfgenius.billing

import android.app.Activity
import android.content.Context
import android.util.Log
import com.android.billingclient.api.AcknowledgePurchaseParams
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.PurchasesUpdatedListener
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams
import com.android.billingclient.api.acknowledgePurchase
import com.android.billingclient.api.queryProductDetails
import com.android.billingclient.api.queryPurchasesAsync
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/** One plan shown on the paywall, built from Play's ProductDetails. */
data class ProPlan(
    val productId: String,
    val label: String,
    val formattedPrice: String,
    val period: String,
    val details: ProductDetails,
    val offerToken: String,
)

/**
 * Google Play Billing, used directly (no backend, no RevenueCat). Pro is two
 * auto-renewing subscriptions with the same IDs as iOS. Entitlement comes from Play's
 * own purchase records on each start, cached locally so Pro still works offline.
 */
@Singleton
class BillingManager @Inject constructor(
    @ApplicationContext private val context: Context,
) : PurchasesUpdatedListener {

    companion object {
        const val MONTHLY = "pdfgenius_pro_monthly"
        const val ANNUAL = "pdfgenius_pro_annual"
        val PRODUCT_IDS = listOf(ANNUAL, MONTHLY)
        private const val PREFS = "pdfgenius_billing"
        private const val KEY_PRO = "is_pro"
        private const val TAG = "BillingManager"
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private val _isPro = MutableStateFlow(prefs.getBoolean(KEY_PRO, false))
    val isPro: StateFlow<Boolean> = _isPro.asStateFlow()

    private val _plans = MutableStateFlow<List<ProPlan>>(emptyList())
    val plans: StateFlow<List<ProPlan>> = _plans.asStateFlow()

    /** True once a load attempt has finished (with or without plans). */
    private val _loaded = MutableStateFlow(false)
    val loaded: StateFlow<Boolean> = _loaded.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private val client: BillingClient = BillingClient.newBuilder(context)
        .setListener(this)
        .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
        .enableAutoServiceReconnection()
        .build()

    init {
        refresh()
    }

    /** Connects if needed, then reloads plans and the user's active purchases. */
    fun refresh() {
        _message.value = null
        if (client.isReady) {
            scope.launch { loadAll() }
            return
        }
        try {
            client.startConnection(object : BillingClientStateListener {
                override fun onBillingSetupFinished(result: BillingResult) {
                    if (result.responseCode == BillingClient.BillingResponseCode.OK) {
                        scope.launch { loadAll() }
                    } else {
                        Log.w(TAG, "billing setup failed: ${result.responseCode} ${result.debugMessage}")
                        _loaded.value = true
                    }
                }

                override fun onBillingServiceDisconnected() {
                    Log.w(TAG, "billing service disconnected")
                }
            })
        } catch (e: Exception) {
            Log.w(TAG, "startConnection failed", e)
            _loaded.value = true
        }
    }

    private suspend fun loadAll() {
        loadPlans()
        loadPurchases()
        _loaded.value = true
    }

    private suspend fun loadPlans() {
        val params = QueryProductDetailsParams.newBuilder()
            .setProductList(
                PRODUCT_IDS.map {
                    QueryProductDetailsParams.Product.newBuilder()
                        .setProductId(it)
                        .setProductType(BillingClient.ProductType.SUBS)
                        .build()
                }
            ).build()
        val result = client.queryProductDetails(params)
        if (result.billingResult.responseCode != BillingClient.BillingResponseCode.OK) {
            Log.w(TAG, "queryProductDetails: ${result.billingResult.debugMessage}")
            return
        }
        val details = result.productDetailsList.orEmpty()
        _plans.value = PRODUCT_IDS.mapNotNull { id ->
            val d = details.firstOrNull { it.productId == id } ?: return@mapNotNull null
            // The base plan offer (no offerId) carries the regular price.
            val offer = d.subscriptionOfferDetails?.firstOrNull { it.offerId == null }
                ?: d.subscriptionOfferDetails?.firstOrNull()
                ?: return@mapNotNull null
            val phase = offer.pricingPhases.pricingPhaseList.lastOrNull() ?: return@mapNotNull null
            ProPlan(
                productId = id,
                label = if (id == ANNUAL) "Yearly" else "Monthly",
                formattedPrice = phase.formattedPrice,
                period = if (id == ANNUAL) "year" else "month",
                details = d,
                offerToken = offer.offerToken,
            )
        }
    }

    private suspend fun loadPurchases() {
        val result = client.queryPurchasesAsync(
            QueryPurchasesParams.newBuilder().setProductType(BillingClient.ProductType.SUBS).build()
        )
        if (result.billingResult.responseCode != BillingClient.BillingResponseCode.OK) return
        handlePurchases(result.purchasesList, replaceAll = true)
    }

    private suspend fun handlePurchases(purchases: List<Purchase>, replaceAll: Boolean) {
        var active = false
        for (p in purchases) {
            if (p.purchaseState != Purchase.PurchaseState.PURCHASED) continue
            if (p.products.none { it in PRODUCT_IDS }) continue
            active = true
            if (!p.isAcknowledged) {
                val ack = client.acknowledgePurchase(
                    AcknowledgePurchaseParams.newBuilder().setPurchaseToken(p.purchaseToken).build()
                )
                if (ack.responseCode != BillingClient.BillingResponseCode.OK) {
                    Log.w(TAG, "acknowledge failed: ${ack.debugMessage}")
                }
            }
        }
        if (replaceAll || active) setPro(active)
    }

    private fun setPro(value: Boolean) {
        _isPro.value = value
        prefs.edit().putBoolean(KEY_PRO, value).apply()
    }

    fun purchase(activity: Activity, plan: ProPlan) {
        val params = BillingFlowParams.newBuilder()
            .setProductDetailsParamsList(
                listOf(
                    BillingFlowParams.ProductDetailsParams.newBuilder()
                        .setProductDetails(plan.details)
                        .setOfferToken(plan.offerToken)
                        .build()
                )
            ).build()
        val result = client.launchBillingFlow(activity, params)
        if (result.responseCode != BillingClient.BillingResponseCode.OK) {
            com.kreativekoala.pdfgenius.feedback.FeatureEvents.record(com.kreativekoala.pdfgenius.feedback.FeatureEvents.purchaseStep(result.responseCode))
            _message.value = "Couldn't start the purchase. Please try again."
        }
    }

    override fun onPurchasesUpdated(result: BillingResult, purchases: MutableList<Purchase>?) {
        // Id-free outcome counter (response-code bucket only, no order or product ids).
        com.kreativekoala.pdfgenius.feedback.FeatureEvents.record(com.kreativekoala.pdfgenius.feedback.FeatureEvents.purchaseStep(result.responseCode, purchases.orEmpty().any { it.purchaseState == Purchase.PurchaseState.PURCHASED }))
        when (result.responseCode) {
            BillingClient.BillingResponseCode.OK -> scope.launch { handlePurchases(purchases.orEmpty(), replaceAll = false) }
            BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED -> scope.launch { loadPurchases() }
            BillingClient.BillingResponseCode.USER_CANCELED -> Unit
            else -> _message.value = "The purchase didn't go through. Please try again."
        }
    }
}
