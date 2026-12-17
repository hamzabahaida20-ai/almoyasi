package ma.juris.data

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
import com.android.billingclient.api.acknowledgePurchase
import com.android.billingclient.api.queryProductDetails
import com.android.billingclient.api.queryPurchasesAsync
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import kotlin.coroutines.resume

/**
 * نسخة Premium: شراء لمرة واحدة (منتج غير مستهلَك) عبر Google Play Billing.
 *
 * - الشراء مرتبط بحساب Google Play على الهاتف، فيعود تلقائياً بعد حذف التطبيق وإعادة تثبيته بالحساب نفسه.
 * - تُحفظ آخر حالة معروفة في ملف داخل noBackupFilesDir (لا يدخل النسخ الاحتياطي ولا النقل بين الأجهزة)،
 *   وتُصحَّح عند كل إقلاع من المتجر. إن تعذّر الاتصال تبقى الحالة المخزّنة.
 * - يجب إنشاء المنتج في Play Console بالمعرّف [PRODUCT_ID] (نوع: منتج داخل التطبيق / شراء لمرة واحدة).
 */
object Premium {
    /** معرّف المنتج في Play Console. */
    const val PRODUCT_ID = "premium_lifetime"

    data class Ui(val price: String? = null, val busy: Boolean = false, val message: String? = null)

    private val _isPremium = MutableStateFlow(false)
    val isPremium: StateFlow<Boolean> = _isPremium.asStateFlow()

    private val _ui = MutableStateFlow(Ui())
    val ui: StateFlow<Ui> = _ui.asStateFlow()

    private var appCtx: Context? = null
    private var scope: CoroutineScope? = null
    private var client: BillingClient? = null
    private var details: ProductDetails? = null
    private val lock = Mutex()

    /** يُستدعى مرة واحدة من JurisApp.onCreate قبل تحميل الإعدادات. */
    fun init(ctx: Context, appScope: CoroutineScope) {
        appCtx = ctx.applicationContext
        scope = appScope
        _isPremium.value = runCatching { flagFile()?.exists() == true }.getOrDefault(false)
        appScope.launch { refresh() }
    }

    private fun flagFile(): File? = appCtx?.let { File(it.noBackupFilesDir, "premium.flag") }

    private fun setPremium(v: Boolean) {
        runCatching { val f = flagFile(); if (v) f?.writeText("1") else f?.delete() }
        _isPremium.value = v
    }

    private fun fail(msg: String) {
        _ui.value = _ui.value.copy(busy = false, message = msg)
    }

    fun clearMessage() {
        _ui.value = _ui.value.copy(message = null)
    }

    private suspend fun ready(): BillingClient? = lock.withLock {
        val ctx = appCtx ?: return@withLock null
        val c = client ?: BillingClient.newBuilder(ctx)
            .setListener { r, list -> onPurchasesUpdated(r, list) }
            .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
            .build()
            .also { client = it }
        if (c.isReady) return@withLock c
        withTimeoutOrNull(10_000L) {
            suspendCancellableCoroutine<BillingClient?> { cont ->
                c.startConnection(object : BillingClientStateListener {
                    override fun onBillingSetupFinished(r: BillingResult) {
                        if (cont.isActive) cont.resume(if (r.responseCode == BillingClient.BillingResponseCode.OK) c else null)
                    }
                    override fun onBillingServiceDisconnected() {}
                })
            }
        }
    }

    /** يتحقق من المشتريات في المتجر ويحدّث الحالة. يرجع true إن نجح الاستعلام (حتى لو لا توجد عملية شراء). */
    suspend fun refresh(): Boolean {
        val c = ready() ?: return false
        val res = runCatching {
            c.queryPurchasesAsync(QueryPurchasesParams.newBuilder().setProductType(BillingClient.ProductType.INAPP).build())
        }.getOrNull() ?: return false
        if (res.billingResult.responseCode != BillingClient.BillingResponseCode.OK) return false
        val mine = res.purchasesList.filter { PRODUCT_ID in it.products }
        mine.forEach { acknowledge(c, it) }
        val owned = mine.any { it.purchaseState == Purchase.PurchaseState.PURCHASED }
        setPremium(owned)
        if (!owned && mine.any { it.purchaseState == Purchase.PurchaseState.PENDING }) {
            _ui.value = _ui.value.copy(message = "الدفع قيد المعالجة؛ ستُفعَّل الميزات فور اكتماله.")
        }
        loadDetails(c)
        return true
    }

    private suspend fun acknowledge(c: BillingClient, p: Purchase) {
        if (p.purchaseState == Purchase.PurchaseState.PURCHASED && !p.isAcknowledged) {
            runCatching {
                c.acknowledgePurchase(AcknowledgePurchaseParams.newBuilder().setPurchaseToken(p.purchaseToken).build())
            }
        }
    }

    private suspend fun loadDetails(c: BillingClient) {
        val params = QueryProductDetailsParams.newBuilder()
            .setProductList(
                listOf(
                    QueryProductDetailsParams.Product.newBuilder()
                        .setProductId(PRODUCT_ID)
                        .setProductType(BillingClient.ProductType.INAPP)
                        .build(),
                ),
            )
            .build()
        val r = runCatching { c.queryProductDetails(params) }.getOrNull() ?: return
        details = r.productDetailsList?.firstOrNull()
        _ui.value = _ui.value.copy(price = details?.oneTimePurchaseOfferDetails?.formattedPrice)
    }

    /** يفتح نافذة الدفع التابعة لـ Google Play. */
    fun purchase(activity: Activity) {
        val sc = scope ?: return
        sc.launch {
            _ui.value = _ui.value.copy(busy = true, message = null)
            val c = ready()
            if (c == null) {
                fail("خدمة الدفع غير متاحة الآن. تأكد من الاتصال بالإنترنت ومن أن التطبيق مثبّت من Google Play.")
                return@launch
            }
            if (details == null) loadDetails(c)
            val d = details
            if (d == null) {
                fail("المنتج غير متاح حالياً. حاول لاحقاً.")
                return@launch
            }
            val flow = BillingFlowParams.newBuilder()
                .setProductDetailsParamsList(
                    listOf(BillingFlowParams.ProductDetailsParams.newBuilder().setProductDetails(d).build()),
                )
                .build()
            val r = withContext(Dispatchers.Main) { c.launchBillingFlow(activity, flow) }
            when (r.responseCode) {
                BillingClient.BillingResponseCode.OK -> _ui.value = _ui.value.copy(busy = false)
                BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED -> {
                    val ok = refresh()
                    _ui.value = _ui.value.copy(busy = false, message = if (ok && _isPremium.value) "تمت استعادة Premium على حسابك." else null)
                }
                else -> fail("تعذّر فتح نافذة الدفع. حاول لاحقاً.")
            }
        }
    }

    /** استعادة المشتريات: يعيد قراءتها من حساب Google Play. */
    fun restore() {
        val sc = scope ?: return
        sc.launch {
            _ui.value = _ui.value.copy(busy = true, message = null)
            val ok = refresh()
            val msg = when {
                !ok -> "تعذّر الاتصال بـ Google Play. تأكد من الإنترنت وحاول مجدداً."
                _isPremium.value -> "تمت استعادة Premium على حسابك."
                else -> "لم يُعثر على عملية شراء على حساب Google Play المستعمل في هذا الهاتف."
            }
            _ui.value = _ui.value.copy(busy = false, message = msg)
        }
    }

    private fun onPurchasesUpdated(r: BillingResult, list: List<Purchase>?) {
        val sc = scope ?: return
        when (r.responseCode) {
            BillingClient.BillingResponseCode.OK -> sc.launch {
                val c = ready()
                var done = false
                var pending = false
                list.orEmpty().filter { PRODUCT_ID in it.products }.forEach { p ->
                    when (p.purchaseState) {
                        Purchase.PurchaseState.PURCHASED -> {
                            if (c != null) acknowledge(c, p)
                            setPremium(true)
                            done = true
                        }
                        Purchase.PurchaseState.PENDING -> pending = true
                        else -> {}
                    }
                }
                _ui.value = _ui.value.copy(
                    busy = false,
                    message = when {
                        done -> "تم تفعيل Premium. شكراً لدعمك!"
                        pending -> "الدفع قيد المعالجة؛ ستُفعَّل الميزات فور اكتماله."
                        else -> null
                    },
                )
            }
            BillingClient.BillingResponseCode.USER_CANCELED -> _ui.value = _ui.value.copy(busy = false)
            BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED -> sc.launch {
                val ok = refresh()
                _ui.value = _ui.value.copy(busy = false, message = if (ok && _isPremium.value) "تمت استعادة Premium على حسابك." else null)
            }
            else -> fail("تعذّر إتمام الشراء. حاول لاحقاً.")
        }
    }
}
