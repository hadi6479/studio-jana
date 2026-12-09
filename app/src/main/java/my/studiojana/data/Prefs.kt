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
        get() = get("promptModel", DEFAULT_PROMPT_MODEL).let {
            // model lama sudah ditutup Google
            if (it == "gemini-2.5-flash-lite") DEFAULT_PROMPT_MODEL else it
        }
        set(v) = set("promptModel", v)

    const val DEFAULT_PROMPT_MODEL = "gemini-3.1-flash-lite"

    const val DEFAULT_VIDEO_TEMPLATE =
        "static camera tapi ada pergerakan sedikit seperti manusia merakam, dont change referance product, " +
            "no change product referance, camera to product, dont change referance, she static stay, " +
            "tiada bag kuning, tiada text, tiada penambahan object, babak fukus pada product di saat ke 6, " +
            "tiada perubahan referance, agresive voice, fast talk, mimik muka excited, she say:"

    /** Buang watermark automatik selepas muat turun (0 = tutup). Peratus potongan bucu kanan bawah. */
    var watermarkCrop: Int
        get() = sp.getInt("watermarkCrop", 8)
        set(v) = sp.edit().putInt("watermarkCrop", v).apply()

    /** Mod watermark: sticker (tutup logo dengan sticker), crop, both, none */
    var wmMode: String
        get() = get("wmMode", "sticker")
        set(v) = set("wmMode", v)

    var stickerText: String
        get() = get("stickerText", "PROMO")
        set(v) = set("stickerText", v)

    /** Kedudukan sticker: br, bl, tr, tl */
    var stickerPos: String
        get() = get("stickerPos", "br")
        set(v) = set("stickerPos", v)

    /** Bentuk sticker: round (bulat bergerigi) atau box (kotak) */
    var stickerShape: String
        get() = get("stickerShape", "round")
        set(v) = set("stickerShape", v)

    /** Saiz sticker (% lebar video) */
    var stickerSize: Int
        get() = sp.getInt("stickerSize", 14)
        set(v) = sp.edit().putInt("stickerSize", v).apply()

    /** Laras kedudukan (% lebar/tinggi), +X ke kanan, +Y ke bawah */
    var stickerOffX: Int
        get() = sp.getInt("stickerOffX", 0)
        set(v) = sp.edit().putInt("stickerOffX", v).apply()

    var stickerOffY: Int
        get() = sp.getInt("stickerOffY", 0)
        set(v) = sp.edit().putInt("stickerOffY", v).apply()

    /** Besarkan video ke 1080p selepas siap */
    var upscale1080: Boolean
        get() = sp.getBoolean("upscale1080", true)
        set(v) = sp.edit().putBoolean("upscale1080", v).apply()

    /** Gaya Auto Prompt video terakhir dipilih: hard, problem, santai, cerita */
    var promptStyle: String
        get() = get("promptStyle", "hard")
        set(v) = set("promptStyle", v)

    /** Templat asas prompt video. Auto Prompt tambah dialog Bahasa Melayu selepasnya. */
    var videoTemplate: String
        get() = sp.getString("videoTemplate", null)?.takeIf { it.isNotBlank() } ?: DEFAULT_VIDEO_TEMPLATE
        set(v) = sp.edit().putString("videoTemplate", v.trim()).apply()

    /** Model untuk jana gambar (Nano Banana). Perlu paid tier. */
    var imageModel: String
        get() = get("imageModel", "gemini-2.5-flash-image")
        set(v) = set("imageModel", v)

    /** API key Nexabot (nxb_…). */
    var nxApiKey: String
        get() = get("nxApiKey")
        set(v) = set("nxApiKey", v)

    /** Penyedia video: "nexabot" atau "kz". Default Nexabot kalau key Nexabot sudah diisi. */
    var videoProvider: String
        get() = get("videoProvider").ifBlank { if (nxApiKey.isNotBlank() || kzApiKey.isBlank()) "nexabot" else "kz" }
        set(v) = set("videoProvider", v)

    /** Model video Nexabot: "omni" (default) atau "veo". */
    var nxVideoModel: String
        get() = get("nxVideoModel", "omni")
        set(v) = set("nxVideoModel", v)

    /** Penyedia gambar: "nexabot" atau "gemini". */
    var imageProvider: String
        get() = get("imageProvider").ifBlank { if (nxApiKey.isNotBlank() || geminiKey.isBlank()) "nexabot" else "gemini" }
        set(v) = set("imageProvider", v)
}
