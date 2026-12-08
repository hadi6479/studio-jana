package my.studiojana.net

import my.studiojana.data.Prefs
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

class ApiException(val code: Int, message: String) : Exception(message)

/**
 * API KZMart (Omni 1.2 video).
 * Semua panggilan guna header X-API-Key (disahkan oleh admin KZMart).
 * Email + kata laluan (JWT) hanya sandaran pilihan.
 */
object KzApi {
    const val BASE = "https://kzmart.my.id"
    private val JSON = "application/json".toMediaType()

    val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(180, TimeUnit.SECONDS)
        .writeTimeout(180, TimeUnit.SECONDS)
        .build()

    private fun errMsg(r: Response): String {
        val body = r.body?.string().orEmpty()
        val detail = try {
            JSONObject(body).opt("detail")?.toString()
        } catch (e: Exception) {
            null
        }
        val text = detail ?: body.take(200).ifBlank { "HTTP ${r.code}" }
        return when (r.code) {
            401 -> "Tak sah (401): $text"
            402 -> "Baki kredit tak cukup: $text"
            else -> text
        }
    }

    /** Login dan simpan token. Nama medan login diandaikan email + password. */
    fun login(): String {
        val email = Prefs.kzEmail
        val pw = Prefs.kzPassword
        if (email.isBlank() || pw.isBlank()) {
            throw ApiException(0, "Isi email & kata laluan KZMart dalam Tetapan")
        }
        val body = JSONObject()
            .put("email", email)
            .put("username", email)
            .put("password", pw)
            .toString().toRequestBody(JSON)
        val req = Request.Builder().url("$BASE/api/auth/login").post(body).build()
        http.newCall(req).execute().use { r ->
            if (!r.isSuccessful) throw ApiException(r.code, "Login gagal: " + errMsg(r))
            val token = JSONObject(r.body?.string().orEmpty()).optString("token")
            if (token.isBlank()) throw ApiException(r.code, "Login berjaya tapi tiada token")
            Prefs.kzToken = token
            return token
        }
    }

    /**
     * Guna API key (X-API-Key) untuk semua panggilan. Kalau ditolak (401/403) dan
     * email + kata laluan diisi dalam Tetapan, cuba sekali lagi dengan JWT.
     */
    private fun <T> authed(block: (Pair<String, String>) -> T): T {
        val key = Prefs.kzApiKey
        if (key.isBlank()) throw ApiException(0, "Isi API key KZMart dalam Tetapan")
        try {
            return block("X-API-Key" to key)
        } catch (e: ApiException) {
            val canLogin = Prefs.kzEmail.isNotBlank() && Prefs.kzPassword.isNotBlank()
            if ((e.code == 401 || e.code == 403) && canLogin) {
                val token = Prefs.kzToken.ifBlank { login() }
                return try {
                    block("Authorization" to "Bearer $token")
                } catch (e2: ApiException) {
                    if (e2.code == 401) block("Authorization" to "Bearer ${login()}") else throw e2
                }
            }
            throw e
        }
    }

    /** Mula job video. Pulangkan id job (contoh WGEN-...). */
    fun generate(mode: String, prompt: String, ratio: String, resolution: String, files: List<File>): String {
        val mb = MultipartBody.Builder().setType(MultipartBody.FORM)
            .addFormDataPart("mode", mode)
            .addFormDataPart("prompt", prompt)
            .addFormDataPart("ratio", ratio)
            .addFormDataPart("resolution", resolution)
        files.forEach { f ->
            mb.addFormDataPart("files", f.name, f.asRequestBody("image/jpeg".toMediaType()))
        }
        val body = mb.build()
        return authed { (h, v) ->
            val req = Request.Builder()
                .url("$BASE/api/generate")
                .header(h, v)
                .post(body)
                .build()
            http.newCall(req).execute().use { r ->
                if (!r.isSuccessful) throw ApiException(r.code, errMsg(r))
                JSONObject(r.body?.string().orEmpty()).getString("id")
            }
        }
    }

    fun status(id: String): JSONObject = authed { (h, v) ->
        val req = Request.Builder()
            .url("$BASE/api/generations/$id")
            .header(h, v)
            .get().build()
        http.newCall(req).execute().use { r ->
            if (!r.isSuccessful) throw ApiException(r.code, errMsg(r))
            JSONObject(r.body?.string().orEmpty())
        }
    }

    fun download(id: String, dest: File) = authed { (h, v) ->
        val req = Request.Builder()
            .url("$BASE/api/generations/$id/download")
            .header(h, v)
            .get().build()
        http.newCall(req).execute().use { r ->
            if (!r.isSuccessful) throw ApiException(r.code, errMsg(r))
            val tmp = File(dest.parentFile, dest.name + ".part")
            r.body!!.byteStream().use { input ->
                tmp.outputStream().use { out -> input.copyTo(out) }
            }
            if (!tmp.renameTo(dest)) {
                tmp.copyTo(dest, overwrite = true)
                tmp.delete()
            }
        }
    }

    /** Uji sambungan: senarai job terakhir. Pulangkan bilangan job. */
    fun test(): Int = authed { (h, v) ->
        val req = Request.Builder()
            .url("$BASE/api/generations")
            .header(h, v)
            .get().build()
        http.newCall(req).execute().use { r ->
            if (!r.isSuccessful) throw ApiException(r.code, errMsg(r))
            val s = r.body?.string().orEmpty().trim()
            when {
                s.startsWith("[") -> org.json.JSONArray(s).length()
                else -> JSONObject(s).optJSONArray("items")?.length() ?: 0
            }
        }
    }

    fun cancel(id: String) {
        try {
            authed { (h, v) ->
                val req = Request.Builder()
                    .url("$BASE/api/generations/$id/cancel")
                    .header(h, v)
                    .post(ByteArray(0).toRequestBody(null))
                    .build()
                http.newCall(req).execute().close()
            }
        } catch (e: Exception) {
            // abaikan
        }
    }
}
