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

    fun autoPrompt() {
        if (inputs.isEmpty()) {
            message = "Pilih gambar rujukan dulu untuk Auto Prompt"
            return
        }
        viewModelScope.launch {
            autoBusy = true
            try {
                val idea = prompt
                prompt = withContext(Dispatchers.IO) {
                    GeminiApi.autoPrompt(inputs.map { File(it) }, forVideo, idea)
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

    protected fun submit(kind: String, files: List<String>, n: Int, extra: Map<String, String>) {
        val batch = UUID.randomUUID().toString()
        val now = System.currentTimeMillis()
        val items = List(n) { i ->
            MediaItem(
                id = UUID.randomUUID().toString(),
                kind = kind,
                status = Status.QUEUED,
                prompt = prompt.trim(),
                createdAt = now + i,
                inputs = files,
                options = extra + mapOf("ratio" to ratio, "batch" to batch),
                progress = "Dalam giliran…",
            )
        }
        Library.add(items)
        items.forEach { Jobs.enqueue(getApplication<Application>(), it) }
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

    /** sfv = gambar sebagai frame pertama; i2v = beberapa gambar sebagai bahan (ingredients) */
    var mode by mutableStateOf("sfv")
    var resolution by mutableStateOf("720")

    fun generate() {
        if (!validate()) return
        val files = if (mode == "sfv") inputs.take(1) else inputs.toList()
        submit(Kind.VIDEO, files, count, mapOf("mode" to mode, "resolution" to resolution))
        message = "$count video sedang dijana di latar belakang. Lihat di Galeri."
    }
}

class ImageVM(app: Application) : BaseGenVM(app) {
    override val forVideo = false

    init {
        ratio = "1:1"
        count = 4
    }

    fun generate() {
        if (!validate()) return
        submit(Kind.IMAGE, inputs.toList(), count, emptyMap())
        message = "$count gambar sedang dijana di latar belakang. Lihat di Galeri."
    }
}
