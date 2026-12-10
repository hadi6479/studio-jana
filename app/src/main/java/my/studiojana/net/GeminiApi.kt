package my.studiojana.net

import android.util.Base64
import my.studiojana.data.Prefs
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Gemini API: Auto Prompt (free tier) dan jana gambar (Nano Banana). */
object GeminiApi {
    private val JSON = "application/json".toMediaType()

    /** Melalui server Studio Jana — key Gemini hanya di server. */
    private fun call(@Suppress("UNUSED_PARAMETER") model: String, body: JSONObject): JSONObject {
        val req = with(ServerApi) {
            Request.Builder().url(ServerApi.BASE + "/v1/gemini").user()
        }.post(body.toString().toRequestBody(JSON)).build()
        ServerApi.http.newCall(req).execute().use { r ->
            val s = r.body?.string().orEmpty()
            if (!r.isSuccessful) {
                val o = try { JSONObject(s) } catch (e: Exception) { JSONObject() }
                if (o.has("ok")) ServerApi.check(r, o) // ralat dari server (aktivasi/pakej)
                val msg = try {
                    o.getJSONObject("error").getString("message")
                } catch (e: Exception) {
                    s.take(200)
                }
                throw ApiException(r.code, "Gemini (${r.code}): $msg")
            }
            return JSONObject(s)
        }
    }

    private fun imagePart(f: File): JSONObject = JSONObject().put(
        "inlineData",
        JSONObject()
            .put("mimeType", "image/jpeg")
            .put("data", Base64.encodeToString(f.readBytes(), Base64.NO_WRAP))
    )

    private fun parts(res: JSONObject): JSONArray? =
        res.optJSONArray("candidates")?.optJSONObject(0)
            ?.optJSONObject("content")?.optJSONArray("parts")

    private fun textOf(res: JSONObject): String {
        val p = parts(res) ?: return ""
        val sb = StringBuilder()
        for (i in 0 until p.length()) sb.append(p.optJSONObject(i)?.optString("text").orEmpty())
        return sb.toString()
    }

    private fun request(parts: JSONArray, genConfig: JSONObject? = null): JSONObject {
        val body = JSONObject().put(
            "contents",
            JSONArray().put(JSONObject().put("role", "user").put("parts", parts))
        )
        if (genConfig != null) body.put("generationConfig", genConfig)
        return body
    }

    /**
     * Auto Prompt.
     * Video: templat asas (Tetapan) + dialog promosi 15 saat dalam Bahasa Melayu yang ditulis AI.
     * Gambar: prompt penuh untuk model gambar.
     */
    /** Arahan gaya dialog untuk setiap pilihan. */
    private fun styleGuide(style: String): String = when (style) {
        "problem" ->
            "Gaya MASALAH-PENYELESAIAN dengan HOOK: ayat pertama mesti hook kuat 1-2 saat yang buat orang " +
                "berhenti scroll (soalan atau kenyataan mengejut). Kemudian sebut masalah biasa yang pembeli " +
                "hadapi, tunjuk produk ini sebagai penyelesaian dengan 2 kelebihan, dan akhiri dengan ajakan beli."
        "santai" ->
            "Gaya SANTAI / SOFT SELL: macam borak dengan kawan, mesra dan jujur, tidak memaksa. Kongsi kenapa " +
                "suka produk ini (2 kelebihan) dan akhiri dengan cadangan lembut untuk cuba."
        "cerita" ->
            "Gaya BERCERITA (storytelling): cerita pengalaman peribadi ringkas sebelum dan selepas guna produk " +
                "ini, ada sedikit emosi, sebut 2 kelebihan secara semula jadi dalam cerita, dan akhiri dengan " +
                "cadangan beli."
        else ->
            "Gaya HARD SELL: nada agresif, cakap laju dan sangat teruja. Terus tekan kelebihan produk " +
                "(2-3 perkara), wujudkan rasa segera (stok terhad / harga promo), dan akhiri dengan ajakan beli sekarang."
    }

    /** Nada suara dalam templat ikut gaya (hanya jika templat asal digunakan). */
    private fun toneFor(style: String): String = when (style) {
        "problem" -> "energetic voice, mimik muka yakin dan excited"
        "santai" -> "suara mesra dan santai, mimik muka senyum ikhlas"
        "cerita" -> "suara bercerita penuh perasaan, mimik muka ikhlas"
        else -> "agresive voice, fast talk, mimik muka excited"
    }

    private const val DEFAULT_TONE = "agresive voice, fast talk, mimik muka excited"

    fun autoPrompt(images: List<File>, forVideo: Boolean, idea: String, style: String = "hard"): String {
        val instr = if (forVideo) {
            "Anda penulis skrip video promosi TikTok Malaysia. Lihat gambar produk ini. " +
                "Tulis SATU dialog dalam Bahasa Melayu santai (gaya cakap orang Malaysia) yang " +
                "diucapkan oleh seorang wanita dalam masa 15 saat — lebih kurang 35 hingga 45 patah perkataan. " +
                "Sebut jenis produk berdasarkan gambar. " + styleGuide(style) + " " +
                "Tulis dialog sahaja: tiada tanda petik, tiada arahan babak, tiada emoji, tiada hashtag, " +
                "tiada label seperti 'Dialog:'."
        } else {
            "You write prompts for an AI image model that uses the reference image(s). Write ONE detailed prompt " +
                "for a new, high quality image based on them: scene, composition, lighting, style, mood. Keep " +
                "the main subject consistent. Under 80 words. Output only the prompt, no quotes, no explanations."
        }
        val p = JSONArray()
        images.take(3).forEach { p.put(imagePart(it)) }
        val text = if (idea.isNotBlank()) {
            if (forVideo) "$instr\nMaklumat tambahan daripada pengguna (ikut jika berkaitan, contoh harga/promo): $idea"
            else "$instr\nUser's idea (may be in Malay, follow it): $idea"
        } else instr
        p.put(JSONObject().put("text", text))
        val out = textOf(call(Prefs.promptModel, request(p))).trim()
            .trim('"', '\u201C', '\u201D', ' ', '\n')
        if (out.isBlank()) throw ApiException(0, "Auto Prompt tiada jawapan, cuba lagi")
        if (!forVideo) return out
        val template = Prefs.videoTemplate.trimEnd().let {
            if (it.contains(DEFAULT_TONE)) it.replace(DEFAULT_TONE, toneFor(style)) else it
        }
        return "$template \"$out\""
    }

    /** Satu segmen sari kata (saat, relatif kepada audio yang dihantar). */
    data class Segment(val start: Double, val end: Double, val text: String)

    /** Transkrip audio (m4a) kepada segmen sari kata pendek. */
    fun transcribe(audio: File, lang: String = "ikut bahasa yang dituturkan"): List<Segment> {
        val parts = JSONArray()
            .put(
                JSONObject().put(
                    "inlineData",
                    JSONObject().put("mimeType", "audio/mp4")
                        .put("data", Base64.encodeToString(audio.readBytes(), Base64.NO_WRAP))
                )
            )
            .put(
                JSONObject().put(
                    "text",
                    "Transkripsikan semua percakapan dalam audio ini untuk sari kata video ($lang). " +
                        "Pecahkan kepada segmen pendek (maksimum 6 perkataan setiap segmen) dengan masa yang tepat. " +
                        "Pulangkan JSON sahaja dalam bentuk: [{\"start\": saat, \"end\": saat, \"text\": \"...\"}]. " +
                        "Masa dalam saat (perpuluhan). Jangan tambah teks lain. Jika tiada percakapan, pulangkan []."
                )
            )
        val res = call("", request(parts, JSONObject().put("responseMimeType", "application/json").put("temperature", 0.1)))
        var t = textOf(res).trim()
        t = t.removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
        val arr = try { JSONArray(t) } catch (e: Exception) { JSONObject(t).optJSONArray("segments") ?: JSONArray() }
        return List(arr.length()) {
            val o = arr.getJSONObject(it)
            Segment(o.optDouble("start", 0.0), o.optDouble("end", 0.0), o.optString("text").trim())
        }.filter { it.text.isNotBlank() && it.end > it.start }
    }

    /** Jana satu gambar. Pulangkan (bytes, mimeType). */
    /**
     * Caption TikTok mesra SEO + hashtag, ikut gambar produk dan skrip video.
     * Contoh hasil: "Almari baju plastik 6 pintu… Tekan beg kuning! #almaribaju #rakbaju #tiktokshopmalaysia #fyp"
     */
    fun caption(images: List<File>, script: String, category: String): String {
        val instr = "Anda pakar SEO TikTok Shop Malaysia. Berdasarkan gambar produk" +
            (if (category.isNotBlank()) " (kategori/produk: $category)" else "") + " dan skrip video di bawah, " +
            "tulis SATU caption TikTok dalam Bahasa Melayu santai:\n" +
            "- 1 hingga 2 ayat pendek. Mulakan dengan nama/jenis produk menggunakan kata kunci yang orang Malaysia " +
            "taip semasa mencari (contoh: 'rak kasut murah', 'almari baju plastik'), sebut 1 manfaat utama, " +
            "dan akhiri dengan ajakan seperti 'Tekan beg kuning sekarang!'.\n" +
            "- Kemudian 6 hingga 8 hashtag dalam satu baris: 3 hingga 4 hashtag khusus produk (Melayu dan Inggeris, " +
            "tanpa jarak), dan selebihnya umum seperti #tiktokshopmalaysia #racuntiktok #fyp #promo.\n" +
            "- Jumlah bawah 300 aksara. Boleh guna 1 hingga 2 emoji. Tulis caption sahaja, tanpa label atau tanda petik.\n" +
            "Skrip video: " + script.substringAfterLast("she say:").take(600)
        val p = JSONArray()
        images.take(2).forEach { p.put(imagePart(it)) }
        p.put(JSONObject().put("text", instr))
        val out = textOf(call(Prefs.promptModel, request(p))).trim().trim('"', '\u201C', '\u201D', ' ', '\n')
        if (out.isBlank()) throw ApiException(0, "Caption tiada jawapan, cuba lagi")
        return out.take(2000)
    }

    fun generateImage(prompt: String, images: List<File>, ratio: String): Pair<ByteArray, String> {
        val p = JSONArray()
        images.take(3).forEach { p.put(imagePart(it)) }
        p.put(JSONObject().put("text", prompt))
        val cfg = JSONObject()
            .put("responseModalities", JSONArray().put("TEXT").put("IMAGE"))
            .put("imageConfig", JSONObject().put("aspectRatio", ratio))
        val res = call(Prefs.imageModel, request(p, cfg))
        val arr = parts(res)
        if (arr != null) {
            for (i in 0 until arr.length()) {
                val part = arr.optJSONObject(i) ?: continue
                val data = part.optJSONObject("inlineData") ?: part.optJSONObject("inline_data") ?: continue
                val b64 = data.optString("data")
                if (b64.isNotBlank()) {
                    val mime = data.optString("mimeType", data.optString("mime_type", "image/png"))
                    return Base64.decode(b64, Base64.DEFAULT) to mime
                }
            }
        }
        val reason = res.optJSONArray("candidates")?.optJSONObject(0)?.optString("finishReason").orEmpty()
        throw ApiException(0, "Tiada gambar dipulangkan. ${textOf(res).take(120)} $reason".trim())
    }
}
