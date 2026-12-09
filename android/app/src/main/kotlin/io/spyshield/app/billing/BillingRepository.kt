package io.spyshield.app.billing

import android.app.Activity
import android.content.Context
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
import io.spyshield.app.data.SettingsRepository
import io.spyshield.app.network.ApiClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** A purchasable plan. [price] is Google Play's localised string; no price is ever hardcoded. */
data class Plan(val productId: String, val title: String, val price: String, val period: String, val offerToken: String, val details: ProductDetails)

data class BillingUiState(
    val connected: Boolean = false,
    val plans: List<Plan> = emptyList(),
    val premium: Boolean = false,
    val message: String? = null,
)

class BillingRepository(
    context: Context,
    private val productIds: List<String>,
    private val settings: SettingsRepository,
    private val api: ApiClient?,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _state = MutableStateFlow(BillingUiState())
    val state: StateFlow<BillingUiState> = _state.asStateFlow()

    private val client: BillingClient = BillingClient.newBuilder(context)
        .setListener(PurchasesUpdatedListener { result, purchases -> onPurchases(result, purchases) })
        .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
        .build()

    fun connect() {
        if (client.isReady) return
        client.startConnection(object : BillingClientStateListener {
            override fun onBillingSetupFinished(r: BillingResult) {
                if (r.responseCode == BillingClient.BillingResponseCode.OK) {
                    _state.value = _state.value.copy(connected = true)
                    scope.launch { loadPlans(); restore() }
                } else _state.value = _state.value.copy(connected = false, message = "Google Play Billing is unavailable on this device.")
            }
            override fun onBillingServiceDisconnected() { _state.value = _state.value.copy(connected = false) }
        })
    }

    private suspend fun loadPlans() {
        val products = productIds.map {
            QueryProductDetailsParams.Product.newBuilder().setProductId(it).setProductType(BillingClient.ProductType.SUBS).build()
        }
        val res = client.queryProductDetails(QueryProductDetailsParams.newBuilder().setProductList(products).build())
        val plans = res.productDetailsList.orEmpty().mapNotNull { d ->
            val offer = d.subscriptionOfferDetails?.firstOrNull() ?: return@mapNotNull null
            val phase = offer.pricingPhases.pricingPhaseList.lastOrNull() ?: return@mapNotNull null
            Plan(d.productId, d.name, phase.formattedPrice, phase.billingPeriod, offer.offerToken, d)
        }
        _state.value = _state.value.copy(plans = plans)
    }

    suspend fun restore() {
        if (!client.isReady) return
        val res = client.queryPurchasesAsync(QueryPurchasesParams.newBuilder().setProductType(BillingClient.ProductType.SUBS).build())
        handle(res.purchasesList)
    }

    fun purchase(activity: Activity, plan: Plan) {
        val p = BillingFlowParams.ProductDetailsParams.newBuilder().setProductDetails(plan.details).setOfferToken(plan.offerToken).build()
        client.launchBillingFlow(activity, BillingFlowParams.newBuilder().setProductDetailsParamsList(listOf(p)).build())
    }

    private fun onPurchases(r: BillingResult, purchases: List<Purchase>?) {
        when (r.responseCode) {
            BillingClient.BillingResponseCode.OK -> scope.launch { handle(purchases.orEmpty()) }
            BillingClient.BillingResponseCode.USER_CANCELED -> {}
            else -> _state.value = _state.value.copy(message = "Purchase could not be completed (${r.responseCode}). You have not been charged by SpyShield.")
        }
    }

    private suspend fun handle(purchases: List<Purchase>) {
        var premium = false
        for (p in purchases) {
            if (p.purchaseState != Purchase.PurchaseState.PURCHASED) continue
            if (!p.isAcknowledged) client.acknowledgePurchase(AcknowledgePurchaseParams.newBuilder().setPurchaseToken(p.purchaseToken).build())
            premium = true
            // Server-side verification lets other devices share the entitlement; on-device state stays authoritative offline.
            if (api != null && api.isSignedIn()) p.products.firstOrNull()?.let { api.verifyGooglePurchase(it, p.purchaseToken) }
        }
        settings.update { it.premiumCached(premium) }
        _state.value = _state.value.copy(premium = premium)
    }
}
