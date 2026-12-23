package com.example.payments

import android.app.Activity
import android.content.Context
import com.android.billingclient.api.AcknowledgePurchaseParams
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.ConsumeParams
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.PurchasesUpdatedListener
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams
import com.example.data.repository.SubscriptionPlan
import com.example.data.repository.SubscriptionPlans

/**
 * Manages Google Play Billing 9.2.1 purchases for subscriptions and one-time HD unlock passes.
 */
class GooglePlayBillingManager(
    context: Context,
    private val onPurchaseVerified: (SubscriptionPlan, String) -> Unit,
    private val onPurchaseMessage: (Boolean, String) -> Unit
) : PurchasesUpdatedListener {

    private val billingClient: BillingClient = BillingClient.newBuilder(context.applicationContext)
        .setListener(this)
        .enablePendingPurchases(
            PendingPurchasesParams.newBuilder()
                .enableOneTimeProducts()
                .build()
        )
        .build()

    @Volatile
    private var isConnected = false
    private val cachedDetails = mutableMapOf<String, ProductDetails>()

    fun connectAndRestore(onReady: (() -> Unit)? = null) {
        if (isConnected && billingClient.isReady) {
            restorePurchases()
            onReady?.invoke()
            return
        }
        billingClient.startConnection(object : BillingClientStateListener {
            override fun onBillingSetupFinished(result: BillingResult) {
                if (result.responseCode == BillingClient.BillingResponseCode.OK) {
                    isConnected = true
                    queryCatalog {
                        restorePurchases()
                        onReady?.invoke()
                    }
                } else {
                    isConnected = false
                    onReady?.invoke()
                }
            }

            override fun onBillingServiceDisconnected() {
                isConnected = false
            }
        })
    }

    private fun queryCatalog(onComplete: () -> Unit) {
        val subs = SubscriptionPlans.ALL
            .filter { it.durationDays != null }
            .map {
                QueryProductDetailsParams.Product.newBuilder()
                    .setProductId(it.playProductId)
                    .setProductType(BillingClient.ProductType.SUBS)
                    .build()
            }
        val inApp = (SubscriptionPlans.ALL.filter { it.durationDays == null } + SubscriptionPlans.HD_PASSES)
            .map {
                QueryProductDetailsParams.Product.newBuilder()
                    .setProductId(it.playProductId)
                    .setProductType(BillingClient.ProductType.INAPP)
                    .build()
            }

        var remaining = 0
        if (subs.isNotEmpty()) remaining++
        if (inApp.isNotEmpty()) remaining++
        if (remaining == 0) {
            onComplete()
            return
        }

        val done = {
            remaining--
            if (remaining <= 0) onComplete()
        }

        if (subs.isNotEmpty()) {
            val params = QueryProductDetailsParams.newBuilder().setProductList(subs).build()
            billingClient.queryProductDetailsAsync(params) { _, result ->
                result.productDetailsList.forEach { cachedDetails[it.productId] = it }
                done()
            }
        }
        if (inApp.isNotEmpty()) {
            val params = QueryProductDetailsParams.newBuilder().setProductList(inApp).build()
            billingClient.queryProductDetailsAsync(params) { _, result ->
                result.productDetailsList.forEach { cachedDetails[it.productId] = it }
                done()
            }
        }
    }

    fun launchPurchase(activity: Activity, plan: SubscriptionPlan) {
        connectAndRestore {
            val details = cachedDetails[plan.playProductId]
            if (!isConnected || details == null) {
                onPurchaseMessage(
                    false,
                    "Google Play product '${plan.playProductId}' is not active in Play Console yet. Use MTN MoMo or Airtel Money below, or finish publishing products in Play Console."
                )
                return@connectAndRestore
            }
            val productParamsBuilder = BillingFlowParams.ProductDetailsParams.newBuilder()
                .setProductDetails(details)
            if (details.productType == BillingClient.ProductType.SUBS) {
                val offerToken = details.subscriptionOfferDetails?.firstOrNull()?.offerToken
                if (offerToken != null) {
                    productParamsBuilder.setOfferToken(offerToken)
                }
            }
            val flowParams = BillingFlowParams.newBuilder()
                .setProductDetailsParamsList(listOf(productParamsBuilder.build()))
                .build()
            val result = billingClient.launchBillingFlow(activity, flowParams)
            if (result.responseCode != BillingClient.BillingResponseCode.OK) {
                onPurchaseMessage(false, "Google Play billing could not start (${result.debugMessage}).")
            }
        }
    }

    fun restorePurchases() {
        if (!isConnected || !billingClient.isReady) return
        billingClient.queryPurchasesAsync(
            QueryPurchasesParams.newBuilder().setProductType(BillingClient.ProductType.SUBS).build()
        ) { result, purchases ->
            if (result.responseCode == BillingClient.BillingResponseCode.OK) {
                purchases.forEach(::handlePurchase)
            }
        }
        billingClient.queryPurchasesAsync(
            QueryPurchasesParams.newBuilder().setProductType(BillingClient.ProductType.INAPP).build()
        ) { result, purchases ->
            if (result.responseCode == BillingClient.BillingResponseCode.OK) {
                purchases.forEach(::handlePurchase)
            }
        }
    }

    override fun onPurchasesUpdated(result: BillingResult, purchases: MutableList<Purchase>?) {
        when (result.responseCode) {
            BillingClient.BillingResponseCode.OK -> {
                purchases?.forEach(::handlePurchase)
            }
            BillingClient.BillingResponseCode.USER_CANCELED -> {
                onPurchaseMessage(false, "Google Play purchase cancelled.")
            }
            else -> {
                onPurchaseMessage(false, "Google Play purchase failed: ${result.debugMessage}")
            }
        }
    }

    private fun handlePurchase(purchase: Purchase) {
        if (purchase.purchaseState != Purchase.PurchaseState.PURCHASED) return
        val productId = purchase.products.firstOrNull() ?: return
        val plan = SubscriptionPlans.findByPlayProductId(productId) ?: return

        if (plan.id == SubscriptionPlans.HD_SINGLE_PASS_ID) {
            val consumeParams = ConsumeParams.newBuilder()
                .setPurchaseToken(purchase.purchaseToken)
                .build()
            billingClient.consumeAsync(consumeParams) { res, _ ->
                if (res.responseCode == BillingClient.BillingResponseCode.OK) {
                    onPurchaseVerified(plan, purchase.orderId ?: purchase.purchaseToken.take(16))
                }
            }
            return
        }

        if (!purchase.isAcknowledged) {
            val ackParams = AcknowledgePurchaseParams.newBuilder()
                .setPurchaseToken(purchase.purchaseToken)
                .build()
            billingClient.acknowledgePurchase(ackParams) { res ->
                if (res.responseCode == BillingClient.BillingResponseCode.OK) {
                    onPurchaseVerified(plan, purchase.orderId ?: purchase.purchaseToken.take(16))
                }
            }
        } else {
            onPurchaseVerified(plan, purchase.orderId ?: purchase.purchaseToken.take(16))
        }
    }

    fun release() {
        if (billingClient.isReady) {
            billingClient.endConnection()
        }
        isConnected = false
    }
}
