package my.studiojana.data

import android.content.Context
import android.content.SharedPreferences

/** Tetapan: API key KZMart, login KZMart, dan Gemini API key. */
object Prefs {
    private lateinit var sp: SharedPreferences

    fun init(ctx: Context) {
        sp = ctx.getSharedPreferences("settings", Context.MODE_PRIVATE)
    }

    private fun get(k: String, def: String = ""): String = sp.getString(k, def) ?: def
    private fun set(k: String, v: String) = sp.edit().putString(k, v.trim()).apply()

    var kzApiKey: String
        get() = get("kzApiKey")
        set(v) = set("kzApiKey", v)

    var kzEmail: String
        get() = get("kzEmail")
        set(v) = set("kzEmail", v)

    var kzPassword: String
        get() = get("kzPassword")
        set(v) = set("kzPassword", v)

    var kzToken: String
        get() = get("kzToken")
        set(v) = set("kzToken", v)

    var geminiKey: String
        get() = get("geminiKey")
        set(v) = set("geminiKey", v)

    /** Model untuk Auto Prompt (free tier Gemini). */
    var promptModel: String
        get() = get("promptModel", "gemini-2.5-flash-lite")
        set(v) = set("promptModel", v)

    /** Model untuk jana gambar (Nano Banana). Perlu paid tier. */
    var imageModel: String
        get() = get("imageModel", "gemini-2.5-flash-image")
        set(v) = set("imageModel", v)
}
