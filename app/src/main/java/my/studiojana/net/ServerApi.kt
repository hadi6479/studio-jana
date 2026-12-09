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
) {
    companion object {
        fun from(o: JSONObject): Account {
            val c = o.optJSONObject("costs") ?: JSONObject()
            val k = o.optJSONObject("contact") ?: JSONObject()
            return Account(
                o.optString("code"), o.optString("kind"), o.optInt("coins"), o.optLong("expires_at"),
                o.optInt("daily_limit"), o.optInt("used_today"), o.optBoolean("active"), o.optString("reason"),
                c.optInt("omni", 1), c.optInt("veo", 1), c.optInt("image", 1),
                k.optString("telegram"), k.optString("whatsapp")
            )
        }
    }
}

/** Mesej "pakej tamat / koin habis" untuk dipaparkan dengan butang Telegram & WhatsApp. */
data class Blocked(val message: String, val telegram: String, val whatsapp: String)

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
            401 -> if (o.optString("reason") == "unauthorized") signOut()
            402, 429 -> {
                val k = o.optJSONObject("contact") ?: JSONObject()
                blocked.value = Blocked(
                    msg,
                    k.optString("telegram").ifBlank { account.value?.telegram.orEmpty() },
                    k.optString("whatsapp").ifBlank { account.value?.whatsapp.orEmpty() }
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

    /** Aktifkan app dengan kod. */
    fun activate(code: String): Account {
        val body = JSONObject().put("code", code.trim().uppercase()).put("device", deviceId)
        val req = Request.Builder().url("$BASE/v1/activate").post(body.toString().toRequestBody(JSON)).build()
        http.newCall(req).execute().use { r ->
            val o = parse(r)
            Vault.put("srv_token", o.optString("token"))
            val a = Account.from(o)
            account.value = a
            activated.value = true
            return a
        }
    }

    /** Muat semula status langganan. */
    fun me(): Account {
        val a = Account.from(get("/v1/me"))
        account.value = a
        return a
    }

    fun refreshQuietly() {
        Thread { runCatching { me() } }.start()
    }

    /** Hubungan admin (boleh dipanggil sebelum aktivasi). */
    fun contact(): Pair<String, String> {
        http.newCall(Request.Builder().url("$BASE/v1/contact").get().build()).execute().use { r ->
            val o = JSONObject(r.body?.string().orEmpty())
            return o.optString("telegram") to o.optString("whatsapp")
        }
    }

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
