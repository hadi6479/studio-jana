package my.studiojana.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import java.io.File

/**
 * Simpanan dalam app. Setiap perubahan terus ditulis ke library.json,
 * jadi hasil generate tak hilang walaupun app ditutup.
 * Fail video/gambar disimpan dalam filesDir/media.
 */
object Library {
    private val lock = Any()
    private lateinit var file: File
    lateinit var mediaDir: File
        private set
    lateinit var inputDir: File
        private set

    private val _items = MutableStateFlow<List<MediaItem>>(emptyList())
    val items: StateFlow<List<MediaItem>> = _items.asStateFlow()

    fun init(ctx: Context) {
        file = File(ctx.filesDir, "library.json")
        mediaDir = File(ctx.filesDir, "media").apply { mkdirs() }
        inputDir = File(ctx.filesDir, "inputs").apply { mkdirs() }
        val loaded = try {
            if (file.exists()) {
                val arr = JSONArray(file.readText())
                List(arr.length()) { MediaItem.fromJson(arr.getJSONObject(it)) }
            } else emptyList()
        } catch (e: Exception) {
            emptyList()
        }
        _items.value = loaded
        cleanupInputs()
    }

    fun get(id: String): MediaItem? = _items.value.firstOrNull { it.id == id }

    fun add(newItems: List<MediaItem>) = mutate { newItems + it }

    fun update(id: String, f: (MediaItem) -> MediaItem) =
        mutate { list -> list.map { if (it.id == id) f(it) else it } }

    /** Buang item + fail medianya. Hanya dipanggil bila pengguna tekan Padam. */
    fun remove(id: String) {
        val item = get(id)
        mutate { list -> list.filter { it.id != id } }
        item?.filePath?.let { File(it).delete() }
        cleanupInputs()
    }

    private fun mutate(f: (List<MediaItem>) -> List<MediaItem>) {
        synchronized(lock) {
            val next = f(_items.value)
            _items.value = next
            save(next)
        }
    }

    private fun save(list: List<MediaItem>) {
        val tmp = File(file.parentFile, "library.json.tmp")
        tmp.writeText(JSONArray(list.map { it.toJson() }).toString())
        if (!tmp.renameTo(file)) {
            file.delete()
            tmp.renameTo(file)
        }
    }

    /** Padam gambar rujukan lama yang tiada item lagi gunakan. */
    private fun cleanupInputs() {
        val used = _items.value.flatMap { it.inputs }.toSet()
        val cutoff = System.currentTimeMillis() - 6 * 60 * 60 * 1000L
        inputDir.listFiles()?.forEach {
            if (it.absolutePath !in used && it.lastModified() < cutoff) it.delete()
        }
    }
}
