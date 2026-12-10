package my.studiojana.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

/** Kategori dan prompt yang disimpan kekal dalam app. */
object Saved {
    private lateinit var sp: SharedPreferences

    private val _categories = MutableStateFlow<List<String>>(emptyList())
    val categories: StateFlow<List<String>> = _categories.asStateFlow()

    private val _prompts = MutableStateFlow<List<String>>(emptyList())
    val prompts: StateFlow<List<String>> = _prompts.asStateFlow()

    /** Prompt yang disimpan ikut kategori: kategori -> senarai prompt (terbaru di atas). */
    private val _catPrompts = MutableStateFlow<Map<String, List<String>>>(emptyMap())
    val catPrompts: StateFlow<Map<String, List<String>>> = _catPrompts.asStateFlow()

    fun init(ctx: Context) {
        sp = ctx.getSharedPreferences("saved", Context.MODE_PRIVATE)
        _categories.value = read("categories")
        _prompts.value = read("prompts")
        _catPrompts.value = readCatPrompts()
    }

    private fun readCatPrompts(): Map<String, List<String>> = try {
        val o = JSONObject(sp.getString("catPrompts", "{}") ?: "{}")
        o.keys().asSequence().associateWith { k ->
            val a = o.getJSONArray(k)
            List(a.length()) { a.getString(it) }
        }
    } catch (e: Exception) {
        emptyMap()
    }

    private fun writeCatPrompts() {
        val o = JSONObject()
        _catPrompts.value.forEach { (k, v) -> o.put(k, JSONArray(v)) }
        sp.edit().putString("catPrompts", o.toString()).apply()
    }

    fun promptsFor(category: String): List<String> = _catPrompts.value[category] ?: emptyList()

    /**
     * Simpan prompt ke dalam kategori (terbaru di atas, maksimum 50 setiap kategori).
     * Pulangkan false kalau kategori kosong, prompt terlalu pendek atau sudah ada.
     */
    fun saveCatPrompt(category: String, p: String): Boolean {
        val t = p.trim()
        if (category.isBlank() || t.length < 3) return false
        val old = promptsFor(category)
        if (t in old) return false
        _catPrompts.value = _catPrompts.value + (category to (listOf(t) + old).take(50))
        writeCatPrompts()
        return true
    }

    fun removeCatPrompt(category: String, p: String) {
        val left = promptsFor(category).filter { it != p }
        _catPrompts.value = if (left.isEmpty()) _catPrompts.value - category else _catPrompts.value + (category to left)
        writeCatPrompts()
    }

    private fun read(k: String): List<String> = try {
        val a = JSONArray(sp.getString(k, "[]"))
        List(a.length()) { a.getString(it) }
    } catch (e: Exception) {
        emptyList()
    }

    private fun write(k: String, list: List<String>) {
        sp.edit().putString(k, JSONArray(list).toString()).apply()
    }

    /** Pulangkan false kalau nama kosong atau sudah wujud. */
    fun addCategory(name: String): Boolean {
        val n = name.trim()
        if (n.isEmpty() || _categories.value.any { it.equals(n, ignoreCase = true) }) return false
        _categories.value = _categories.value + n
        write("categories", _categories.value)
        return true
    }

    fun removeCategory(name: String) {
        _categories.value = _categories.value.filter { it != name }
        write("categories", _categories.value)
        if (lastCategory == name) lastCategory = ""
    }

    /** Simpan prompt (terbaru di atas, tanpa pendua, maksimum 100). */
    fun savePrompt(p: String) {
        val t = p.trim()
        if (t.length < 3) return
        _prompts.value = (listOf(t) + _prompts.value.filter { it != t }).take(100)
        write("prompts", _prompts.value)
    }

    fun removePrompt(p: String) {
        _prompts.value = _prompts.value.filter { it != p }
        write("prompts", _prompts.value)
    }

    var lastCategory: String
        get() = sp.getString("lastCategory", "") ?: ""
        set(v) = sp.edit().putString("lastCategory", v).apply()

    /** Draf prompt video — auto simpan setiap kali ditaip, jadi tak hilang bila app ditutup. */
    var draftVideoPrompt: String
        get() = sp.getString("draftVideoPrompt", "") ?: ""
        set(v) = sp.edit().putString("draftVideoPrompt", v).apply()
}
