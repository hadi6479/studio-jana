package my.studiojana.data

import android.content.ContentValues
import android.content.Context
import android.os.Environment
import android.provider.MediaStore
import java.io.File

/**
 * Simpan video/gambar ke galeri telefon:
 * - Video  -> Movies/Studio Jana
 * - Gambar -> Pictures/Studio Jana
 * Fail dalam app tidak dibuang.
 */
object GallerySaver {

    fun save(ctx: Context, item: MediaItem): Boolean {
        val f = File(item.filePath ?: return false)
        if (!f.exists()) return false
        val ext = f.extension.ifBlank { if (item.isVideo) "mp4" else "jpg" }
        val mime = when {
            item.isVideo -> "video/mp4"
            ext.equals("png", true) -> "image/png"
            else -> "image/jpeg"
        }
        val cat = item.options["category"]?.replace(Regex("[^A-Za-z0-9 _-]"), "")?.trim()?.replace(" ", "")
        val stamp = java.text.SimpleDateFormat("yyyyMMdd_HHmmss_SSS", java.util.Locale.US).format(java.util.Date())
        val base = if (!cat.isNullOrBlank()) cat else if (item.isVideo) "Video" else "Gambar"
        val name = "${base}_$stamp.$ext"
        val collection = if (item.isVideo) {
            MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        } else {
            MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        }
        val folder = (if (item.isVideo) Environment.DIRECTORY_MOVIES else Environment.DIRECTORY_PICTURES) + "/Studio Jana"
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, mime)
            put(MediaStore.MediaColumns.RELATIVE_PATH, folder)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val resolver = ctx.contentResolver
        val uri = resolver.insert(collection, values) ?: return false
        return try {
            resolver.openOutputStream(uri)?.use { out ->
                f.inputStream().use { it.copyTo(out) }
            } ?: throw IllegalStateException("Tak dapat tulis fail")
            values.clear()
            values.put(MediaStore.MediaColumns.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            Library.update(item.id) { it.copy(options = it.options + ("saved" to "1")) }
            true
        } catch (e: Exception) {
            resolver.delete(uri, null, null)
            false
        }
    }
}
