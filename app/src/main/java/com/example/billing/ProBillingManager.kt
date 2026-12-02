package com.example.billing

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Log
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
import com.example.R
import com.example.donation.DonationTipTier
import com.example.ui.UiText
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

private const val TAG = "ProBillingManager"

enum class BillingConnectionStatus {
    DISCONNECTED,
    CONNECTING,
    CONNECTED,
    UNAVAILABLE
}

data class ProBillingState(
    val connectionStatus: BillingConnectionStatus = BillingConnectionStatus.DISCONNECTED,
    val isProSubscribed: Boolean = false,
    val isPendingPurchase: Boolean = false,
    val isPurchasing: Boolean = false,
    val proFormattedPrice: String? = null,
    val creditPackFormattedPrice: String? = null,
    val isProProductAvailable: Boolean = false,
    val isCreditPackAvailable: Boolean = false,
    val donationPrices: Map<String, String> = emptyMap(),
    val isDonationCatalogAvailable: Boolean = false
)

/**
 * Pure JVM-testable entitlement and Play Billing response mapping helpers.
 */
object BillingEntitlementEvaluator {
    const val PRO_SUB_PRODUCT_ID = "scopecraft_pro_monthly"
    const val CREDITS_25_PRODUCT_ID = "scopecraft_credits_25"
    const val CREDITS_PACK_AMOUNT = 25
    val DONATION_PRODUCT_IDS: Set<String> = DonationTipTier.entries.map { it.productId }.toSet()

    data class PurchaseRecord(
        val products: List<String>,
        val purchaseState: Int,
        val quantity: Int = 1,
        val isAcknowledged: Boolean = false
    )

    fun hasActiveProSubscription(records: List<PurchaseRecord>): Boolean {
        return records.any { record ->
            PRO_SUB_PRODUCT_ID in record.products &&
                record.purchaseState == Purchase.PurchaseState.PURCHASED
        }
    }

    fun hasPendingProSubscription(records: List<PurchaseRecord>): Boolean {
        return records.any { record ->
            PRO_SUB_PRODUCT_ID in record.products &&
                record.purchaseState == Purchase.PurchaseState.PENDING
        }
    }

    fun creditsFromCompletedPackPurchase(record: PurchaseRecord): Int {
        if (CREDITS_25_PRODUCT_ID !in record.products) return 0
        if (record.purchaseState != Purchase.PurchaseState.PURCHASED) return 0
        return CREDITS_PACK_AMOUNT * record.quantity.coerceAtLeast(1)
    }

    fun completedDonationProductId(record: PurchaseRecord): String? {
        if (record.purchaseState != Purchase.PurchaseState.PURCHASED) return null
        return record.products.firstOrNull { it in DONATION_PRODUCT_IDS }
    }

    fun isDonationProduct(productId: String): Boolean = productId in DONATION_PRODUCT_IDS

    fun mapErrorResponseToUiText(responseCode: Int): UiText? = when (responseCode) {
        BillingClient.BillingResponseCode.OK -> null
        BillingClient.BillingResponseCode.USER_CANCELED -> UiText(R.string.billing_msg_canceled)
        BillingClient.BillingResponseCode.BILLING_UNAVAILABLE,
        BillingClient.BillingResponseCode.SERVICE_UNAVAILABLE,
        BillingClient.BillingResponseCode.SERVICE_DISCONNECTED,
        BillingClient.BillingResponseCode.FEATURE_NOT_SUPPORTED -> UiText(R.string.billing_msg_store_unavailable)
        else -> UiText(R.string.billing_msg_error_format, listOf(responseCode))
    }
}

/**
 * Google Play Billing Library manager for ScopeCraft Pro monthly subscription,
 * optional one-time +25 credit packs, and one-time developer support tips.
 */
class ProBillingManager(
    context: Context,
    private val onProEntitlementChanged: (Boolean) -> Unit,
    private val onCreditPackPurchased: (Int) -> Unit,
    private val onDonationCompleted: (String) -> Unit = {},
    private val onBillingFeedback: (UiText) -> Unit
) {
    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())

    private val _billingState = MutableStateFlow(ProBillingState())
    val billingState: StateFlow<ProBillingState> = _billingState.asStateFlow()

    @Volatile
    private var proProductDetails: ProductDetails? = null

    @Volatile
    private var proOfferToken: String? = null

    @Volatile
    private var creditPackProductDetails: ProductDetails? = null

    @Volatile
    private var donationProductDetails: Map<String, ProductDetails> = emptyMap()

    private var reconnectAttempts = 0
    private var isReleased = false
    private val inFlightConsumeTokens = java.util.Collections.synchronizedSet(mutableSetOf<String>())

    private val purchasesUpdatedListener = PurchasesUpdatedListener { billingResult, purchases ->
        _billingState.update { it.copy(isPurchasing = false) }
        when (billingResult.responseCode) {
            BillingClient.BillingResponseCode.OK -> {
                if (!purchases.isNullOrEmpty()) {
                    val subPurchases = purchases.filter {
                        BillingEntitlementEvaluator.PRO_SUB_PRODUCT_ID in it.products
                    }
                    val consumablePurchases = purchases.filter { purchase ->
                        BillingEntitlementEvaluator.CREDITS_25_PRODUCT_ID in purchase.products ||
                            purchase.products.any { BillingEntitlementEvaluator.isDonationProduct(it) }
                    }
                    if (subPurchases.isNotEmpty()) {
                        handleSubscriptionPurchases(subPurchases, notifyRestoreIfEmpty = false)
                    }
                    if (consumablePurchases.isNotEmpty()) {
                        handleConsumablePurchases(consumablePurchases)
                    }
                }
            }
            BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED -> {
                queryActivePurchases(notifyResult = true)
            }
            else -> {
                BillingEntitlementEvaluator.mapErrorResponseToUiText(billingResult.responseCode)
                    ?.let(onBillingFeedback)
            }
        }
    }

    private val billingClient: BillingClient = BillingClient.newBuilder(appContext)
        .setListener(purchasesUpdatedListener)
        .enablePendingPurchases(
            PendingPurchasesParams.newBuilder()
                .enableOneTimeProducts()
                .enablePrepaidPlans()
                .build()
        )
        .enableAutoServiceReconnection()
        .build()

    fun startConnection() {
        if (isReleased) return
        if (billingClient.isReady) {
            _billingState.update { it.copy(connectionStatus = BillingConnectionStatus.CONNECTED) }
            queryCatalogAndPurchases()
            return
        }
        _billingState.update { it.copy(connectionStatus = BillingConnectionStatus.CONNECTING) }
        try {
            billingClient.startConnection(object : BillingClientStateListener {
                override fun onBillingSetupFinished(billingResult: BillingResult) {
                    if (isReleased) return
                    if (billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                        reconnectAttempts = 0
                        _billingState.update {
                            it.copy(connectionStatus = BillingConnectionStatus.CONNECTED)
                        }
                        queryCatalogAndPurchases()
                    } else {
                        Log.w(TAG, "Billing setup failed: ${billingResult.responseCode} ${billingResult.debugMessage}")
                        _billingState.update {
                            it.copy(connectionStatus = BillingConnectionStatus.UNAVAILABLE)
                        }
                    }
                }

                override fun onBillingServiceDisconnected() {
                    if (isReleased) return
                    _billingState.update {
                        it.copy(connectionStatus = BillingConnectionStatus.DISCONNECTED)
                    }
                    scheduleReconnect()
                }
            })
        } catch (e: Exception) {
            Log.w(TAG, "Failed to start BillingClient connection", e)
            _billingState.update { it.copy(connectionStatus = BillingConnectionStatus.UNAVAILABLE) }
        }
    }

    fun refreshOnResume() {
        if (isReleased) return
        if (billingClient.isReady) {
            queryActivePurchases(notifyResult = false)
        } else {
            startConnection()
        }
    }

    fun restorePurchases() {
        if (isReleased) return
        if (!billingClient.isReady) {
            startConnection()
            onBillingFeedback(UiText(R.string.billing_msg_store_unavailable))
            return
        }
        queryActivePurchases(notifyResult = true)
    }

    fun launchProSubscriptionPurchase(activity: Activity?) {
        if (isReleased) return
        if (activity == null || activity.isFinishing || activity.isDestroyed) {
            onBillingFeedback(UiText(R.string.billing_msg_store_unavailable))
            return
        }
        if (!billingClient.isReady) {
            startConnection()
            onBillingFeedback(UiText(R.string.billing_msg_store_unavailable))
            return
        }
        val details = proProductDetails
        val offerToken = proOfferToken
        if (details == null || offerToken.isNullOrBlank()) {
            queryCatalogAndPurchases()
            onBillingFeedback(UiText(R.string.billing_msg_store_unavailable))
            return
        }

        val productParams = BillingFlowParams.ProductDetailsParams.newBuilder()
            .setProductDetails(details)
            .setOfferToken(offerToken)
            .build()
        val flowParams = BillingFlowParams.newBuilder()
            .setProductDetailsParamsList(listOf(productParams))
            .build()

        _billingState.update { it.copy(isPurchasing = true) }
        val result = billingClient.launchBillingFlow(activity, flowParams)
        if (result.responseCode != BillingClient.BillingResponseCode.OK) {
            _billingState.update { it.copy(isPurchasing = false) }
            BillingEntitlementEvaluator.mapErrorResponseToUiText(result.responseCode)
                ?.let(onBillingFeedback)
        }
    }

    fun launchCreditPackPurchase(activity: Activity?) {
        if (isReleased) return
        if (activity == null || activity.isFinishing || activity.isDestroyed) {
            onBillingFeedback(UiText(R.string.billing_msg_store_unavailable))
            return
        }
        if (!billingClient.isReady) {
            startConnection()
            onBillingFeedback(UiText(R.string.billing_msg_store_unavailable))
            return
        }
        val details = creditPackProductDetails
        if (details == null) {
            queryCatalogAndPurchases()
            onBillingFeedback(UiText(R.string.billing_msg_store_unavailable))
            return
        }

        val productParams = BillingFlowParams.ProductDetailsParams.newBuilder()
            .setProductDetails(details)
            .build()
        val flowParams = BillingFlowParams.newBuilder()
            .setProductDetailsParamsList(listOf(productParams))
            .build()

        _billingState.update { it.copy(isPurchasing = true) }
        val result = billingClient.launchBillingFlow(activity, flowParams)
        if (result.responseCode != BillingClient.BillingResponseCode.OK) {
            _billingState.update { it.copy(isPurchasing = false) }
            BillingEntitlementEvaluator.mapErrorResponseToUiText(result.responseCode)
                ?.let(onBillingFeedback)
        }
    }

    fun launchDonationPurchase(activity: Activity?, tier: DonationTipTier) {
        if (isReleased) return
        if (activity == null || activity.isFinishing || activity.isDestroyed) {
            onBillingFeedback(UiText(R.string.billing_msg_store_unavailable))
            return
        }
        if (!billingClient.isReady) {
            startConnection()
            onBillingFeedback(UiText(R.string.billing_msg_store_unavailable))
            return
        }
        val details = donationProductDetails[tier.productId]
        if (details == null) {
            queryInAppProductDetails()
            onBillingFeedback(UiText(R.string.donate_play_unavailable))
            return
        }

        val productParams = BillingFlowParams.ProductDetailsParams.newBuilder()
            .setProductDetails(details)
            .build()
        val flowParams = BillingFlowParams.newBuilder()
            .setProductDetailsParamsList(listOf(productParams))
            .build()

        _billingState.update { it.copy(isPurchasing = true) }
        val result = billingClient.launchBillingFlow(activity, flowParams)
        if (result.responseCode != BillingClient.BillingResponseCode.OK) {
            _billingState.update { it.copy(isPurchasing = false) }
            BillingEntitlementEvaluator.mapErrorResponseToUiText(result.responseCode)
                ?.let(onBillingFeedback)
        }
    }

    fun openPlaySubscriptionsManagement(context: Context) {
        val uri = Uri.parse(
            "https://play.google.com/store/account/subscriptions" +
                "?sku=${BillingEntitlementEvaluator.PRO_SUB_PRODUCT_ID}&package=${context.packageName}"
        )
        runCatching {
            val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }.onFailure {
            onBillingFeedback(UiText(R.string.billing_msg_store_unavailable))
        }
    }

    fun release() {
        isReleased = true
        mainHandler.removeCallbacksAndMessages(null)
        runCatching {
            if (billingClient.isReady) {
                billingClient.endConnection()
            }
        }
    }

    private fun scheduleReconnect() {
        if (reconnectAttempts >= MAX_RECONNECT_ATTEMPTS || isReleased) return
        reconnectAttempts++
        val delayMs = 1_500L * (1L shl (reconnectAttempts - 1))
        mainHandler.postDelayed({ startConnection() }, delayMs)
    }

    private fun queryCatalogAndPurchases() {
        querySubscriptionProductDetails()
        queryInAppProductDetails()
        queryActivePurchases(notifyResult = false)
    }

    private fun querySubscriptionProductDetails() {
        val product = QueryProductDetailsParams.Product.newBuilder()
            .setProductId(BillingEntitlementEvaluator.PRO_SUB_PRODUCT_ID)
            .setProductType(BillingClient.ProductType.SUBS)
            .build()
        val params = QueryProductDetailsParams.newBuilder()
            .setProductList(listOf(product))
            .build()

        billingClient.queryProductDetailsAsync(params) { billingResult, queryProductDetailsResult ->
            if (isReleased) return@queryProductDetailsAsync
            if (billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                val productDetailsList = queryProductDetailsResult.productDetailsList
                val details = productDetailsList.firstOrNull {
                    it.productId == BillingEntitlementEvaluator.PRO_SUB_PRODUCT_ID
                }
                val offer = details?.subscriptionOfferDetails?.firstOrNull()
                val formattedPrice = offer?.pricingPhases?.pricingPhaseList?.lastOrNull()?.formattedPrice
                proProductDetails = details
                proOfferToken = offer?.offerToken
                _billingState.update {
                    it.copy(
                        proFormattedPrice = formattedPrice,
                        isProProductAvailable = details != null && !offer?.offerToken.isNullOrBlank()
                    )
                }
            }
        }
    }

    private fun queryInAppProductDetails() {
        val inAppIds = listOf(BillingEntitlementEvaluator.CREDITS_25_PRODUCT_ID) +
            DonationTipTier.entries.map { it.productId }
        val products = inAppIds.map { id ->
            QueryProductDetailsParams.Product.newBuilder()
                .setProductId(id)
                .setProductType(BillingClient.ProductType.INAPP)
                .build()
        }
        val params = QueryProductDetailsParams.newBuilder()
            .setProductList(products)
            .build()

        billingClient.queryProductDetailsAsync(params) { billingResult, queryProductDetailsResult ->
            if (isReleased) return@queryProductDetailsAsync
            if (billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                val productDetailsList = queryProductDetailsResult.productDetailsList
                val creditDetails = productDetailsList.firstOrNull {
                    it.productId == BillingEntitlementEvaluator.CREDITS_25_PRODUCT_ID
                }
                creditPackProductDetails = creditDetails

                val tipMap = productDetailsList
                    .filter { BillingEntitlementEvaluator.isDonationProduct(it.productId) }
                    .associateBy { it.productId }
                donationProductDetails = tipMap
                val tipPrices = tipMap.mapValues { (_, details) ->
                    details.oneTimePurchaseOfferDetails?.formattedPrice.orEmpty()
                }.filterValues { it.isNotBlank() }

                _billingState.update {
                    it.copy(
                        creditPackFormattedPrice = creditDetails?.oneTimePurchaseOfferDetails?.formattedPrice,
                        isCreditPackAvailable = creditDetails != null,
                        donationPrices = tipPrices,
                        isDonationCatalogAvailable = tipMap.isNotEmpty()
                    )
                }
            }
        }
    }

    private fun queryActivePurchases(notifyResult: Boolean) {
        val subsParams = QueryPurchasesParams.newBuilder()
            .setProductType(BillingClient.ProductType.SUBS)
            .build()
        billingClient.queryPurchasesAsync(subsParams) { billingResult, purchases ->
            if (isReleased) return@queryPurchasesAsync
            if (billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                handleSubscriptionPurchases(purchases, notifyRestoreIfEmpty = notifyResult)
            } else if (notifyResult) {
                BillingEntitlementEvaluator.mapErrorResponseToUiText(billingResult.responseCode)
                    ?.let(onBillingFeedback)
            }
        }

        val inAppParams = QueryPurchasesParams.newBuilder()
            .setProductType(BillingClient.ProductType.INAPP)
            .build()
        billingClient.queryPurchasesAsync(inAppParams) { billingResult, purchases ->
            if (isReleased) return@queryPurchasesAsync
            if (billingResult.responseCode == BillingClient.BillingResponseCode.OK && purchases.isNotEmpty()) {
                handleConsumablePurchases(purchases)
            }
        }
    }

    private fun handleSubscriptionPurchases(purchases: List<Purchase>, notifyRestoreIfEmpty: Boolean) {
        val records = purchases.map { purchase ->
            BillingEntitlementEvaluator.PurchaseRecord(
                products = purchase.products,
                purchaseState = purchase.purchaseState,
                quantity = purchase.quantity,
                isAcknowledged = purchase.isAcknowledged
            )
        }
        val hasActivePro = BillingEntitlementEvaluator.hasActiveProSubscription(records)
        val hasPendingPro = BillingEntitlementEvaluator.hasPendingProSubscription(records)

        purchases.forEach { purchase ->
            if (BillingEntitlementEvaluator.PRO_SUB_PRODUCT_ID in purchase.products) {
                when (purchase.purchaseState) {
                    Purchase.PurchaseState.PURCHASED -> {
                        if (!purchase.isAcknowledged) {
                            acknowledgeSubscription(purchase)
                        }
                    }
                    Purchase.PurchaseState.PENDING -> {
                        onBillingFeedback(UiText(R.string.billing_msg_pending))
                    }
                }
            }
        }

        val wasPro = _billingState.value.isProSubscribed
        _billingState.update {
            it.copy(
                isProSubscribed = hasActivePro,
                isPendingPurchase = hasPendingPro
            )
        }
        onProEntitlementChanged(hasActivePro)

        if (notifyRestoreIfEmpty) {
            onBillingFeedback(
                UiText(if (hasActivePro) R.string.billing_msg_restored else R.string.billing_msg_no_active_sub)
            )
        } else if (hasActivePro && !wasPro) {
            onBillingFeedback(UiText(R.string.msg_pro_activated))
        }
    }

    private fun acknowledgeSubscription(purchase: Purchase) {
        val params = AcknowledgePurchaseParams.newBuilder()
            .setPurchaseToken(purchase.purchaseToken)
            .build()
        billingClient.acknowledgePurchase(params) { result ->
            if (result.responseCode != BillingClient.BillingResponseCode.OK) {
                Log.w(TAG, "Failed to acknowledge subscription: ${result.responseCode} ${result.debugMessage}")
            }
        }
    }

    private fun handleConsumablePurchases(purchases: List<Purchase>) {
        purchases.forEach { purchase ->
            val token = purchase.purchaseToken
            val record = BillingEntitlementEvaluator.PurchaseRecord(
                products = purchase.products,
                purchaseState = purchase.purchaseState,
                quantity = purchase.quantity,
                isAcknowledged = purchase.isAcknowledged
            )
            val creditsToGrant = BillingEntitlementEvaluator.creditsFromCompletedPackPurchase(record)
            val donationProductId = BillingEntitlementEvaluator.completedDonationProductId(record)

            if (creditsToGrant > 0) {
                if (!inFlightConsumeTokens.add(token)) return@forEach
                val consumeParams = ConsumeParams.newBuilder()
                    .setPurchaseToken(token)
                    .build()
                billingClient.consumeAsync(consumeParams) { consumeResult, _ ->
                    if (consumeResult.responseCode == BillingClient.BillingResponseCode.OK) {
                        onCreditPackPurchased(creditsToGrant)
                    } else {
                        inFlightConsumeTokens.remove(token)
                        Log.w(TAG, "Failed to consume credit pack: ${consumeResult.responseCode}")
                    }
                }
            } else if (donationProductId != null) {
                if (!inFlightConsumeTokens.add(token)) return@forEach
                val consumeParams = ConsumeParams.newBuilder()
                    .setPurchaseToken(token)
                    .build()
                billingClient.consumeAsync(consumeParams) { consumeResult, _ ->
                    if (consumeResult.responseCode == BillingClient.BillingResponseCode.OK) {
                        onDonationCompleted(donationProductId)
                    } else {
                        inFlightConsumeTokens.remove(token)
                        Log.w(TAG, "Failed to consume donation tip: ${consumeResult.responseCode}")
                    }
                }
            }
        }
    }

    companion object {
        private const val MAX_RECONNECT_ATTEMPTS = 3
    }
}
