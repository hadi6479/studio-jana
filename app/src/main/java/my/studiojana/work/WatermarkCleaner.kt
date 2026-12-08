package my.studiojana.work

import android.content.Context
import android.media.MediaMetadataRetriever
import androidx.annotation.OptIn
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.Crop
import androidx.media3.effect.Presentation
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.resume

/**
 * Buang logo watermark di bucu kanan bawah video:
 * potong [percent]% dari kanan dan bawah (sama nisbah), kemudian besarkan
 * semula ke saiz asal. Audio tidak diubah. Kalau gagal, fail asal dikekalkan.
 */
object WatermarkCleaner {

    @OptIn(UnstableApi::class)
    suspend fun clean(ctx: Context, file: File, percent: Int): Boolean {
        if (percent <= 0 || !file.exists()) return false
        val (w, h) = videoSize(file) ?: return false
        val m = (percent.coerceIn(1, 25) / 100f) * 2f // dalam koordinat -1..1
        val out = File(file.parentFile, file.nameWithoutExtension + ".clean.mp4")
        out.delete()

        val edited = EditedMediaItem.Builder(MediaItem.fromUri(android.net.Uri.fromFile(file)))
            .setEffects(
                Effects(
                    /* audioProcessors = */ emptyList(),
                    /* videoEffects = */ listOf<Effect>(
                        // kekalkan kiri & atas, potong kanan & bawah (nisbah sama)
                        Crop(-1f, 1f - m, -1f + m, 1f),
                        Presentation.createForWidthAndHeight(w, h, Presentation.LAYOUT_SCALE_TO_FIT)
                    )
                )
            )
            .build()

        val ok = withContext(Dispatchers.Main) {
            suspendCancellableCoroutine { cont ->
                val transformer = Transformer.Builder(ctx)
                    .addListener(object : Transformer.Listener {
                        override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                            if (cont.isActive) cont.resume(true)
                        }

                        override fun onError(
                            composition: Composition,
                            exportResult: ExportResult,
                            exportException: ExportException
                        ) {
                            if (cont.isActive) cont.resume(false)
                        }
                    })
                    .build()
                cont.invokeOnCancellation { transformer.cancel() }
                transformer.start(edited, out.absolutePath)
            }
        }

        if (ok && out.exists() && out.length() > 0) {
            if (!out.renameTo(file)) {
                out.copyTo(file, overwrite = true)
                out.delete()
            }
            return true
        }
        out.delete()
        return false
    }

    /** Lebar & tinggi video seperti dipaparkan (ambil kira putaran). */
    private fun videoSize(file: File): Pair<Int, Int>? {
        val r = MediaMetadataRetriever()
        return try {
            r.setDataSource(file.absolutePath)
            val w = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: return null
            val h = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: return null
            val rot = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
            // ukuran mesti genap untuk encoder
            val (a, b) = if (rot == 90 || rot == 270) h to w else w to h
            (a / 2 * 2) to (b / 2 * 2)
        } catch (e: Exception) {
            null
        } finally {
            r.release()
        }
    }
}
