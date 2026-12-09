package my.studiojana.hot

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Satu produk hot sale yang dikumpul dari halaman Product ranking TikTok Shop. */
data class HotProduct(
    val category: String,
    val subcategory: String,
    val name: String,
    val soldText: String,
    val sold: Long,
    val earn: String,
    val link: String,
    val image: String,
    val time: Long
) {
    fun toJson() = JSONObject()
        .put("category", category).put("subcategory", subcategory).put("name", name)
        .put("soldText", soldText).put("sold", sold).put("earn", earn)
        .put("link", link).put("image", image).put("time", time)

    companion object {
        fun from(o: JSONObject) = HotProduct(
            o.optString("category"), o.optString("subcategory"), o.optString("name"),
            o.optString("soldText"), o.optLong("sold"), o.optString("earn"),
            o.optString("link"), o.optString("image"), o.optLong("time")
        )

        /** "1.0K sold past 7 days" -> 1000, "481 terjual" -> 481 */
        fun parseSold(s: String): Long {
            val m = Regex("""([\d.,]+)\s*(K|k|M|m|J|j|rb|ribu)?""").find(s) ?: return 0
            val num = m.groupValues[1].replace(",", ".").let {
                // "1.234" (pemisah ribu) vs "1.2" (perpuluhan)
                if (it.count { c -> c == '.' } > 1) it.replace(".", "") else it
            }.toDoubleOrNull() ?: return 0
            val mult = when (m.groupValues[2].lowercase()) {
                "k", "rb", "ribu" -> 1_000.0
                "m", "j" -> 1_000_000.0
                else -> 1.0
            }
            return (num * mult).toLong()
        }
    }
}

/** Simpanan kekal hasil kumpulan + status larian semasa. */
object HotStore {
    private lateinit var dir: File
    private val file get() = File(dir, "hot.json")

    /** Folder gambar produk. */
    val imageDir: File get() = File(dir, "img").apply { mkdirs() }

    /** Fail dump struktur skrin TikTok (untuk dihantar kepada Claude bila ada masalah). */
    val dumpFile: File get() = File(dir, "dump.txt")

    private val _items = MutableStateFlow<List<HotProduct>>(emptyList())
    val items: StateFlow<List<HotProduct>> = _items.asStateFlow()

    /** Teks status untuk paparan dalam app dan butang terapung. */
    val status = MutableStateFlow("")

    /** True bila pengguna tekan Start dalam app — butang terapung akan muncul dalam TikTok. */
    val armed = MutableStateFlow(false)

    /** True semasa sedang mengumpul. */
    val running = MutableStateFlow(false)

    /** Pautan terakhir yang ditangkap oleh LinkCatcherActivity. */
    val lastLink = MutableStateFlow<Pair<String, Long>?>(null)

    fun init(ctx: Context) {
        dir = File(ctx.filesDir, "hot").apply { mkdirs() }
        _items.value = try {
            val a = JSONArray(file.readText())
            List(a.length()) { HotProduct.from(a.getJSONObject(it)) }
        } catch (e: Exception) {
            emptyList()
        }
    }

    /** Ganti produk untuk kategori yang dikumpul semula, kekalkan kategori lain. */
    @Synchronized
    fun replaceCategory(category: String, list: List<HotProduct>) {
        val old = _items.value.filter { it.category == category }
        val keep = list.map { it.image }.toSet()
        old.forEach { if (it.image !in keep) File(it.image).delete() }
        _items.value = _items.value.filter { it.category != category } + list
        save()
    }

    @Synchronized
    fun clearAll() {
        _items.value = emptyList()
        imageDir.listFiles()?.forEach { it.delete() }
        save()
    }

    private fun save() {
        val a = JSONArray()
        _items.value.forEach { a.put(it.toJson()) }
        file.writeText(a.toString())
    }

    /** Log langkah pengumpulan (dihantar kepada Claude bila ada masalah). */
    @Synchronized
    fun log(msg: String) {
        try {
            val t = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.US).format(java.util.Date())
            logFile.appendText("$t $msg\n")
        } catch (_: Exception) {
        }
    }

    val logFile: File get() = File(dir, "log.txt")

    fun clearLog() {
        logFile.delete()
    }

    /** Kata kunci tab kategori Rumah & dapur (English + Melayu). */
    val homeKeywords = listOf(
        "furniture", "perabot",
        "home supplies", "bekalan rumah", "keperluan rumah",
        "kitchen", "dapur",
        "home improvement", "penambahbaikan rumah", "pengubahsuaian",
        "household appliance", "home appliance", "perkakas rumah", "peralatan rumah",
        "textile", "tekstil", "soft furnishing",
        "tools & hardware", "perkakasan"
    )

    fun isHomeTab(text: String): Boolean {
        val t = text.lowercase()
        return homeKeywords.any { t.contains(it) }
    }
}
