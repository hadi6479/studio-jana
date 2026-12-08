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

    protected fun validate(): Boolean {
        if (inputs.isEmpty()) {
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
    var category by mutableStateOf("")

    /** single = satu prompt untuk semua; random = setiap video ambil prompt rawak dari prompt tersimpan */
    var promptMode by mutableStateOf("single")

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
            promptMode == "random" && Saved.prompts.value.isEmpty() ->
                "Belum ada prompt tersimpan untuk dirawak. Simpan beberapa prompt dulu"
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
        val extra = mapOf("mode" to mode, "resolution" to resolution, "category" to category)
        val groups = if (mode == "sfv") inputs.map { listOf(it) } else listOf(inputs.take(3))
        val n = if (promptMode == "random") {
            // Kocok prompt tersimpan dan agihkan secara bergilir supaya setiap video dapat prompt berbeza
            // (prompt hanya berulang bila video lebih banyak daripada prompt tersimpan).
            val pool = Saved.prompts.value.shuffled()
            submit(Kind.VIDEO, groups, count, extra + ("promptMode" to "random")) { i -> pool[i % pool.size] }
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

    init {
        ratio = "9:16"
        count = 4
    }

    fun generate() {
        if (!validate()) return
        submit(Kind.IMAGE, listOf(inputs.toList()), count, emptyMap())
        message = "$count gambar sedang dijana di latar belakang. Lihat di Galeri."
    }
}
