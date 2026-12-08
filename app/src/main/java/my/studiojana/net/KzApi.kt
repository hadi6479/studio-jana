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
 * - Generate guna header X-API-Key.
 * - Status / download / cancel perlukan JWT dari /api/auth/login.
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

    /** Jalankan dengan JWT; kalau tamat tempoh (401), login semula sekali. */
    private fun <T> authed(block: (String) -> T): T {
        val token = Prefs.kzToken.ifBlank { login() }
        return try {
            block(token)
        } catch (e: ApiException) {
            if (e.code == 401) block(login()) else throw e
        }
    }

    /** Mula job video. Pulangkan id job (contoh WGEN-...). */
    fun generate(mode: String, prompt: String, ratio: String, resolution: String, files: List<File>): String {
        val key = Prefs.kzApiKey
        if (key.isBlank()) throw ApiException(0, "Isi API key KZMart dalam Tetapan")
        val mb = MultipartBody.Builder().setType(MultipartBody.FORM)
            .addFormDataPart("mode", mode)
            .addFormDataPart("prompt", prompt)
            .addFormDataPart("ratio", ratio)
            .addFormDataPart("resolution", resolution)
        files.forEach { f ->
            mb.addFormDataPart("files", f.name, f.asRequestBody("image/jpeg".toMediaType()))
        }
        val req = Request.Builder()
            .url("$BASE/api/generate")
            .header("X-API-Key", key)
            .post(mb.build())
            .build()
        http.newCall(req).execute().use { r ->
            if (!r.isSuccessful) throw ApiException(r.code, errMsg(r))
            return JSONObject(r.body?.string().orEmpty()).getString("id")
        }
    }

    fun status(id: String): JSONObject = authed { token ->
        val req = Request.Builder()
            .url("$BASE/api/generations/$id")
            .header("Authorization", "Bearer $token")
            .get().build()
        http.newCall(req).execute().use { r ->
            if (!r.isSuccessful) throw ApiException(r.code, errMsg(r))
            JSONObject(r.body?.string().orEmpty())
        }
    }

    fun download(id: String, dest: File) = authed { token ->
        val req = Request.Builder()
            .url("$BASE/api/generations/$id/download")
            .header("Authorization", "Bearer $token")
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

    fun cancel(id: String) {
        try {
            authed { token ->
                val req = Request.Builder()
                    .url("$BASE/api/generations/$id/cancel")
                    .header("Authorization", "Bearer $token")
                    .post(ByteArray(0).toRequestBody(null))
                    .build()
                http.newCall(req).execute().close()
            }
        } catch (e: Exception) {
            // abaikan
        }
    }
}
