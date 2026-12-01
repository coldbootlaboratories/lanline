package com.lanline.app.data.billing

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
import com.lanline.app.data.local.UserPrefsStore
import com.lanline.app.domain.billing.THEME_PACK_PRODUCT_ID
import com.lanline.app.domain.billing.ThemePackDistribution
import com.lanline.app.domain.billing.ThemePackEntitlementManager
import com.lanline.app.domain.billing.ThemePackEntitlementState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume

/**
 * Google Play (`play`) flavor provider backed by Google Play Billing Library 8.x.
 *
 * Handles one-time purchase, acknowledgement, local offline caching, pending transactions,
 * and automatic Restore Purchase for the `lanline_theme_pack` product.
 */
object ThemePackEntitlementProvider {
    fun create(
        context: Context,
        userPrefsStore: UserPrefsStore,
    ): ThemePackEntitlementManager = PlayThemePackEntitlementManager(
        context = context,
        userPrefsStore = userPrefsStore,
    )
}

class PlayThemePackEntitlementManager(
    context: Context,
    private val userPrefsStore: UserPrefsStore,
) : ThemePackEntitlementManager, PurchasesUpdatedListener {

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val syncMutex = Mutex()

    private var cachedProductDetails: ProductDetails? = null

    private val _state = MutableStateFlow(
        ThemePackEntitlementState(
            distribution = ThemePackDistribution.PLAY,
            isUnlocked = false,
            isDiyUnlocked = false,
        ),
    )
    override val state: StateFlow<ThemePackEntitlementState> = _state.asStateFlow()

    private val billingClient: BillingClient = BillingClient.newBuilder(appContext)
        .setListener(this)
        .enablePendingPurchases(
            PendingPurchasesParams.newBuilder()
                .enableOneTimeProducts()
                .build(),
        )
        .enableAutoServiceReconnection()
        .build()

    init {
        // Hydrate cached offline ownership immediately so purchased themes never flicker offline.
        scope.launch {
            userPrefsStore.preferences.collect { prefs ->
                _state.update { current ->
                    current.copy(isUnlocked = prefs.themePackPurchased)
                }
            }
        }
    }

    override fun refreshEntitlement() {
        scope.launch {
            syncWithPlayStore(userInitiatedRestore = false)
        }
    }

    override fun restorePurchases() {
        scope.launch {
            syncWithPlayStore(userInitiatedRestore = true)
        }
    }

    override fun launchPurchase(activity: Activity) {
        scope.launch {
            if (_state.value.isUnlocked) {
                _state.update { it.copy(statusMessage = "Supporter Theme Pack is already unlocked.") }
                return@launch
            }
            if (_state.value.isPurchasing) return@launch

            _state.update { it.copy(isPurchasing = true, statusMessage = null) }

            val connected = ensureConnected()
            if (!connected) {
                _state.update {
                    it.copy(
                        isPurchasing = false,
                        storeReady = false,
                        statusMessage = "Google Play isn't available right now. Check your connection and try again.",
                    )
                }
                return@launch
            }

            val details = cachedProductDetails ?: queryThemePackDetails()
            if (details == null) {
                _state.update {
                    it.copy(
                        isPurchasing = false,
                        storeReady = false,
                        statusMessage = "Theme Pack isn't available in Google Play yet. Please try again later.",
                    )
                }
                return@launch
            }

            val flowParams = BillingFlowParams.newBuilder()
                .setProductDetailsParamsList(
                    listOf(
                        BillingFlowParams.ProductDetailsParams.newBuilder()
                            .setProductDetails(details)
                            .build(),
                    ),
                )
                .build()

            val launchResult = withContext(Dispatchers.Main) {
                billingClient.launchBillingFlow(activity, flowParams)
            }

            if (launchResult.responseCode != BillingClient.BillingResponseCode.OK) {
                val message = when (launchResult.responseCode) {
                    BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED -> {
                        scope.launch { syncWithPlayStore(userInitiatedRestore = true) }
                        "You already own the Theme Pack \u2014 restoring it now."
                    }
                    BillingClient.BillingResponseCode.USER_CANCELED -> null
                    else -> "Could not open Google Play checkout (${launchResult.debugMessage.ifBlank { "error ${launchResult.responseCode}" }})."
                }
                _state.update { it.copy(isPurchasing = false, statusMessage = message) }
            }
        }
    }

    override fun clearStatusMessage() {
        _state.update { it.copy(statusMessage = null) }
    }

    override fun onPurchasesUpdated(
        billingResult: BillingResult,
        purchases: MutableList<Purchase>?,
    ) {
        scope.launch {
            when (billingResult.responseCode) {
                BillingClient.BillingResponseCode.OK -> {
                    val outcome = processPurchaseList(
                        purchases = purchases.orEmpty(),
                        allowRevokeIfMissing = false,
                    )
                    _state.update {
                        it.copy(
                            isPurchasing = false,
                            statusMessage = when {
                                outcome.unlocked -> "Thank you! Custom Themes, Castle Keep & Theme Studio are now unlocked."
                                outcome.hasPending -> "Purchase pending \u2014 your themes will unlock automatically once Google Play confirms payment."
                                else -> it.statusMessage
                            },
                        )
                    }
                }

                BillingClient.BillingResponseCode.USER_CANCELED -> {
                    _state.update { it.copy(isPurchasing = false) }
                }

                BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED -> {
                    _state.update { it.copy(isPurchasing = false) }
                    syncWithPlayStore(userInitiatedRestore = true)
                }

                BillingClient.BillingResponseCode.BILLING_UNAVAILABLE -> {
                    _state.update {
                        it.copy(
                            isPurchasing = false,
                            storeReady = false,
                            statusMessage = "Google Play Billing is unavailable on this device.",
                        )
                    }
                }

                else -> {
                    _state.update {
                        it.copy(
                            isPurchasing = false,
                            statusMessage = "Purchase didn't complete (${billingResult.debugMessage.ifBlank { "code ${billingResult.responseCode}" }}).",
                        )
                    }
                }
            }
        }
    }

    private suspend fun syncWithPlayStore(userInitiatedRestore: Boolean) = syncMutex.withLock {
        _state.update {
            it.copy(
                isCheckingStore = true,
                statusMessage = if (userInitiatedRestore) null else it.statusMessage,
            )
        }

        val connected = ensureConnected()
        if (!connected) {
            _state.update {
                it.copy(
                    isCheckingStore = false,
                    storeReady = false,
                    statusMessage = if (userInitiatedRestore) {
                        "Could not reach Google Play to check purchases."
                    } else {
                        it.statusMessage
                    },
                )
            }
            return@withLock
        }

        val details = queryThemePackDetails()
        val price = details?.oneTimePurchaseOfferDetails?.formattedPrice

        val (billingResult, purchasesList) = queryInAppPurchases()

        if (billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
            val outcome = processPurchaseList(
                purchases = purchasesList,
                allowRevokeIfMissing = true,
            )
            _state.update { current ->
                current.copy(
                    isCheckingStore = false,
                    storeReady = details != null,
                    formattedPrice = price ?: current.formattedPrice,
                    statusMessage = when {
                        userInitiatedRestore && outcome.unlocked ->
                            "Theme Pack restored! All custom themes are unlocked."
                        userInitiatedRestore && outcome.hasPending ->
                            "Your purchase is still pending confirmation from Google Play."
                        userInitiatedRestore ->
                            "No previous Theme Pack purchase was found for this Google account."
                        else -> current.statusMessage
                    },
                )
            }
        } else {
            _state.update { current ->
                current.copy(
                    isCheckingStore = false,
                    storeReady = details != null,
                    formattedPrice = price ?: current.formattedPrice,
                    statusMessage = if (userInitiatedRestore) {
                        "Could not check Google Play purchases right now."
                    } else {
                        current.statusMessage
                    },
                )
            }
        }
    }

    private suspend fun queryThemePackDetails(): ProductDetails? {
        val product = QueryProductDetailsParams.Product.newBuilder()
            .setProductId(THEME_PACK_PRODUCT_ID)
            .setProductType(BillingClient.ProductType.INAPP)
            .build()
        val params = QueryProductDetailsParams.newBuilder()
            .setProductList(listOf(product))
            .build()

        val details = suspendCancellableCoroutine<ProductDetails?> { cont ->
            billingClient.queryProductDetailsAsync(params) { billingResult, result ->
                if (!cont.isActive) return@queryProductDetailsAsync
                val matched = if (billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                    result.productDetailsList.firstOrNull { it.productId == THEME_PACK_PRODUCT_ID }
                } else {
                    null
                }
                cont.resume(matched)
            }
        }
        if (details != null) {
            cachedProductDetails = details
        }
        return details
    }

    private suspend fun queryInAppPurchases(): Pair<BillingResult, List<Purchase>> {
        val queryParams = QueryPurchasesParams.newBuilder()
            .setProductType(BillingClient.ProductType.INAPP)
            .build()
        return suspendCancellableCoroutine { cont ->
            billingClient.queryPurchasesAsync(queryParams) { billingResult, purchases ->
                if (cont.isActive) {
                    cont.resume(billingResult to purchases)
                }
            }
        }
    }

    private suspend fun acknowledgePurchaseToken(purchaseToken: String): BillingResult {
        val ackParams = AcknowledgePurchaseParams.newBuilder()
            .setPurchaseToken(purchaseToken)
            .build()
        return suspendCancellableCoroutine { cont ->
            billingClient.acknowledgePurchase(ackParams) { billingResult ->
                if (cont.isActive) {
                    cont.resume(billingResult)
                }
            }
        }
    }

    private data class PurchaseSyncOutcome(
        val unlocked: Boolean,
        val hasPending: Boolean,
    )

    private suspend fun processPurchaseList(
        purchases: List<Purchase>,
        allowRevokeIfMissing: Boolean,
    ): PurchaseSyncOutcome {
        val matching = purchases.filter { THEME_PACK_PRODUCT_ID in it.products }
        val completed = matching.firstOrNull { it.purchaseState == Purchase.PurchaseState.PURCHASED }
        if (completed != null) {
            if (!completed.isAcknowledged) {
                acknowledgePurchaseToken(completed.purchaseToken)
            }
            userPrefsStore.setThemePackPurchased(true)
            _state.update { it.copy(isUnlocked = true) }
            return PurchaseSyncOutcome(unlocked = true, hasPending = false)
        }

        val pending = matching.any { it.purchaseState == Purchase.PurchaseState.PENDING }
        if (allowRevokeIfMissing && !pending) {
            userPrefsStore.setThemePackPurchased(false)
            _state.update { it.copy(isUnlocked = false) }
        }
        return PurchaseSyncOutcome(unlocked = false, hasPending = pending)
    }

    private suspend fun ensureConnected(): Boolean {
        if (billingClient.isReady) return true
        return suspendCancellableCoroutine { cont ->
            billingClient.startConnection(
                object : BillingClientStateListener {
                    override fun onBillingSetupFinished(billingResult: BillingResult) {
                        if (cont.isActive) {
                            cont.resume(billingResult.responseCode == BillingClient.BillingResponseCode.OK)
                        }
                    }

                    override fun onBillingServiceDisconnected() {
                        if (cont.isActive) {
                            cont.resume(false)
                        }
                    }
                },
            )
        }
    }
}
