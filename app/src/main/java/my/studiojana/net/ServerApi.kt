package my.studiojana.net

import android.annotation.SuppressLint
import android.content.Context
import android.provider.Settings
import kotlinx.coroutines.flow.MutableStateFlow
import my.studiojana.data.Vault
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/** Status langganan user dari server. */
data class Account(
    val code: String,
    val kind: String,          // unlimited | coins
    val coins: Int,
    val expiresAt: Long,
    val dailyLimit: Int,
    val usedToday: Int,
    val active: Boolean,
    val reason: String,
    val costOmni: Int,
    val costVeo: Int,
    val costImage: Int,
    val telegram: String,
    val whatsapp: String,
    val username: String = "",
    val spentTotal: Int = 0,
    val earnedTotal: Int = 0,
    val totalUsed: Int = 0,
    val createdAt: Long = 0,
    val phone: String = "",
    val costImageRef: Int = 2,
) {
    companion object {
        fun from(o: JSONObject): Account {
            val c = o.optJSONObject("costs") ?: JSONObject()
            val k = o.optJSONObject("contact") ?: JSONObject()
            return Account(
                o.optString("code"), o.optString("kind"), o.optInt("coins"), o.optLong("expires_at"),
                o.optInt("daily_limit"), o.optInt("used_today"), o.optBoolean("active"), o.optString("reason"),
                c.optInt("omni", 1), c.optInt("veo", 1), c.optInt("image", 1),
                k.optString("telegram"), k.optString("whatsapp"),
                o.optString("username"), o.optInt("spent_total"), o.optInt("earned_total"),
                o.optInt("total_used"), o.optLong("created_at"), o.optString("phone")
            ).copy(costImageRef = c.optInt("image_ref", 2))
        }
    }
}

/** Mesej "pakej tamat / koin habis" untuk dipaparkan dengan butang Telegram & WhatsApp. */
data class Blocked(val message: String, val telegram: String, val whatsapp: String, val reason: String = "")

/** Status roda Earn. */
data class EarnState(
    val spinsLeft: Int, val spinLimit: Int, val spinsToday: Int,
    val streak: Int, val streakToday: Int, val bonusDay: Boolean, val daysToBonus: Int,
    val wait: Int, val hasLinks: Boolean,
) {
    companion object {
        fun from(o: JSONObject) = EarnState(
            o.optInt("spins_left"), o.optInt("spin_limit"), o.optInt("spins_today"),
            o.optInt("streak"), o.optInt("streak_today"), o.optBoolean("bonus_day"), o.optInt("days_to_bonus"),
            o.optInt("wait"), o.optBoolean("has_links")
        )
    }
}

data class SpinResult(val id: String, val prize: Int, val link: String, val wait: Int)
data class ClaimResult(val credited: Int, val message: String)
data class LedgerItem(val delta: Int, val kind: String, val note: String, val at: Long)

/** Pakej jualan yang ditetapkan admin. price dalam sen. */
data class Package(
    val id: Int, val name: String, val kind: String, val coins: Int, val days: Int,
    val dailyLimit: Int, val price: Int, val tag: String, val active: Boolean, val sort: Int,
    val discount: Int = 0, val finalPrice: Int = price,
) {
    /** Harga yang dibayar (selepas diskaun). */
    val priceText get() = "RM" + String.format(java.util.Locale.US, "%.2f", finalPrice / 100.0)
    val oldPriceText get() = "RM" + String.format(java.util.Locale.US, "%.2f", price / 100.0)
    fun json(): JSONObject = JSONObject().put("name", name).put("kind", kind).put("coins", coins).put("days", days)
        .put("daily_limit", dailyLimit).put("price", String.format(java.util.Locale.US, "%.2f", price / 100.0))
        .put("tag", tag).put("active", active).put("sort", sort).put("discount", discount)

    companion object {
        fun from(o: JSONObject) = Package(
            o.optInt("id"), o.optString("name"), o.optString("kind"), o.optInt("coins"), o.optInt("days"),
            o.optInt("daily_limit"), o.optInt("price"), o.optString("tag"), o.optBoolean("active", true), o.optInt("sort"),
            o.optInt("discount"), o.optInt("final_price", o.optInt("price"))
        )
    }
}

/** Produk TikTok Shop dari carian hot (Scrapier). */
data class HotProduct(
    val id: String, val name: String, val price: Double?, val orig: Double?, val off: String,
    val sold: Long, val rating: Double?, val reviews: Long, val img: String, val url: String, val seller: String,
    val totalSold: Long = 0, val commission: Double? = null, val growth: Double? = null, val category: String = "",
)

data class HotResult(val products: List<HotProduct>, val nextCursor: String, val at: Long, val cached: Boolean)
data class HotCat(val label: String, val value: String, val parent: String)
data class HotConfig(val on: Boolean, val keywords: List<String>, val rankOn: Boolean, val categories: List<HotCat>)
data class HotRank(val products: List<HotProduct>, val hasMore: Boolean, val date: String, val at: Long)

data class PayMethods(val toyyib: Boolean, val tng: Boolean, val sandbox: Boolean)
data class OrderStart(val id: String, val method: String, val amount: Int, val payUrl: String, val qrUrl: String)
data class Order(
    val id: String, val pkg: Package, val amount: Int, val method: String, val status: String,
    val ref: String, val note: String, val createdAt: Long, val username: String = "", val phone: String = "",
) {
    companion object {
        fun from(o: JSONObject) = Order(
            o.optString("id"), Package.from(o.optJSONObject("pkg") ?: JSONObject()), o.optInt("amount"),
            o.optString("method"), o.optString("status"), o.optString("ref"), o.optString("note"),
            o.optLong("created_at"), o.optString("username"), o.optString("phone")
        )
    }
}

/** Mesej siaran admin kepada semua user. */
data class Broadcast(val id: String, val title: String, val text: String, val btnLabel: String, val btnLink: String)
data class AppConfig(val telegram: String, val whatsapp: String, val broadcast: Broadcast?)

/**
 * Server Studio Jana (Cloudflare Worker). Semua API key berada di server;
 * app hanya pegang token aktivasi (disulitkan dalam Vault) + ID telefon.
 */
object ServerApi {
    /** URL server Cloudflare Worker. */
    const val BASE = "https://studiojana-api.ahadiisa93.workers.dev"

    private val JSON = "application/json".toMediaType()
    val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(300, TimeUnit.SECONDS)
        .writeTimeout(180, TimeUnit.SECONDS)
        .build()

    val account = MutableStateFlow<Account?>(null)
    val blocked = MutableStateFlow<Blocked?>(null)
    val activated = MutableStateFlow(false)
    /** true = tunjuk popup log masuk / daftar. */
    val needLogin = MutableStateFlow(false)
    val earn = MutableStateFlow<EarnState?>(null)
    val config = MutableStateFlow(AppConfig("", "", null))

    private lateinit var deviceId: String

    @SuppressLint("HardwareIds")
    fun init(ctx: Context) {
        deviceId = Settings.Secure.getString(ctx.contentResolver, Settings.Secure.ANDROID_ID)
            ?: Vault.get("srv_dev").ifBlank { java.util.UUID.randomUUID().toString().also { Vault.put("srv_dev", it) } }
        activated.value = token().isNotBlank()
    }

    private fun token() = Vault.get("srv_token")

    fun signOut() {
        Vault.put("srv_token", "")
        account.value = null
        earn.value = null
        activated.value = false
    }

    /** Tambah header pengesahan user. */
    fun Request.Builder.user(): Request.Builder =
        header("authorization", "Bearer " + token()).header("x-device", deviceId)

    private fun parse(r: Response): JSONObject {
        val body = r.body?.string().orEmpty()
        val o = try {
            JSONObject(body)
        } catch (e: Exception) {
            JSONObject().put("ok", false).put("error", body.take(200).ifBlank { "HTTP ${r.code}" })
        }
        check(r, o)
        return o
    }

    /** Kendalikan 401 (log keluar), 402/429 (pakej tamat / koin habis / had harian). */
    fun check(r: Response, o: JSONObject) {
        if (r.isSuccessful && o.optBoolean("ok", true)) return
        val msg = o.optString("error").ifBlank { "Ralat server (HTTP ${r.code})" }
        when (r.code) {
            401 -> if (o.optString("reason") == "unauthorized") {
                signOut()
                needLogin.value = true
            }
            402 -> {
                val k = o.optJSONObject("contact") ?: JSONObject()
                blocked.value = Blocked(
                    msg,
                    k.optString("telegram").ifBlank { account.value?.telegram.orEmpty() },
                    k.optString("whatsapp").ifBlank { account.value?.whatsapp.orEmpty() },
                    o.optString("reason")
                )
                refreshQuietly()
            }
        }
        throw ApiException(r.code, msg)
    }

    fun post(path: String, body: RequestBody): JSONObject =
        http.newCall(Request.Builder().url(BASE + path).user().post(body).build()).execute().use { parse(it) }

    fun postJson(path: String, body: JSONObject): JSONObject = post(path, body.toString().toRequestBody(JSON))

    fun get(path: String): JSONObject =
        http.newCall(Request.Builder().url(BASE + path).user().get().build()).execute().use { parse(it) }

    private fun publicPost(path: String, body: JSONObject): JSONObject {
        val req = Request.Builder().url(BASE + path).post(body.put("device", deviceId).toString().toRequestBody(JSON)).build()
        return http.newCall(req).execute().use { r ->
            val text = r.body?.string().orEmpty()
            val o = try { JSONObject(text) } catch (e: Exception) { JSONObject().put("ok", false).put("error", "HTTP ${r.code}") }
            if (!r.isSuccessful || !o.optBoolean("ok", true)) throw ApiException(r.code, o.optString("error").ifBlank { "HTTP ${r.code}" })
            o
        }
    }

    private fun signedIn(o: JSONObject): Account {
        Vault.put("srv_token", o.optString("token"))
        val a = Account.from(o)
        account.value = a
        activated.value = true
        needLogin.value = false
        refreshQuietly()
        return a
    }

    /** Aktifkan app dengan kod. */
    fun activate(code: String): Account =
        signedIn(publicPost("/v1/activate", JSONObject().put("code", code.trim().uppercase())))

    fun login(username: String, password: String): Account =
        signedIn(publicPost("/v1/login", JSONObject().put("username", username.trim().lowercase()).put("password", password)))

    fun signup(username: String, phone: String, password: String): Account =
        signedIn(
            publicPost(
                "/v1/signup",
                JSONObject().put("username", username.trim().lowercase()).put("phone", phone.trim()).put("password", password)
            )
        )

    /** Tambah / tukar no telefon akaun. */
    fun setPhone(phone: String): Account {
        val a = Account.from(postJson("/v1/phone", JSONObject().put("phone", phone.trim())))
        account.value = a
        return a
    }

    /** Muat semula status langganan. */
    fun me(): Account {
        val o = get("/v1/me")
        val a = Account.from(o)
        account.value = a
        o.optJSONObject("earn")?.let { earn.value = EarnState.from(it) }
        return a
    }

    fun history(): List<LedgerItem> {
        val a = get("/v1/history").optJSONArray("items") ?: return emptyList()
        return List(a.length()) {
            val i = a.getJSONObject(it)
            LedgerItem(i.optInt("delta"), i.optString("kind"), i.optString("note"), i.optLong("created_at"))
        }
    }

    fun spin(): SpinResult {
        val o = postJson("/v1/earn/spin", JSONObject())
        o.optJSONObject("earn")?.let { earn.value = EarnState.from(it) }
        return SpinResult(o.optString("spin_id"), o.optInt("prize"), o.optString("link"), o.optInt("wait"))
    }

    fun claim(spinId: String, verified: Boolean): ClaimResult {
        val o = postJson("/v1/earn/claim", JSONObject().put("spin_id", spinId).put("verified", verified))
        o.optJSONObject("account")?.let { account.value = Account.from(it) }
        o.optJSONObject("earn")?.let { earn.value = EarnState.from(it) }
        return ClaimResult(o.optInt("credited"), o.optString("message"))
    }

    /** Tebus kupon (kod admin) ke akaun yang sedang log masuk. Pulang mesej kejayaan. */
    fun redeem(code: String): String {
        val o = postJson("/v1/redeem", JSONObject().put("code", code.trim().uppercase()))
        o.optJSONObject("account")?.let { account.value = Account.from(it) }
        return o.optString("message")
    }

    // ---------- produk hot ----------

    fun hotConfig(): HotConfig {
        http.newCall(Request.Builder().url("$BASE/v1/hot/keywords").get().build()).execute().use { r ->
            val o = JSONObject(r.body?.string().orEmpty())
            val a = o.optJSONArray("keywords")
            val c = o.optJSONArray("categories")
            return HotConfig(
                o.optBoolean("on"),
                if (a == null) emptyList() else List(a.length()) { a.optString(it) },
                o.optBoolean("rank_on"),
                if (c == null) emptyList() else List(c.length()) {
                    c.getJSONObject(it).let { j -> HotCat(j.optString("label"), j.optString("value"), j.optString("parent")) }
                }
            )
        }
    }

    private fun hotProducts(o: JSONObject): List<HotProduct> {
        val a = o.optJSONArray("products") ?: return emptyList()
        fun d(j: JSONObject, k: String): Double? = if (j.isNull(k) || !j.has(k)) null else j.optDouble(k).takeIf { !it.isNaN() }
        return List(a.length()) {
            val p = a.getJSONObject(it)
            HotProduct(
                p.optString("id"), p.optString("name"), d(p, "price"), d(p, "orig"),
                if (p.isNull("off")) "" else p.optString("off"), p.optLong("sold"), d(p, "rating"),
                p.optLong("reviews"), p.optString("img"), p.optString("url"), p.optString("seller"),
                p.optLong("total_sold"), d(p, "commission"), d(p, "growth"), p.optString("category")
            )
        }
    }

    fun hotSearch(q: String, cursor: String = ""): HotResult {
        val o = postJson("/v1/hot/search", JSONObject().put("q", q).put("cursor", cursor))
        return HotResult(hotProducts(o), o.optString("next_cursor"), o.optLong("at"), o.optBoolean("cached"))
    }

    fun hotRank(category: String, period: String, page: Int): HotRank {
        val o = postJson("/v1/hot/rank", JSONObject().put("category", category).put("period", period).put("page", page))
        return HotRank(hotProducts(o), o.optBoolean("has_more"), o.optString("date"), o.optLong("at"))
    }

    // ---------- pakej & bayaran ----------

    fun packages(): Pair<List<Package>, PayMethods> {
        http.newCall(Request.Builder().url("$BASE/v1/packages").get().build()).execute().use { r ->
            val o = JSONObject(r.body?.string().orEmpty())
            val a = o.optJSONArray("packages")
            val m = o.optJSONObject("methods") ?: JSONObject()
            return (if (a == null) emptyList() else List(a.length()) { Package.from(a.getJSONObject(it)) }) to
                PayMethods(m.optBoolean("toyyib"), m.optBoolean("tng"), m.optBoolean("sandbox"))
        }
    }

    fun createOrder(pkgId: Int, method: String): OrderStart {
        val o = postJson("/v1/pay/create", JSONObject().put("pkg_id", pkgId).put("method", method))
        return OrderStart(o.optString("order_id"), o.optString("method"), o.optInt("amount"), o.optString("pay_url"), o.optString("qr_url"))
    }

    fun submitProof(orderId: String, ref: String, image: String?) {
        postJson("/v1/pay/proof", JSONObject().put("order_id", orderId).put("ref", ref).put("image", image ?: ""))
    }

    fun orders(): List<Order> {
        val a = get("/v1/pay/orders").optJSONArray("orders") ?: return emptyList()
        return List(a.length()) { Order.from(a.getJSONObject(it)) }
    }

    /** Semak status pesanan (server sahkan terus dengan ToyyibPay). */
    fun orderStatus(id: String): String {
        val o = get("/v1/pay/status/$id")
        o.optJSONObject("account")?.let { account.value = Account.from(it) }
        return o.optString("status")
    }

    /** Muat turun bait dengan header admin (cth gambar resit). */
    fun adminBytes(path: String): ByteArray =
        http.newCall(Request.Builder().url(BASE + "/v1/admin" + path).header("x-admin", adminPw).get().build()).execute().use { r ->
            if (!r.isSuccessful) throw ApiException(r.code, "HTTP ${r.code}")
            r.body?.bytes() ?: ByteArray(0)
        }

    /** Tetapan awam: hubungan admin + mesej siaran (tidak perlu log masuk). */
    fun loadConfig(): AppConfig {
        http.newCall(Request.Builder().url("$BASE/v1/config").get().build()).execute().use { r ->
            val o = JSONObject(r.body?.string().orEmpty())
            val b = o.optJSONObject("broadcast")
            val c = AppConfig(
                o.optString("telegram"), o.optString("whatsapp"),
                b?.let { Broadcast(it.optString("id"), it.optString("title"), it.optString("text"), it.optString("btn_label"), it.optString("btn_link")) }
            )
            config.value = c
            return c
        }
    }

    fun refreshQuietly() {
        Thread { runCatching { me() } }.start()
    }

    /** Hubungan admin (boleh dipanggil sebelum log masuk). */
    fun contact(): Pair<String, String> = loadConfig().let { it.telegram to it.whatsapp }

    // ---------- admin ----------

    /** Kata laluan admin untuk sesi ini sahaja (tidak disimpan). */
    @Volatile
    var adminPw: String = ""
    val adminUnlocked = MutableStateFlow(false)

    private fun adminReq(path: String) = Request.Builder().url(BASE + "/v1/admin" + path).header("x-admin", adminPw)

    private fun adminCall(req: Request): JSONObject = http.newCall(req).execute().use { r ->
        val body = r.body?.string().orEmpty()
        val o = try {
            JSONObject(body)
        } catch (e: Exception) {
            JSONObject().put("ok", false).put("error", body.take(200))
        }
        if (!r.isSuccessful || !o.optBoolean("ok", true)) {
            if (r.code == 401) adminUnlocked.value = false
            throw ApiException(r.code, o.optString("error").ifBlank { "HTTP ${r.code}" })
        }
        o
    }

    fun adminLogin(pw: String) {
        adminPw = pw
        adminCall(adminReq("/login").get().build())
        adminUnlocked.value = true
    }

    fun adminLock() {
        adminPw = ""
        adminUnlocked.value = false
    }

    fun adminGet(path: String) = adminCall(adminReq(path).get().build())
    fun adminPost(path: String, body: JSONObject) =
        adminCall(adminReq(path).post(body.toString().toRequestBody(JSON)).build())
    fun adminDelete(path: String) = adminCall(adminReq(path).delete().build())
}
