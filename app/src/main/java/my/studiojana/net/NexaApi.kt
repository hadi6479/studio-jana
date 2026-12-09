package my.studiojana.net

import android.util.Base64
import my.studiojana.data.Prefs
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * API Nexabot (nexabot.id) — header x-api-key: nxb_…
 *  - Video Omni Flash 1.2: POST /api/v1/api  {model:"omni_flash", mode, prompt, ratio, resolution, media[]}
 *    status GET /api/v1/jobs/:id, muat turun GET /api/v1/jobs/:id/download
 *  - Video Veo 3.1:        POST /api/v1/veo  {mode:"t2v"|"i2v", prompt, ratio, media[1–3]} (i2v sentiasa 8 saat)
 *    status GET /api/v1/veo/jobs/:id, muat turun GET /api/v1/veo/jobs/:id/download
 *  - Gambar Nano Banana Pro 2.1: POST /api/v1/image {prompt, images[0–10], aspect} — segerak, pulang image.url
 *  - Baki kredit: GET /api/v1/api/credit
 * Gambar dihantar sebagai data URI base64.
 */
object NexaApi {
    const val BASE = "https://nexabot.id"
    private val JSON = "application/json".toMediaType()

    private val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(300, TimeUnit.SECONDS) // jana gambar segerak sehingga ~60s
        .writeTimeout(180, TimeUnit.SECONDS)
        .build()

    private fun key(): String =
        Prefs.nxApiKey.ifBlank { throw ApiException(0, "Isi API key Nexabot dalam Tetapan") }

    private fun errMsg(r: Response, body: String): String {
        val e = try {
            JSONObject(body).optString("error").takeIf { it.isNotBlank() }
        } catch (_: Exception) {
            null
        } ?: body.take(200).ifBlank { "HTTP ${r.code}" }
        return when (r.code) {
            401 -> "API key Nexabot tak sah"
            402 -> "Kredit Nexabot tak cukup — top up dulu"
            429 -> "Nexabot sibuk / had kadar: $e"
            else -> "Nexabot: $e"
        }
    }

    private fun call(req: Request): JSONObject {
        http.newCall(req).execute().use { r ->
            val body = r.body?.string().orEmpty()
            if (!r.isSuccessful) throw ApiException(r.code, errMsg(r, body))
            val o = try {
                JSONObject(body)
            } catch (e: Exception) {
                throw ApiException(r.code, "Jawapan Nexabot tak dijangka: ${body.take(120)}")
            }
            if (!o.optBoolean("ok", true)) throw ApiException(r.code, "Nexabot: " + o.optString("error"))
            return o
        }
    }

    private fun post(path: String, body: JSONObject): JSONObject = call(
        Request.Builder().url(BASE + path)
            .header("x-api-key", key())
            .post(body.toString().toRequestBody(JSON))
            .build()
    )

    private fun get(path: String): JSONObject = call(
        Request.Builder().url(BASE + path).header("x-api-key", key()).get().build()
    )

    private fun dataUri(f: File): String {
        val mime = when (f.extension.lowercase()) {
            "png" -> "image/png"
            "webp" -> "image/webp"
            else -> "image/jpeg"
        }
        return "data:$mime;base64," + Base64.encodeToString(f.readBytes(), Base64.NO_WRAP)
    }

    private fun media(files: List<File>, max: Int) = JSONArray().apply {
        files.take(max).forEach { put(dataUri(it)) }
    }

    /** "9:16" -> 2, selain itu 1 (16:9). */
    private fun ratioNum(ratio: String) = if (ratio == "9:16") 2 else 1

    /**
     * Mula video. model = "omni" atau "veo". mode app: "sfv" (1 gambar) atau "i2v" (gabung gambar).
     * Pulangkan job id.
     */
    fun generateVideo(model: String, mode: String, prompt: String, ratio: String, resolution: String, files: List<File>): String {
        val o = if (model == "veo") {
            val b = JSONObject()
                .put("mode", if (files.isEmpty()) "t2v" else "i2v")
                .put("prompt", prompt.take(1500))
                .put("ratio", ratioNum(ratio))
            if (files.isNotEmpty()) b.put("media", media(files, 3))
            post("/api/v1/veo", b)
        } else {
            val nxMode = when {
                files.isEmpty() -> "t2v"
                mode == "sfv" -> "sfv"
                else -> "i2v"
            }
            val b = JSONObject()
                .put("model", "omni_flash")
                .put("mode", nxMode)
                .put("prompt", prompt)
                .put("ratio", ratioNum(ratio))
                .put("resolution", if (resolution == "1080") 1080 else 720)
            if (files.isNotEmpty()) b.put("media", media(files, if (nxMode == "sfv") 1 else 5))
            post("/api/v1/api", b)
        }
        return o.optString("job_id").ifBlank { throw ApiException(0, "Nexabot tak pulangkan job_id") }
    }

    private fun jobPath(model: String, id: String) =
        if (model == "veo") "/api/v1/veo/jobs/$id" else "/api/v1/jobs/$id"

    /** Pulangkan objek job: status (queued|processing|done|failed), progress, error. */
    fun status(model: String, id: String): JSONObject {
        val o = get(jobPath(model, id))
        return o.optJSONObject("job") ?: o
    }

    fun download(model: String, id: String, dest: File) {
        val req = Request.Builder().url(BASE + jobPath(model, id) + "/download")
            .header("x-api-key", key()).get().build()
        http.newCall(req).execute().use { r ->
            if (!r.isSuccessful) throw ApiException(r.code, errMsg(r, r.body?.string().orEmpty()))
            val type = r.header("Content-Type").orEmpty()
            if (type.contains("json")) {
                // sesetengah server pulangkan URL dan bukan fail
                val o = JSONObject(r.body?.string().orEmpty())
                val url = o.optString("url").ifBlank { o.optJSONObject("job")?.optString("url").orEmpty() }
                if (url.isBlank()) throw ApiException(r.code, "Nexabot: fail belum sedia")
                fetch(url, dest)
                return
            }
            save(r, dest)
        }
    }

    private fun fetch(url: String, dest: File) {
        val full = if (url.startsWith("http")) url else BASE + url
        val b = Request.Builder().url(full)
        if (full.startsWith(BASE)) b.header("x-api-key", key())
        http.newCall(b.get().build()).execute().use { r ->
            if (!r.isSuccessful) throw ApiException(r.code, "Muat turun gagal (HTTP ${r.code})")
            save(r, dest)
        }
    }

    private fun save(r: Response, dest: File) {
        val tmp = File(dest.parentFile, dest.name + ".part")
        r.body!!.byteStream().use { input -> tmp.outputStream().use { out -> input.copyTo(out) } }
        if (!tmp.renameTo(dest)) {
            tmp.copyTo(dest, overwrite = true)
            tmp.delete()
        }
    }

    /** Aspek yang diterima Nano Banana Pro. */
    val IMAGE_ASPECTS = listOf("1:1", "9:16", "16:9", "4:5", "5:4", "3:2", "2:3", "auto")

    /** Jana satu gambar (segerak ~30–60s). Pulangkan (bytes, mime). */
    fun generateImage(prompt: String, images: List<File>, aspect: String): Pair<ByteArray, String> {
        val a = when (aspect) {
            in IMAGE_ASPECTS -> aspect
            "3:4" -> "4:5"
            "4:3" -> "5:4"
            else -> "auto"
        }
        val b = JSONObject().put("prompt", prompt.take(4000)).put("aspect", a)
        if (images.isNotEmpty()) b.put("images", media(images, 10))
        val o = post("/api/v1/image", b)
        val url = o.optJSONObject("image")?.optString("url").orEmpty()
        if (url.isBlank()) throw ApiException(0, "Nexabot tak pulangkan URL gambar")
        val req = Request.Builder().url(url).get().build()
        http.newCall(req).execute().use { r ->
            if (!r.isSuccessful) throw ApiException(r.code, "Muat turun gambar gagal (HTTP ${r.code})")
            val mime = r.header("Content-Type") ?: if (url.endsWith(".png")) "image/png" else "image/jpeg"
            return r.body!!.bytes() to mime
        }
    }

    /** Baki kredit. */
    fun credit(): Double = get("/api/v1/api/credit").optDouble("credit", 0.0)
}
