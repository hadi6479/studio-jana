package my.studiojana.ui

import android.app.Application
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import my.studiojana.data.Kind
import my.studiojana.data.Library
import my.studiojana.data.MediaItem
import my.studiojana.data.Prefs
import my.studiojana.data.Saved
import my.studiojana.data.Status
import my.studiojana.net.GeminiApi
import my.studiojana.work.Jobs
import java.io.File
import java.util.UUID

/** Asas untuk skrin Video & Gambar: gambar rujukan, prompt, auto prompt. */
abstract class BaseGenVM(app: Application) : AndroidViewModel(app) {
    abstract val forVideo: Boolean

    val inputs = mutableStateListOf<String>()
    var prompt by mutableStateOf("")
    var ratio by mutableStateOf("9:16")
    var count by mutableIntStateOf(1)
    /** Gaya Auto Prompt (video): hard, problem, santai, cerita */
    var promptStyle by mutableStateOf(Prefs.promptStyle)
    var autoBusy by mutableStateOf(false)
        private set
    var importing by mutableStateOf(false)
        private set
    var message by mutableStateOf<String?>(null)

    fun addImages(uris: List<Uri>, max: Int) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            importing = true
            val room = (max - inputs.size).coerceAtLeast(0)
            val files = withContext(Dispatchers.IO) {
                uris.take(room).mapNotNull { uri ->
                    try {
                        importImage(uri).absolutePath
                    } catch (e: Exception) {
                        null
                    }
                }
            }
            inputs.addAll(files)
            importing = false
            if (files.size < uris.size) message = "Maksimum $max gambar rujukan"
        }
    }

    fun removeInput(path: String) {
        inputs.remove(path)
    }

    fun clearInputs() {
        inputs.clear()
    }

    fun autoPrompt() {
        if (inputs.isEmpty()) {
            message = "Pilih gambar rujukan dulu untuk Auto Prompt"
            return
        }
        viewModelScope.launch {
            autoBusy = true
            try {
                // Jangan hantar semula templat/prompt penuh sebagai idea — hanya nota ringkas pengguna
                val idea = if (forVideo && prompt.contains("she say:")) "" else prompt
                prompt = withContext(Dispatchers.IO) {
                    GeminiApi.autoPrompt(inputs.map { File(it) }, forVideo, idea, promptStyle)
                }
            } catch (e: Exception) {
                message = e.message ?: "Auto Prompt gagal"
            } finally {
                autoBusy = false
            }
        }
    }

    /** Semak langganan sebelum jana: pakej tamat / koin habis -> popup langgan. */
    protected fun accountOk(): Boolean {
        val srv = my.studiojana.net.ServerApi
        // Belum log masuk -> minta log masuk / daftar dahulu
        if (!srv.activated.value) {
            srv.needLogin.value = true
            return false
        }
        val a = srv.account.value ?: return true
        if (a.active) return true
        my.studiojana.net.ServerApi.blocked.value = my.studiojana.net.Blocked(
            when (a.reason) {
                "expired" -> "Pakej anda telah tamat. Sila langgan semula."
                "no_coins" -> "Koin anda telah habis. Sila tambah koin."
                else -> "Kod anda tidak aktif. Hubungi admin."
            },
            a.telegram, a.whatsapp, a.reason
        )
        return false
    }

    /** Perlu gambar rujukan sebelum jana? (Gambar Nano Banana Pro: tidak) */
    protected open val needsInputs: Boolean get() = true

    protected fun validate(): Boolean {
        if (needsInputs && inputs.isEmpty()) {
            message = "Pilih sekurang-kurangnya 1 gambar rujukan"
            return false
        }
        if (prompt.trim().length < 3) {
            message = "Tulis prompt atau tekan Auto Prompt"
            return false
        }
        return true
    }

    /**
     * Cipta item dan hantar ke latar belakang.
     * groups = senarai set gambar; setiap set dijana [perGroup] kali.
     */
    protected fun submit(
        kind: String,
        groups: List<List<String>>,
        perGroup: Int,
        extra: Map<String, String>,
        promptFor: (Int) -> String = { prompt.trim() },
    ): Int {
        val batch = UUID.randomUUID().toString()
        val now = System.currentTimeMillis()
        val items = mutableListOf<MediaItem>()
        groups.forEach { files ->
            repeat(perGroup) {
                items += MediaItem(
                    id = UUID.randomUUID().toString(),
                    kind = kind,
                    status = Status.QUEUED,
                    prompt = promptFor(items.size),
                    createdAt = now + items.size,
                    inputs = files,
                    options = extra + mapOf("ratio" to ratio, "batch" to batch),
                    progress = "Dalam giliran…",
                )
            }
        }
        Library.add(items)
        items.forEach { Jobs.enqueue(getApplication<Application>(), it) }
        return items.size
    }

    /** Salin gambar dari galeri ke dalam app, kecilkan ke maks 1600px (bawah had 10MB). */
    private fun importImage(uri: Uri): File {
        val ctx = getApplication<Application>()
        val src = ImageDecoder.createSource(ctx.contentResolver, uri)
        val bmp = ImageDecoder.decodeBitmap(src) { decoder, info, _ ->
            val w = info.size.width
            val h = info.size.height
            val scale = minOf(1f, 1600f / maxOf(w, h))
            if (scale < 1f) {
                decoder.setTargetSize((w * scale).toInt().coerceAtLeast(1), (h * scale).toInt().coerceAtLeast(1))
            }
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
        val f = File(Library.inputDir, UUID.randomUUID().toString() + ".jpg")
        f.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        bmp.recycle()
        return f
    }
}

class VideoVM(app: Application) : BaseGenVM(app) {
    override val forVideo = true

    /**
     * sfv = setiap gambar jadi video sendiri (frame pertama), prompt sama untuk semua.
     * i2v = gabung beberapa gambar sebagai bahan (ingredients) dalam satu video.
     */
    var mode by mutableStateOf("sfv")
    var resolution by mutableStateOf("720")

    /** Penyedia: "nexabot" atau "kz". Model Nexabot: "omni" (default) atau "veo". */
    var provider by mutableStateOf(Prefs.videoProvider)
        private set
    var nxModel by mutableStateOf(Prefs.nxVideoModel)
        private set

    fun selectProvider(p: String) {
        provider = p
        Prefs.videoProvider = p
    }

    fun selectModel(m: String) {
        nxModel = m
        Prefs.nxVideoModel = m
    }

    val isVeo: Boolean get() = provider == "nexabot" && nxModel == "veo"
    var category by mutableStateOf("")

    /** single = satu prompt untuk semua; random = setiap video ambil prompt rawak dari prompt tersimpan */
    var promptMode by mutableStateOf("single")

    /** Prompt rawak AI: satu untuk setiap video (urutan: gambar 1 × bilangan, gambar 2 × bilangan, …). */
    val randomPrompts = mutableStateListOf<String>()
    var randomBusy by mutableStateOf(false)
        private set
    var randomProgress by mutableStateOf("")
        private set
    private var randomSig by mutableStateOf("")

    private fun sig() = mode + "|" + count + "|" + inputs.joinToString(",")

    /** Prompt rawak masih sepadan dengan gambar, mod & bilangan semasa. */
    val randomReady: Boolean get() = randomPrompts.size == total && total > 0 && randomSig == sig()

    /**
     * Jana prompt berbeza untuk setiap gambar (dan setiap video) guna Gemini.
     * Gaya digilir/rawak supaya setiap dialog lain-lain. Nota pengguna (harga/promo) dalam kotak prompt diikut.
     */
    fun makeRandomPrompts() {
        if (inputs.isEmpty()) {
            message = "Tambah gambar dulu"
            return
        }
        viewModelScope.launch {
            randomBusy = true
            randomPrompts.clear()
            val note = if (prompt.contains("she say:")) "" else prompt.trim()
            val styles = listOf("hard", "problem", "santai", "cerita").shuffled()
            val hooks = listOf(
                "mula dengan soalan kepada penonton", "mula dengan masalah harian", "mula dengan reaksi teruja",
                "mula dengan testimoni ringkas", "mula dengan sebut harga/promo", "mula dengan cabaran atau perbandingan",
                "mula dengan cerita pendek", "mula dengan amaran stok terhad"
            ).shuffled()
            val jobs: List<List<File>> = if (mode == "sfv") {
                inputs.flatMap { path -> List(count) { listOf(File(path)) } }
            } else {
                List(count) { inputs.take(3).map { File(it) } }
            }
            try {
                jobs.forEachIndexed { i, files ->
                    randomProgress = "${i + 1}/${jobs.size}"
                    val idea = listOfNotNull(
                        note.takeIf { it.isNotBlank() },
                        "Buat variasi berbeza: ${hooks[i % hooks.size]}."
                    ).joinToString(" ")
                    val out = withContext(Dispatchers.IO) {
                        try {
                            GeminiApi.autoPrompt(files, true, idea, styles[i % styles.size])
                        } catch (e: my.studiojana.net.ApiException) {
                            if (e.code != 429) throw e
                            kotlinx.coroutines.delay(20_000) // had kadar free tier, cuba sekali lagi
                            GeminiApi.autoPrompt(files, true, idea, styles[i % styles.size])
                        }
                    }
                    randomPrompts.add(out)
                    if (i < jobs.size - 1) kotlinx.coroutines.delay(2_500)
                }
                randomSig = sig()
                message = "${randomPrompts.size} prompt rawak siap. Semak, kemudian tekan Jana."
            } catch (e: Exception) {
                message = (e.message ?: "Gagal jana prompt") + " (${randomPrompts.size}/${jobs.size} siap)"
            } finally {
                randomBusy = false
                randomProgress = ""
            }
        }
    }

    fun editRandomPrompt(i: Int, text: String) {
        if (i in randomPrompts.indices) randomPrompts[i] = text
    }

    /** Indeks prompt yang sedang dijana semula (satu-satu). */
    val regenBusy = androidx.compose.runtime.mutableStateListOf<Int>()

    /** Jana semula prompt untuk satu video sahaja, guna gambar yang sama. */
    fun regenerateOne(i: Int) {
        if (i !in randomPrompts.indices || i in regenBusy || randomBusy) return
        val files: List<File> = if (mode == "sfv") {
            val img = inputs.getOrNull(i / count.coerceAtLeast(1)) ?: return
            listOf(File(img))
        } else inputs.take(3).map { File(it) }
        if (files.isEmpty()) return
        val note = if (prompt.contains("she say:")) "" else prompt.trim()
        val hook = listOf(
            "mula dengan soalan kepada penonton", "mula dengan masalah harian", "mula dengan reaksi teruja",
            "mula dengan testimoni ringkas", "mula dengan sebut harga/promo", "mula dengan cabaran atau perbandingan",
            "mula dengan cerita pendek", "mula dengan amaran stok terhad"
        ).random()
        val style = listOf("hard", "problem", "santai", "cerita").random()
        val old = randomPrompts[i]
        val idea = listOfNotNull(
            note.takeIf { it.isNotBlank() },
            "Buat variasi berbeza: $hook. Jangan sama dengan prompt ini: ${old.take(300)}"
        ).joinToString(" ")
        viewModelScope.launch {
            regenBusy.add(i)
            try {
                val out = withContext(Dispatchers.IO) {
                    try {
                        GeminiApi.autoPrompt(files, true, idea, style)
                    } catch (e: my.studiojana.net.ApiException) {
                        if (e.code != 429) throw e
                        kotlinx.coroutines.delay(20_000)
                        GeminiApi.autoPrompt(files, true, idea, style)
                    }
                }
                if (i in randomPrompts.indices) randomPrompts[i] = out
                message = "Prompt video ${i + 1} dijana semula."
            } catch (e: Exception) {
                message = "Video ${i + 1}: " + (e.message ?: "gagal jana semula")
            } finally {
                regenBusy.remove(i)
            }
        }
    }

    /** Simpan satu prompt ke kategori semasa. */
    fun saveToCategory(p: String) {
        message = when {
            category.isBlank() -> "Pilih kategori dulu untuk simpan prompt"
            p.trim().length < 3 -> "Prompt terlalu pendek"
            Saved.saveCatPrompt(category, p) -> "Prompt disimpan ke kategori \"$category\""
            else -> "Prompt ini sudah ada dalam \"$category\""
        }
    }

    /** Simpan semua prompt rawak ke kategori semasa. */
    fun saveAllRandom() {
        if (category.isBlank()) {
            message = "Pilih kategori dulu untuk simpan prompt"
            return
        }
        val n = randomPrompts.count { Saved.saveCatPrompt(category, it) }
        message = if (n > 0) "$n prompt disimpan ke \"$category\"" else "Semua prompt ini sudah tersimpan"
    }

    /**
     * Isi prompt setiap video guna prompt lama dari kategori.
     * [chosen] kosong = pilih rawak dari semua prompt kategori; kalau prompt kurang dari bilangan video, ia diulang.
     */
    fun useSavedPrompts(chosen: List<String> = emptyList()) {
        val pool = chosen.ifEmpty { Saved.promptsFor(category).shuffled() }
        when {
            category.isBlank() -> message = "Pilih kategori dulu"
            pool.isEmpty() -> message = "Belum ada prompt tersimpan dalam \"$category\""
            total == 0 -> message = "Tambah gambar dulu"
            else -> {
                randomPrompts.clear()
                if (chosen.isEmpty()) {
                    // Rawak: setiap pusingan dikocok semula supaya tak berulang dalam urutan sama
                    var bag = pool.toMutableList()
                    repeat(total) {
                        if (bag.isEmpty()) bag = pool.shuffled().toMutableList()
                        randomPrompts.add(bag.removeAt(0))
                    }
                } else {
                    repeat(total) { randomPrompts.add(pool[it % pool.size]) }
                }
                randomSig = sig()
                val ulang = if (pool.size < total) " (ada yang diulang)" else ""
                message = "$total prompt lama dimasukkan$ulang. Semak, kemudian tekan Jana."
            }
        }
    }

    /** Tukar prompt satu video kepada prompt lama yang dipilih. */
    fun setOneFromSaved(i: Int, p: String) {
        if (i in randomPrompts.indices) randomPrompts[i] = p
    }

    init {
        prompt = Saved.draftVideoPrompt
        val last = Saved.lastCategory
        if (last.isNotBlank() && last in Saved.categories.value) category = last
    }

    val maxImages: Int get() = if (mode == "sfv") 20 else 3

    /** Jumlah video yang akan dijana. */
    val total: Int get() = if (mode == "sfv") inputs.size * count else count

    val missing: String?
        get() = when {
            category.isBlank() -> "Pilih atau tambah kategori dulu"
            inputs.isEmpty() -> "Tambah sekurang-kurangnya 1 gambar"
            promptMode == "random" && randomBusy -> "Tunggu, prompt rawak sedang dijana…"
            promptMode == "random" && !randomReady -> "Tekan \"Jana ${total} prompt rawak\" dulu"
            promptMode == "single" && prompt.trim().length < 3 -> "Tulis prompt atau tekan Auto Prompt"
            else -> null
        }

    fun selectCategory(c: String) {
        category = c
        Saved.lastCategory = c
    }

    fun generate() {
        missing?.let {
            message = it
            return
        }
        if (!accountOk()) return
        val extra = mapOf(
            "mode" to mode, "resolution" to resolution, "category" to category,
            "provider" to provider, "model" to if (provider == "nexabot") nxModel else "omni"
        )
        val groups = if (mode == "sfv") inputs.map { listOf(it) } else listOf(inputs.take(3))
        val n = if (promptMode == "random") {
            // Setiap video dapat prompt AI sendiri (ikut gambar masing-masing)
            val list = randomPrompts.toList()
            list.forEach { Saved.savePrompt(it) }
            submit(Kind.VIDEO, groups, count, extra + ("promptMode" to "random")) { i -> list[i % list.size] }
        } else {
            Saved.savePrompt(prompt)
            submit(Kind.VIDEO, groups, count, extra)
        }
        val how = if (promptMode == "random") "prompt rawak" else "satu prompt"
        message = "$n video [$category] ($how) sedang dijana di latar belakang. Lihat di Galeri."
    }
}

class ImageVM(app: Application) : BaseGenVM(app) {
    override val forVideo = false

    /** Penyedia gambar: "nexabot" (Nano Banana Pro) atau "gemini". */
    var provider by mutableStateOf(Prefs.imageProvider)
        private set

    // Nano Banana Pro jana dari prompt sahaja; gambar hanya untuk Auto Prompt
    override val needsInputs: Boolean get() = provider != "nexabot"

    fun selectProvider(p: String) {
        provider = p
        Prefs.imageProvider = p
        if (p == "gemini" && ratio !in listOf("1:1", "9:16", "16:9", "3:4", "4:3")) ratio = "9:16"
        if (p == "nexabot" && ratio !in my.studiojana.net.NexaApi.IMAGE_ASPECTS) ratio = "9:16"
    }

    init {
        ratio = "9:16"
        count = 4
    }

    fun generate() {
        if (!validate()) return
        if (!accountOk()) return
        submit(Kind.IMAGE, listOf(inputs.toList()), count, mapOf("provider" to provider))
        message = "$count gambar sedang dijana di latar belakang. Lihat di Galeri."
    }
}
