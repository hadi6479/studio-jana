package my.studiojana.work

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.net.Uri
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.annotation.OptIn
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.ChannelMixingAudioProcessor
import androidx.media3.common.audio.ChannelMixingMatrix
import androidx.media3.common.audio.SonicAudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BitmapOverlay
import androidx.media3.effect.Brightness
import androidx.media3.effect.Contrast
import androidx.media3.effect.Crop
import androidx.media3.effect.HslAdjustment
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.OverlaySettings
import androidx.media3.effect.Presentation
import androidx.media3.effect.RgbFilter
import androidx.media3.effect.ScaleAndRotateTransformation
import androidx.media3.effect.SpeedChangeEffect
import androidx.media3.effect.TextureOverlay
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import com.google.common.collect.ImmutableList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer
import kotlin.coroutines.resume
import kotlin.math.roundToInt

/** Satu teks / sari kata pada video. Masa dalam ms ikut video asal. */
data class Caption(
    val text: String,
    val startMs: Long,
    val endMs: Long,
    val pos: String = "bot",       // top, mid, bot
    val sizePct: Int = 6,          // saiz huruf, % lebar frame
    val color: Int = Color.WHITE,
    val box: Boolean = true,       // latar hitam lut sinar
    val bold: Boolean = true,
)

/** Overlay gambar / video di atas video utama. */
data class Overlay(
    val path: String,              // fail tempatan (disalin ke cache)
    val isVideo: Boolean,
    val x: Float = 0.5f,           // titik tengah, pecahan lebar (0 kiri … 1 kanan)
    val y: Float = 0.3f,           // titik tengah, pecahan tinggi (0 atas … 1 bawah)
    val sizePct: Int = 35,         // lebar overlay, % lebar frame
    val opacity: Float = 1f,
    val startMs: Long = 0,         // bila muncul (masa video utama)
    val endMs: Long = Long.MAX_VALUE,
    val srcStartMs: Long = 0,      // potongan overlay video
    val srcEndMs: Long = Long.MAX_VALUE,
    val srcDurMs: Long = 0,
)

/** Semua tetapan edit. */
data class EditSpec(
    val durationMs: Long,
    val trimStartMs: Long = 0,
    val trimEndMs: Long = durationMs,
    val speed: Float = 1f,
    val volume: Float = 1f,        // 0 … 2
    val mute: Boolean = false,
    val musicPath: String? = null,
    val musicVolume: Float = 0.5f,
    val zoom: Float = 1f,          // 1 … 3
    val panX: Float = 0f,          // -1 … 1
    val panY: Float = 0f,          // -1 … 1 (+ ke bawah)
    val rotate: Int = 0,           // 0, 90, 180, 270
    val flipH: Boolean = false,
    val aspect: String = "asal",   // asal, 9:16, 1:1, 16:9, 4:5
    val brightness: Float = 0f,    // -0.5 … 0.5
    val contrast: Float = 0f,      // -0.5 … 0.5
    val saturation: Float = 0f,    // -60 … 60
    val bw: Boolean = false,
    val captions: List<Caption> = emptyList(),
    val overlays: List<Overlay> = emptyList(),
)

@OptIn(UnstableApi::class)
object VideoEdit {

    /** Saiz video (lebar, tinggi) selepas putaran metadata. */
    fun videoSize(path: String): Pair<Int, Int>? {
        val r = MediaMetadataRetriever()
        return try {
            r.setDataSource(path)
            val w = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: return null
            val h = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: return null
            val rot = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
            if (rot == 90 || rot == 270) h to w else w to h
        } catch (e: Exception) {
            null
        } finally {
            r.release()
        }
    }

    fun durationMs(path: String): Long {
        val r = MediaMetadataRetriever()
        return try {
            r.setDataSource(path)
            r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        } catch (e: Exception) {
            0L
        } finally {
            r.release()
        }
    }

    /** Beberapa gambar kecil sepanjang video (untuk jalur potong). */
    fun thumbnails(path: String, count: Int, heightPx: Int): List<Bitmap> {
        val r = MediaMetadataRetriever()
        return try {
            r.setDataSource(path)
            val dur = (r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L) * 1000
            List(count) { i ->
                val t = if (count <= 1) 0 else dur * i / (count - 1)
                val f = r.getFrameAtTime(t, MediaMetadataRetriever.OPTION_CLOSEST_SYNC) ?: return@List null
                val w = (f.width * heightPx / f.height.toFloat()).roundToInt().coerceAtLeast(1)
                Bitmap.createScaledBitmap(f, w, heightPx, true).also { if (it != f) f.recycle() }
            }.filterNotNull()
        } catch (e: Exception) {
            emptyList()
        } finally {
            r.release()
        }
    }

    private fun even(v: Float): Int = ((v / 2f).roundToInt() * 2).coerceAtLeast(2)

    /** Saiz frame selepas nisbah & putaran. */
    fun outputSize(src: Pair<Int, Int>, spec: EditSpec): Pair<Int, Int> {
        val (sw, sh) = src
        val ratio = when (spec.aspect) {
            "9:16" -> 9f / 16f
            "1:1" -> 1f
            "16:9" -> 16f / 9f
            "4:5" -> 4f / 5f
            else -> sw.toFloat() / sh
        }
        val srcR = sw.toFloat() / sh
        val (w, h) = if (ratio < srcR) even(sh * ratio) to even(sh.toFloat()) else even(sw.toFloat()) to even(sw / ratio)
        return if (spec.rotate == 90 || spec.rotate == 270) h to w else w to h
    }

    /**
     * Kesan video. forExport = true tambah perubahan laju (pratonton guna kelajuan pemain).
     * clipStartUs: permulaan potongan (untuk menyelaraskan masa overlay ketika eksport).
     */
    fun videoEffects(
        src: Pair<Int, Int>,
        spec: EditSpec,
        forExport: Boolean,
        clipStartUs: Long,
        overlayFrames: Map<String, OverlayFrames>,
    ): List<Effect> {
        val fx = mutableListOf<Effect>()
        // zoom + gerak (crop kemudian besarkan semula)
        if (spec.zoom > 1.01f) {
            val half = 1f / spec.zoom
            val cx = spec.panX.coerceIn(-1f, 1f) * (1f - half)
            val cy = -spec.panY.coerceIn(-1f, 1f) * (1f - half)
            fx += Crop(cx - half, cx + half, cy - half, cy + half)
        }
        val (w0, h0) = outputSize(src, spec.copy(rotate = 0))
        fx += Presentation.createForWidthAndHeight(w0, h0, Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP)
        if (spec.rotate != 0 || spec.flipH) {
            fx += ScaleAndRotateTransformation.Builder()
                .setScale(if (spec.flipH) -1f else 1f, 1f)
                .setRotationDegrees(-spec.rotate.toFloat()) // ikut arah jam
                .build()
        }
        if (spec.brightness != 0f) fx += Brightness(spec.brightness.coerceIn(-1f, 1f))
        if (spec.contrast != 0f) fx += Contrast(spec.contrast.coerceIn(-1f, 1f))
        if (spec.saturation != 0f) fx += HslAdjustment.Builder().adjustSaturation(spec.saturation.coerceIn(-100f, 100f)).build()
        if (spec.bw) fx += RgbFilter.createGrayscaleFilter()

        val (fw, fh) = outputSize(src, spec)
        val overlays = mutableListOf<TextureOverlay>()
        spec.overlays.forEach { o ->
            val settings = OverlaySettings.Builder()
                .setBackgroundFrameAnchor(o.x * 2f - 1f, 1f - o.y * 2f)
                .setOverlayFrameAnchor(0f, 0f)
                .setAlphaScale(o.opacity.coerceIn(0f, 1f))
                .build()
            val targetW = (fw * o.sizePct / 100f).roundToInt().coerceAtLeast(8)
            if (o.isVideo) {
                val frames = overlayFrames[o.path] ?: return@forEach
                overlays += TimedOverlay(settings, clipStartUs) { srcUs ->
                    val ms = srcUs / 1000
                    if (ms < o.startMs || ms > o.endMs) null
                    else frames.frameAt(o.srcStartMs + (ms - o.startMs), targetW)
                }
            } else {
                val bmp = loadScaled(o.path, targetW) ?: return@forEach
                overlays += TimedOverlay(settings, clipStartUs) { srcUs ->
                    val ms = srcUs / 1000
                    if (ms < o.startMs || ms > o.endMs) null else bmp
                }
            }
        }
        spec.captions.forEach { c ->
            val bmp = captionBitmap(c, fw)
            val y = when (c.pos) {
                "top" -> 0.12f
                "mid" -> 0.5f
                else -> 0.84f
            }
            val settings = OverlaySettings.Builder()
                .setBackgroundFrameAnchor(0f, 1f - y * 2f)
                .setOverlayFrameAnchor(0f, 0f)
                .build()
            overlays += TimedOverlay(settings, clipStartUs) { srcUs ->
                val ms = srcUs / 1000
                if (ms < c.startMs || ms >= c.endMs) null else bmp
            }
        }
        if (overlays.isNotEmpty()) fx += OverlayEffect(ImmutableList.copyOf(overlays))
        // laju (selepas overlay supaya masa overlay ikut video asal)
        if (forExport && spec.speed != 1f) fx += SpeedChangeEffect(spec.speed)
        return fx
    }

    private fun volumeProcessor(v: Float): AudioProcessor = ChannelMixingAudioProcessor().apply {
        putChannelMixingMatrix(ChannelMixingMatrix.create(1, 1).scaleBy(v))
        putChannelMixingMatrix(ChannelMixingMatrix.create(2, 2).scaleBy(v))
    }

    fun loadScaled(path: String, targetW: Int): Bitmap? = runCatching {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, o)
        var s = 1
        while (o.outWidth / (s * 2) >= targetW) s *= 2
        val b = BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = s }) ?: return null
        val h = (b.height * targetW / b.width.toFloat()).roundToInt().coerceAtLeast(2)
        Bitmap.createScaledBitmap(b, targetW, h, true)
    }.getOrNull()

    /** Lukis teks (berbilang baris) dengan latar kotak pilihan. */
    fun captionBitmap(c: Caption, frameW: Int): Bitmap {
        val tp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = c.color
            textSize = frameW * c.sizePct.coerceIn(2, 20) / 100f
            typeface = Typeface.create(Typeface.DEFAULT, if (c.bold) Typeface.BOLD else Typeface.NORMAL)
            if (!c.box) setShadowLayer(textSize * 0.12f, 0f, textSize * 0.05f, Color.BLACK)
        }
        val maxW = (frameW * 0.86f).roundToInt()
        val text = c.text.ifBlank { " " }
        val layout = StaticLayout.Builder.obtain(text, 0, text.length, tp, maxW)
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            .setIncludePad(false)
            .build()
        var lw = 0f
        for (i in 0 until layout.lineCount) lw = maxOf(lw, layout.getLineWidth(i))
        val padX = tp.textSize * 0.45f
        val padY = tp.textSize * 0.25f
        val w = (lw + padX * 2).roundToInt().coerceAtLeast(4)
        val h = (layout.height + padY * 2).roundToInt().coerceAtLeast(4)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val cv = Canvas(bmp)
        if (c.box) {
            val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(170, 0, 0, 0) }
            cv.drawRoundRect(RectF(0f, 0f, w.toFloat(), h.toFloat()), tp.textSize * 0.3f, tp.textSize * 0.3f, bg)
        }
        cv.save()
        cv.translate((w - maxW) / 2f, padY)
        layout.draw(cv)
        cv.restore()
        return bmp
    }

    /** Eksport video. onProgress 0..100. Pulang null jika berjaya, atau mesej ralat. */
    suspend fun export(
        ctx: Context,
        srcPath: String,
        spec: EditSpec,
        out: File,
        overlayFrames: Map<String, OverlayFrames>,
        onProgress: (Int) -> Unit,
    ): String? {
        val src = videoSize(srcPath) ?: return "Video tidak boleh dibaca"
        val clipStartUs = spec.trimStartMs * 1000
        val main = MediaItem.Builder()
            .setUri(Uri.fromFile(File(srcPath)))
            .setClippingConfiguration(
                MediaItem.ClippingConfiguration.Builder()
                    .setStartPositionMs(spec.trimStartMs)
                    .setEndPositionMs(spec.trimEndMs.coerceAtMost(spec.durationMs))
                    .build()
            )
            .build()
        val audioFx = mutableListOf<AudioProcessor>()
        if (spec.volume != 1f) audioFx += volumeProcessor(spec.volume.coerceIn(0f, 2f))
        if (spec.speed != 1f) audioFx += SonicAudioProcessor().apply { setSpeed(spec.speed); setPitch(1f) }
        val edited = EditedMediaItem.Builder(main)
            .setRemoveAudio(spec.mute)
            .setEffects(Effects(audioFx, videoEffects(src, spec, true, clipStartUs, overlayFrames)))
            .build()
        val sequences = mutableListOf(EditedMediaItemSequence(listOf(edited), false))
        spec.musicPath?.let { mp ->
            val music = EditedMediaItem.Builder(MediaItem.fromUri(Uri.fromFile(File(mp))))
                .setRemoveVideo(true)
                .setEffects(Effects(listOf(volumeProcessor(spec.musicVolume.coerceIn(0f, 2f))), emptyList()))
                .build()
            sequences += EditedMediaItemSequence(listOf(music), true)
        }
        val composition = Composition.Builder(sequences).build()
        out.delete()
        return withContext(Dispatchers.Main) {
            val scope = kotlinx.coroutines.CoroutineScope(Dispatchers.Main)
            try {
                suspendCancellableCoroutine<String?> { cont ->
                    val transformer = Transformer.Builder(ctx)
                        .addListener(object : Transformer.Listener {
                            override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                                if (cont.isActive) cont.resume(null)
                            }

                            override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                                if (cont.isActive) cont.resume(exportException.message ?: "Eksport gagal")
                            }
                        })
                        .build()
                    val holder = ProgressHolder()
                    scope.launch {
                        while (true) {
                            delay(400)
                            if (transformer.getProgress(holder) == Transformer.PROGRESS_STATE_AVAILABLE) onProgress(holder.progress)
                        }
                    }
                    cont.invokeOnCancellation { transformer.cancel() }
                    try {
                        transformer.start(composition, out.absolutePath)
                    } catch (e: Exception) {
                        if (cont.isActive) cont.resume(e.message ?: "Eksport gagal")
                    }
                }
            } finally {
                scope.cancel()
            }
        }
    }

    /** Ambil trek audio (tanpa enkod semula) untuk auto sari kata. */
    fun extractAudio(srcPath: String, out: File, startMs: Long, endMs: Long): Boolean {
        val ex = MediaExtractor()
        var muxer: MediaMuxer? = null
        return try {
            ex.setDataSource(srcPath)
            var track = -1
            var fmt: MediaFormat? = null
            for (i in 0 until ex.trackCount) {
                val f = ex.getTrackFormat(i)
                if (f.getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true) { track = i; fmt = f; break }
            }
            if (track < 0 || fmt == null) return false
            ex.selectTrack(track)
            out.delete()
            val m = MediaMuxer(out.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            muxer = m
            val dst = m.addTrack(fmt)
            m.start()
            ex.seekTo(startMs * 1000, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            val buf = ByteBuffer.allocate(1 shl 20)
            val info = android.media.MediaCodec.BufferInfo()
            var wrote = 0
            while (true) {
                val size = ex.readSampleData(buf, 0)
                if (size < 0) break
                val t = ex.sampleTime
                if (t > endMs * 1000) break
                info.offset = 0
                info.size = size
                info.presentationTimeUs = (t - startMs * 1000).coerceAtLeast(0)
                info.flags = if (ex.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0) android.media.MediaCodec.BUFFER_FLAG_KEY_FRAME else 0
                m.writeSampleData(dst, buf, info)
                wrote++
                ex.advance()
            }
            m.stop()
            wrote > 0
        } catch (e: Exception) {
            false
        } finally {
            runCatching { muxer?.release() }
            ex.release()
        }
    }
}

/**
 * Overlay bermasa: provider pulang bitmap untuk masa video asal (µs), atau null untuk sembunyi.
 * Masa diselaraskan sama ada pemain/transformer beri masa relatif potongan atau masa asal.
 */
@OptIn(UnstableApi::class)
class TimedOverlay(
    private val settings: OverlaySettings,
    private val clipStartUs: Long,
    private val provider: (Long) -> Bitmap?,
) : BitmapOverlay() {
    private var offset = Long.MIN_VALUE
    private val empty: Bitmap = Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888)

    override fun getBitmap(presentationTimeUs: Long): Bitmap {
        var t = presentationTimeUs
        if (t >= 500_000_000_000L) t -= 1_000_000_000_000L // ofset renderer ExoPlayer
        if (offset == Long.MIN_VALUE) offset = if (clipStartUs > 0 && t < clipStartUs / 2) clipStartUs else 0L
        return provider(t + offset) ?: empty
    }

    override fun getOverlaySettings(presentationTimeUs: Long): OverlaySettings = settings
}

/** Bingkai overlay video yang diekstrak (JPEG dalam cache), 15 fps. */
class OverlayFrames(private val dir: File, private val srcStartMs: Long, private val count: Int) {
    private var lastIdx = -1
    private var lastW = -1
    private var last: Bitmap? = null

    fun frameAt(srcMs: Long, targetW: Int): Bitmap? {
        if (count <= 0) return null
        val idx = (((srcMs - srcStartMs) * FPS) / 1000).toInt().coerceIn(0, count - 1)
        if (idx == lastIdx && targetW == lastW) return last
        val f = File(dir, "f$idx.jpg")
        val b = BitmapFactory.decodeFile(f.absolutePath) ?: return last
        val h = (b.height * targetW / b.width.toFloat()).roundToInt().coerceAtLeast(2)
        val s = if (b.width == targetW) b else Bitmap.createScaledBitmap(b, targetW, h, true)
        lastIdx = idx
        lastW = targetW
        last = s
        return s
    }

    companion object {
        const val FPS = 15

        /** Ekstrak bingkai [startMs, endMs] overlay video. */
        fun extract(path: String, dir: File, startMs: Long, endMs: Long, maxW: Int, onProgress: (Int) -> Unit): OverlayFrames {
            dir.deleteRecursively()
            dir.mkdirs()
            val r = MediaMetadataRetriever()
            var n = 0
            try {
                r.setDataSource(path)
                val vw = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: maxW
                val vh = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: maxW
                val rot = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
                val (w, h) = if (rot == 90 || rot == 270) vh to vw else vw to vh
                val sw = minOf(maxW, w)
                val sh = (h * sw / w.toFloat()).roundToInt()
                val total = (((endMs - startMs).coerceAtLeast(0) * FPS) / 1000).toInt() + 1
                for (i in 0 until total) {
                    val t = (startMs + i * 1000L / FPS) * 1000
                    val f = r.getScaledFrameAtTime(t, MediaMetadataRetriever.OPTION_CLOSEST, sw, sh) ?: break
                    File(dir, "f$i.jpg").outputStream().use { f.compress(Bitmap.CompressFormat.JPEG, 82, it) }
                    f.recycle()
                    n++
                    onProgress(n * 100 / total)
                }
            } catch (_: Exception) {
            } finally {
                r.release()
            }
            return OverlayFrames(dir, startMs, n)
        }
    }
}
