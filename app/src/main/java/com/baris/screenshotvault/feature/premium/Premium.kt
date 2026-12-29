package com.baris.screenshotvault.feature.premium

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
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams
import com.baris.screenshotvault.BuildConfig
import com.baris.screenshotvault.core.premium.Entitlement
import com.baris.screenshotvault.core.premium.PremiumFeature
import com.baris.screenshotvault.core.premium.PurchaseCheck
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Play Console: one subscription "premium" with the base plans "monthly" and "yearly". */
data class Plan(val id: String, val price: String, val micros: Long, val offerToken: String)

/** Premium is a running Play subscription, or time given by a code. */
object Premium {
    private const val PRODUCT = "premium"
    private val state = MutableStateFlow(false)
    val active = state.asStateFlow()
    private val planState = MutableStateFlow<List<Plan>>(emptyList())
    val plans = planState.asStateFlow()
    private var client: BillingClient? = null
    private var details: ProductDetails? = null

    private fun store(context: Context) = context.getSharedPreferences("premium", Context.MODE_PRIVATE)

    fun subscribed(context: Context) = store(context).getBoolean("subscribed", false)

    /**
     * Until when a code has given premium, in seconds; 0 if none has. Once the app knows the server's key, only what the server
     * has signed counts, and only for the account it was signed for.
     */
    fun codeUntil(context: Context): Long {
        if (BuildConfig.PREMIUM_PUBLIC_KEY.isEmpty()) return store(context).getLong("until", 0)
        val given = Entitlement.read(BuildConfig.PREMIUM_PUBLIC_KEY, store(context).getString("entitlement", null)) ?: return 0
        val account = accountId()
        return if (account == null || account == given.account) given.until else 0
    }

    /** False if the server's answer is not signed as it should be; nothing is changed then. */
    fun setCode(context: Context, until: Long, entitlement: String?): Boolean {
        val edit = store(context).edit().putLong("until", until)
        if (BuildConfig.PREMIUM_PUBLIC_KEY.isNotEmpty()) {
            val given = Entitlement.read(BuildConfig.PREMIUM_PUBLIC_KEY, entitlement) ?: return false
            // The server's clock is right, whatever this device has shown before.
            edit.putString("entitlement", entitlement).putLong("latest", given.issued)
        } else {
            edit.remove("latest")
        }
        edit.apply()
        reload(context)
        return true
    }

    /** Time from before the server signed it is asked for once more, so that nobody loses what a code has given them. */
    suspend fun renewCode(context: Context) {
        val hasUnsigned = store(context).getLong("until", 0) * 1000 > System.currentTimeMillis() && codeUntil(context) == 0L
        if (!hasUnsigned || BuildConfig.PREMIUM_API_URL.isEmpty() || accountId() == null) return
        (restoreCode() as? RedeemResult.Success)?.let { setCode(context, it.until, it.entitlement) }
    }

    /** Whether [feature] can be used, also by those who opened it for a day. */
    fun has(feature: PremiumFeature) = state.value || Unlocks.isOpen(feature)

    /** Reads what is stored. Called before the first screen, so that nothing is locked or advertised for a moment. */
    fun reload(context: Context) {
        Unlocks.reload(context)
        val now = System.currentTimeMillis() / 1000
        val latest = store(context).getLong("latest", 0)
        if (now > latest) store(context).edit().putLong("latest", now).apply()
        state.value = subscribed(context) || Entitlement("", codeUntil(context), 0).isRunning(now, latest)
    }

    /** Safe to call again; it then only asks Play what is owned. */
    fun connect(context: Context) {
        val app = context.applicationContext
        reload(app)
        client?.let { if (it.isReady) return refresh(app) else return }
        val created = BillingClient.newBuilder(app)
            .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
            .enableAutoServiceReconnection()
            .setListener { result, purchases ->
                if (result.responseCode == BillingClient.BillingResponseCode.OK && purchases != null) accept(app, purchases)
            }
            .build()
        client = created
        created.startConnection(object : BillingClientStateListener {
            override fun onBillingSetupFinished(result: BillingResult) {
                if (result.responseCode != BillingClient.BillingResponseCode.OK) {
                    client = null
                    return
                }
                refresh(app)
                loadPlans()
            }

            override fun onBillingServiceDisconnected() = Unit
        })
    }

    fun refresh(context: Context) {
        val params = QueryPurchasesParams.newBuilder().setProductType(BillingClient.ProductType.SUBS).build()
        client?.queryPurchasesAsync(params) { result, purchases ->
            // A failed question must not take premium away.
            if (result.responseCode == BillingClient.BillingResponseCode.OK) accept(context, purchases)
        }
    }

    private fun accept(context: Context, purchases: List<Purchase>) {
        val owned = purchases.filter {
            PRODUCT in it.products && it.purchaseState == Purchase.PurchaseState.PURCHASED &&
                PurchaseCheck.isGenuine(BuildConfig.PLAY_LICENSE_KEY, it.originalJson, it.signature)
        }
        owned.filterNot { it.isAcknowledged }.forEach {
            // Play refunds a purchase that is not acknowledged within three days.
            client?.acknowledgePurchase(AcknowledgePurchaseParams.newBuilder().setPurchaseToken(it.purchaseToken).build()) { _ -> }
        }
        store(context).edit().putBoolean("subscribed", owned.isNotEmpty()).apply()
        reload(context)
    }

    private fun loadPlans() {
        val product = QueryProductDetailsParams.Product.newBuilder()
            .setProductId(PRODUCT).setProductType(BillingClient.ProductType.SUBS).build()
        client?.queryProductDetailsAsync(QueryProductDetailsParams.newBuilder().setProductList(listOf(product)).build()) { _, result ->
            val found = result.productDetailsList.firstOrNull() ?: return@queryProductDetailsAsync
            details = found
            planState.value = found.subscriptionOfferDetails.orEmpty()
                .groupBy { it.basePlanId }
                .mapNotNull { (id, offers) ->
                    // An offer (such as a free trial) wins over the plain base plan; the price shown is the renewing one.
                    val offer = offers.firstOrNull { it.offerId != null } ?: offers.first()
                    val phase = offer.pricingPhases.pricingPhaseList.lastOrNull() ?: return@mapNotNull null
                    Plan(id, phase.formattedPrice, phase.priceAmountMicros, offer.offerToken)
                }
                .sortedBy { it.micros }
        }
    }

    fun buy(activity: Activity, plan: Plan) {
        val product = BillingFlowParams.ProductDetailsParams.newBuilder()
            .setProductDetails(details ?: return).setOfferToken(plan.offerToken).build()
        client?.launchBillingFlow(activity, BillingFlowParams.newBuilder().setProductDetailsParamsList(listOf(product)).build())
    }
}
