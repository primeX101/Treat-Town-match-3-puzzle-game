package com.adityamathur.treattown.platform

import android.content.Context
import android.util.Base64
import android.util.Log
import com.adityamathur.treattown.BuildConfig
import com.adityamathur.treattown.core.data.Analytics
import com.adityamathur.treattown.core.data.Catalog
import com.adityamathur.treattown.core.data.PlayerRepository
import com.adityamathur.treattown.core.data.ProductKind
import com.adityamathur.treattown.core.data.Store
import com.adityamathur.treattown.core.data.StoreError
import com.adityamathur.treattown.core.data.StoreState
import com.adityamathur.treattown.core.data.Track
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
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.security.KeyFactory
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Google Play Billing. Every purchase is granted exactly once (tokens are remembered in
 * the player's progress), then consumed (consumables) or acknowledged (remove_ads,
 * starter pack). Pending purchases are granted when they complete. [refresh] runs on every
 * app start and re-checks everything Google Play knows about.
 */
@Singleton
class BillingManager @Inject constructor(
    @param:ApplicationContext context: Context,
    private val activities: CurrentActivity,
    private val player: PlayerRepository,
    private val analytics: Analytics,
) : Store, PurchasesUpdatedListener {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val details = ConcurrentHashMap<String, ProductDetails>()

    private val _state = MutableStateFlow(StoreState())
    override val state: StateFlow<StoreState> = _state.asStateFlow()

    private val client: BillingClient = BillingClient.newBuilder(context)
        .setListener(this)
        .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
        .enableAutoServiceReconnection()
        .build()

    override fun refresh() {
        if (client.isReady) {
            loadProducts()
            verifyPurchases()
            return
        }
        client.startConnection(object : BillingClientStateListener {
            override fun onBillingSetupFinished(result: BillingResult) {
                if (result.responseCode == BillingClient.BillingResponseCode.OK) {
                    _state.update { it.copy(error = null) }
                    loadProducts()
                    verifyPurchases()
                } else {
                    Log.w(TAG, "Billing unavailable: ${result.debugMessage}")
                    _state.update { it.copy(ready = false, error = StoreError.UNAVAILABLE) }
                }
            }

            override fun onBillingServiceDisconnected() {
                // enableAutoServiceReconnection() reconnects on the next call.
            }
        })
    }

    private fun loadProducts() {
        val params = QueryProductDetailsParams.newBuilder()
            .setProductList(
                Catalog.all.map {
                    QueryProductDetailsParams.Product.newBuilder().setProductId(it.id).setProductType(BillingClient.ProductType.INAPP).build()
                },
            )
            .build()
        client.queryProductDetailsAsync(params) { result, query ->
            if (result.responseCode != BillingClient.BillingResponseCode.OK) {
                _state.update { it.copy(error = StoreError.UNAVAILABLE) }
                return@queryProductDetailsAsync
            }
            val list = query.productDetailsList
            list.forEach { details[it.productId] = it }
            val prices = list.mapNotNull { d -> d.oneTimePurchaseOfferDetails?.formattedPrice?.let { d.productId to it } }.toMap()
            _state.update { it.copy(ready = true, prices = prices, error = null) }
        }
    }

    /** Re-checks every purchase Google Play knows about (app start and Restore purchases). */
    private fun verifyPurchases() {
        client.queryPurchasesAsync(
            QueryPurchasesParams.newBuilder().setProductType(BillingClient.ProductType.INAPP).build(),
        ) { result, purchases ->
            if (result.responseCode != BillingClient.BillingResponseCode.OK) return@queryPurchasesAsync
            scope.launch {
                val owned = purchases
                    .filter { it.purchaseState == Purchase.PurchaseState.PURCHASED && verified(it) }
                    .flatMap { it.products }
                    .filter { Catalog.byId(it)?.kind == ProductKind.NON_CONSUMABLE }
                    .toSet()
                player.syncOwnedPurchases(owned)
                _state.update { s -> s.copy(pending = purchases.filter { it.purchaseState == Purchase.PurchaseState.PENDING }.flatMap { it.products }.toSet()) }
                purchases.forEach { handle(it) }
            }
        }
    }

    override fun buy(productId: String) {
        val activity = activities.activity ?: return
        val product = details[productId]
        if (product == null) {
            _state.update { it.copy(error = StoreError.UNAVAILABLE) }
            return
        }
        val params = BillingFlowParams.newBuilder()
            .setProductDetailsParamsList(listOf(BillingFlowParams.ProductDetailsParams.newBuilder().setProductDetails(product).build()))
            .build()
        client.launchBillingFlow(activity, params)
    }

    override fun onPurchasesUpdated(result: BillingResult, purchases: MutableList<Purchase>?) {
        when (result.responseCode) {
            BillingClient.BillingResponseCode.OK -> purchases?.forEach { scope.launch { handle(it) } }
            BillingClient.BillingResponseCode.USER_CANCELED -> Unit
            // Already owned (remove_ads bought on another device): re-check and restore.
            BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED -> verifyPurchases()
            else -> _state.update { it.copy(error = StoreError.FAILED) }
        }
    }

    private suspend fun handle(purchase: Purchase) {
        when (purchase.purchaseState) {
            Purchase.PurchaseState.PENDING -> _state.update { it.copy(pending = it.pending + purchase.products) }
            Purchase.PurchaseState.PURCHASED -> {
                if (!verified(purchase)) {
                    Log.w(TAG, "Signature check failed for ${purchase.products}")
                    return
                }
                for (id in purchase.products) {
                    val product = Catalog.byId(id) ?: continue
                    // One token can hold several products: key the grant by both.
                    if (player.grantPurchase(id, "${purchase.purchaseToken}:$id")) {
                        _state.update { it.copy(lastGranted = id) }
                        val offer = details[id]?.oneTimePurchaseOfferDetails
                        Track.iapPurchase(analytics, id, (offer?.priceAmountMicros ?: 0L) / 1_000_000.0, offer?.priceCurrencyCode ?: "")
                    }
                    if (product.kind == ProductKind.CONSUMABLE) {
                        client.consumeAsync(ConsumeParams.newBuilder().setPurchaseToken(purchase.purchaseToken).build()) { _, _ -> }
                    } else if (!purchase.isAcknowledged) {
                        client.acknowledgePurchase(AcknowledgePurchaseParams.newBuilder().setPurchaseToken(purchase.purchaseToken).build()) { }
                    }
                }
                _state.update { it.copy(pending = it.pending - purchase.products.toSet()) }
            }
            else -> Unit
        }
    }

    override fun restore() = refresh()

    override fun clearLastGranted() = _state.update { it.copy(lastGranted = null) }

    override fun debugGrant(productId: String) {
        if (!BuildConfig.DEBUG) return
        scope.launch {
            if (player.grantPurchase(productId, "debug-${System.nanoTime()}")) _state.update { it.copy(lastGranted = productId) }
        }
    }

    /**
     * Checks Google Play's signature with your app's licence key (local.properties
     * `play.licenseKey`). Without a key the check is skipped (debug and first setup).
     * For stronger protection, verify tokens on a server; this game is offline by design.
     */
    private fun verified(purchase: Purchase): Boolean {
        val key = BuildConfig.PLAY_LICENSE_KEY
        if (key.isBlank()) return true
        return runCatching {
            val publicKey = KeyFactory.getInstance("RSA").generatePublic(X509EncodedKeySpec(Base64.decode(key, Base64.DEFAULT)))
            Signature.getInstance("SHA1withRSA").run {
                initVerify(publicKey)
                update(purchase.originalJson.toByteArray())
                verify(Base64.decode(purchase.signature, Base64.DEFAULT))
            }
        }.getOrDefault(false)
    }

    private companion object {
        const val TAG = "Billing"
    }
}
