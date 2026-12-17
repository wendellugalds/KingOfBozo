package com.wendellugalds.kingofbozo.util

import android.app.Activity
import android.content.Context
import android.os.Handler
import android.os.Looper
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

object BillingManager : PurchasesUpdatedListener {

    private const val TAG = "BillingManager"
    const val PRODUCT_ID_PREMIUM = "king_of_bozo_premium"

    private val mainHandler = Handler(Looper.getMainLooper())
    private var appContext: Context? = null
    private var billingClient: BillingClient? = null
    private var premiumProductDetails: ProductDetails? = null
    private var onPurchaseSuccessCallback: (() -> Unit)? = null
    private var onPurchaseErrorCallback: ((String) -> Unit)? = null
    private var isConnecting = false

    fun initialize(context: Context) {
        appContext = context.applicationContext
        if (billingClient != null) return

        val ctx = appContext ?: return
        val pendingPurchasesParams = PendingPurchasesParams.newBuilder()
            .enableOneTimeProducts()
            .build()

        billingClient = BillingClient.newBuilder(ctx)
            .setListener(this)
            .enablePendingPurchases(pendingPurchasesParams)
            .build()

        startConnection()
    }

    private fun startConnection() {
        val client = billingClient ?: return
        if (client.isReady || isConnecting) return
        isConnecting = true

        client.startConnection(object : BillingClientStateListener {
            override fun onBillingSetupFinished(billingResult: BillingResult) {
                isConnecting = false
                if (billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                    appContext?.let { queryActivePurchases(it) }
                    queryProductDetails()
                } else {
                    Log.e(TAG, "Billing setup failed: ${billingResult.debugMessage}")
                }
            }

            override fun onBillingServiceDisconnected() {
                isConnecting = false
                Log.w(TAG, "Billing service disconnected. Reconnecting...")
                mainHandler.postDelayed({ startConnection() }, 3000L)
            }
        })
    }

    private fun queryActivePurchases(context: Context) {
        val params = QueryPurchasesParams.newBuilder()
            .setProductType(BillingClient.ProductType.INAPP)
            .build()

        billingClient?.queryPurchasesAsync(params) { billingResult, purchases ->
            if (billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                var isPremiumActive = false
                for (purchase in purchases) {
                    if (purchase.products.contains(PRODUCT_ID_PREMIUM) &&
                        purchase.purchaseState == Purchase.PurchaseState.PURCHASED
                    ) {
                        isPremiumActive = true
                        handlePurchase(context, purchase, null, null)
                    }
                }
                if (isPremiumActive) {
                    PremiumManager.setUserPremium(context, true)
                }
            }
        }
    }

    private fun queryProductDetails() {
        val productList = listOf(
            QueryProductDetailsParams.Product.newBuilder()
                .setProductId(PRODUCT_ID_PREMIUM)
                .setProductType(BillingClient.ProductType.INAPP)
                .build()
        )

        val params = QueryProductDetailsParams.newBuilder()
            .setProductList(productList)
            .build()

        billingClient?.queryProductDetailsAsync(params) { billingResult, productDetailsResult ->
            if (billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                for (productDetails in productDetailsResult.productDetailsList) {
                    if (productDetails.productId == PRODUCT_ID_PREMIUM) {
                        premiumProductDetails = productDetails
                    }
                }
            }
        }
    }

    fun getFormattedPrice(): String? {
        return premiumProductDetails?.oneTimePurchaseOfferDetails?.formattedPrice
    }

    fun clearCallbacks() {
        onPurchaseSuccessCallback = null
        onPurchaseErrorCallback = null
    }

    fun launchBillingFlow(
        activity: Activity,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        if (appContext == null) {
            initialize(activity)
        }
        val productDetails = premiumProductDetails
        if (productDetails == null || billingClient?.isReady != true) {
            startConnection()
            mainHandler.post {
                onError("Produto não encontrado ou Play Store desconectada")
            }
            return
        }

        onPurchaseSuccessCallback = onSuccess
        onPurchaseErrorCallback = onError

        val productDetailsParamsList = listOf(
            BillingFlowParams.ProductDetailsParams.newBuilder()
                .setProductDetails(productDetails)
                .build()
        )

        val billingFlowParams = BillingFlowParams.newBuilder()
            .setProductDetailsParamsList(productDetailsParamsList)
            .build()

        billingClient?.launchBillingFlow(activity, billingFlowParams)
    }

    override fun onPurchasesUpdated(billingResult: BillingResult, purchases: List<Purchase>?) {
        val successCb = onPurchaseSuccessCallback
        val errorCb = onPurchaseErrorCallback

        when {
            billingResult.responseCode == BillingClient.BillingResponseCode.OK && purchases != null -> {
                var matched = false
                for (purchase in purchases) {
                    if (purchase.products.contains(PRODUCT_ID_PREMIUM)) {
                        matched = true
                        handlePurchase(appContext, purchase, successCb, errorCb)
                    }
                }
                if (matched) {
                    clearCallbacks()
                }
            }
            billingResult.responseCode == BillingClient.BillingResponseCode.USER_CANCELED -> {
                clearCallbacks()
                mainHandler.post { errorCb?.invoke("Compra cancelada pelo usuário") }
            }
            else -> {
                clearCallbacks()
                mainHandler.post { errorCb?.invoke("Erro na compra: ${billingResult.debugMessage}") }
            }
        }
    }

    private fun handlePurchase(
        context: Context?,
        purchase: Purchase,
        onSuccess: (() -> Unit)?,
        onError: ((String) -> Unit)?
    ) {
        if (purchase.purchaseState == Purchase.PurchaseState.PURCHASED) {
            context?.let { PremiumManager.setUserPremium(it, true) }

            if (!purchase.isAcknowledged) {
                val acknowledgePurchaseParams = AcknowledgePurchaseParams.newBuilder()
                    .setPurchaseToken(purchase.purchaseToken)
                    .build()

                billingClient?.acknowledgePurchase(acknowledgePurchaseParams) { billingResult ->
                    if (billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                        context?.let { PremiumManager.setUserPremium(it, true) }
                        mainHandler.post { onSuccess?.invoke() }
                    } else {
                        Log.e(TAG, "Acknowledge failed: ${billingResult.debugMessage}")
                        mainHandler.post { onError?.invoke("Erro ao confirmar compra: ${billingResult.debugMessage}") }
                    }
                }
            } else {
                mainHandler.post { onSuccess?.invoke() }
            }
        }
    }
}
