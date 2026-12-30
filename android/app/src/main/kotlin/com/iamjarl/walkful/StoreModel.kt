package com.iamjarl.walkful

import android.app.Activity
import android.app.Application
import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.android.billingclient.api.AcknowledgePurchaseParams
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClient.BillingResponseCode
import com.android.billingclient.api.BillingClient.ProductType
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
import com.iamjarl.walkful.core.ProOwnership
import kotlin.coroutines.resume
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

/** What the paywall and Settings show about the purchase. */
data class StoreState(
    /** The price as Google Play writes it, such as "39,00 kr.", once it has answered. */
    val price: String? = null,
    val status: Status = Status.IDLE,
) {
    enum class Status(@param:StringRes val message: Int? = null) {
        IDLE, LOADING, BUYING, RESTORING,

        /** Paid some other way that isn't through yet. Pro opens when it is. */
        PENDING(R.string.store_pending),
        UNREACHABLE(R.string.store_unreachable),
        UNAVAILABLE(R.string.store_unavailable),
        FAILED(R.string.store_failed),
        NOTHING_TO_RESTORE(R.string.store_nothing_to_restore),
    }

    val isBusy get() = status == Status.LOADING || status == Status.BUYING || status == Status.RESTORING
}

/**
 * Walkful Pro, a one-time product that is never used up, through Google Play Billing: the same
 * product and the same answers as Store.swift on iOS, built as It's chopped's Store.kt. Walkful has
 * no server, so it trusts what Google Play on the phone says. Nothing about a purchase goes anywhere
 * else, and the billing library's own logging to Google is left out (app/build.gradle.kts).
 */
class StoreModel(app: Application) : AndroidViewModel(app), PurchasesUpdatedListener {
    companion object {
        /** The product's ID in Play Console, the same as on the App Store. Permanent once made there. */
        const val PRO_ID = "com.iamjarl.walkful.pro"
        private const val CONNECT_TIMEOUT = 15_000L
    }

    var state by mutableStateOf(StoreState())
        private set

    private var product: ProductDetails? = null
    private val connecting = Mutex()
    private val loading = Mutex()

    /**
     * Counts the purchases Google Play has told us about, so a look at what is owned that began
     * before one can't overwrite it. Main thread only, as everything here.
     */
    private var changes = 0

    private val client = BillingClient.newBuilder(app)
        .setListener(this)
        .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
        .enableAutoServiceReconnection()
        .build()

    /** Asks again what this Google account owns. Called each time Walkful comes to the front. */
    fun refresh() {
        viewModelScope.launch { readOwned() }
    }

    /** The paywall is on screen: the moment to get the price, also after a start without a connection. */
    fun paywallOpened() {
        clearMessage()
        viewModelScope.launch { loadProduct() }
    }

    /** Forgets how the last try went. A payment on its way stays. */
    fun clearMessage() {
        if (!state.isBusy && state.status != StoreState.Status.PENDING) set(StoreState.Status.IDLE)
    }

    /** Buys Pro. Google Play shows its own sheet, and the answer comes to [onPurchasesUpdated]. */
    fun buy(activity: Activity) {
        if (state.isBusy) return
        viewModelScope.launch {
            // The product can still be missing. Try once more, and say so if it doesn't come.
            loadProduct()
            val details = product ?: return@launch
            if (!connect()) return@launch set(StoreState.Status.UNREACHABLE)
            set(StoreState.Status.BUYING)
            val item = BillingFlowParams.ProductDetailsParams.newBuilder().setProductDetails(details)
            offer(details)?.offerToken?.takeIf { it.isNotEmpty() }?.let(item::setOfferToken)
            val result = client.launchBillingFlow(
                activity,
                BillingFlowParams.newBuilder().setProductDetailsParamsList(listOf(item.build())).build(),
            )
            if (result.responseCode != BillingResponseCode.OK) ended(result.responseCode)
        }
    }

    /** Asks Google Play which purchases this account has, and says so when Pro isn't among them. */
    fun restore() {
        if (state.isBusy) return
        viewModelScope.launch {
            set(StoreState.Status.RESTORING)
            val answered = readOwned()
            if (state.status != StoreState.Status.RESTORING) return@launch
            set(
                when {
                    !answered -> StoreState.Status.UNREACHABLE
                    ProStatus.isPro -> StoreState.Status.IDLE
                    else -> StoreState.Status.NOTHING_TO_RESTORE
                },
            )
        }
    }

    /** Google Play's answer to a purchase: one made here, or one that went through meanwhile. */
    override fun onPurchasesUpdated(result: BillingResult, purchases: List<Purchase>?) {
        viewModelScope.launch {
            if (result.responseCode == BillingResponseCode.OK) {
                changes += 1
                take(purchases.orEmpty(), everything = false)
                if (state.status == StoreState.Status.BUYING) set(StoreState.Status.IDLE)
            } else {
                ended(result.responseCode)
            }
        }
    }

    /** A purchase that didn't go through, or that wasn't needed. */
    private suspend fun ended(code: Int) {
        when (code) {
            BillingResponseCode.USER_CANCELED -> set(StoreState.Status.IDLE)
            BillingResponseCode.ITEM_ALREADY_OWNED -> {
                val answered = readOwned()
                when {
                    !answered -> set(StoreState.Status.UNREACHABLE)
                    ProStatus.isPro -> set(StoreState.Status.IDLE)
                    // Google Play also says "owned" about a payment that is still on its way.
                    state.status != StoreState.Status.PENDING -> set(StoreState.Status.FAILED)
                }
            }
            BillingResponseCode.SERVICE_UNAVAILABLE,
            BillingResponseCode.SERVICE_DISCONNECTED,
            BillingResponseCode.NETWORK_ERROR,
            BillingResponseCode.BILLING_UNAVAILABLE,
            -> set(StoreState.Status.UNREACHABLE)
            else -> set(StoreState.Status.FAILED)
        }
    }

    /** Connects to Google Play on the phone. False when it can't be reached, or isn't there. */
    private suspend fun connect(): Boolean = connecting.withLock {
        if (client.isReady) return@withLock true
        withTimeoutOrNull(CONNECT_TIMEOUT) {
            suspendCancellableCoroutine { waiting ->
                client.startConnection(object : BillingClientStateListener {
                    override fun onBillingSetupFinished(result: BillingResult) {
                        if (waiting.isActive) waiting.resume(result.responseCode == BillingResponseCode.OK)
                    }

                    // The client reconnects by itself (enableAutoServiceReconnection).
                    override fun onBillingServiceDisconnected() = Unit
                })
            }
        } ?: false
    }

    /** Gets the product and its price. Calls that overlap wait for the same answer. */
    private suspend fun loadProduct() = loading.withLock {
        if (product != null) return@withLock
        val showing = state.status != StoreState.Status.PENDING
        if (showing) set(StoreState.Status.LOADING)
        val answer = fetchProduct()
        if (showing && state.status == StoreState.Status.LOADING) set(answer)
    }

    private suspend fun fetchProduct(): StoreState.Status {
        if (!connect()) return StoreState.Status.UNREACHABLE
        val pro = QueryProductDetailsParams.Product.newBuilder().setProductId(PRO_ID).setProductType(ProductType.INAPP).build()
        val result = client.queryProductDetails(QueryProductDetailsParams.newBuilder().setProductList(listOf(pro)).build())
        if (result.billingResult.responseCode != BillingResponseCode.OK) return StoreState.Status.UNREACHABLE
        val details = result.productDetailsList?.firstOrNull { it.productId == PRO_ID } ?: return StoreState.Status.UNAVAILABLE
        product = details
        state = state.copy(price = offer(details)?.formattedPrice)
        return StoreState.Status.IDLE
    }

    /** The one way to buy Pro: its first one-time offer. */
    private fun offer(details: ProductDetails): ProductDetails.OneTimePurchaseOfferDetails? =
        details.oneTimePurchaseOfferDetailsList?.firstOrNull() ?: details.oneTimePurchaseOfferDetails

    /** Reads every purchase this account has. False when Google Play didn't answer; then nothing changes. */
    private suspend fun readOwned(): Boolean {
        val before = changes
        if (!connect()) return false
        val result = client.queryPurchasesAsync(QueryPurchasesParams.newBuilder().setProductType(ProductType.INAPP).build())
        if (result.billingResult.responseCode != BillingResponseCode.OK) return false
        // A purchase that came in while this looked is newer, so it stands.
        if (changes == before) take(result.purchasesList, everything = true)
        return true
    }

    /**
     * Opens Pro, and acknowledges a new purchase. Pro closes only on the whole list of what the
     * account owns, where a refunded purchase is gone.
     */
    private suspend fun take(purchases: List<Purchase>, everything: Boolean) {
        val answer = ProOwnership.read(
            purchases.map {
                ProOwnership.Seen(
                    products = it.productsList.map { product -> product.productId },
                    purchased = it.purchaseState == Purchase.PurchaseState.PURCHASED,
                    pending = it.purchaseState == Purchase.PurchaseState.PENDING,
                    acknowledged = it.isAcknowledged,
                    token = it.purchaseToken,
                )
            },
            PRO_ID,
        )
        if (answer.owns || everything) ProStatus.setOwned(getApplication(), answer.owns)
        when {
            answer.pending -> set(StoreState.Status.PENDING)
            state.status == StoreState.Status.PENDING -> set(StoreState.Status.IDLE)
        }
        // One that fails here is still unacknowledged the next time Walkful looks, and is tried again.
        for (token in answer.toAcknowledge) {
            client.acknowledgePurchase(AcknowledgePurchaseParams.newBuilder().setPurchaseToken(token).build())
        }
    }

    private fun set(status: StoreState.Status) {
        state = state.copy(status = status)
    }

    override fun onCleared() {
        client.endConnection()
    }
}
