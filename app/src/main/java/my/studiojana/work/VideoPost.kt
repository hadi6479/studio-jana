package my.studiojana.work

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.media.MediaMetadataRetriever
import androidx.annotation.OptIn
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BitmapOverlay
import androidx.media3.effect.Crop
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.Presentation
import androidx.media3.effect.OverlaySettings
import androidx.media3.effect.TextureOverlay
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import com.google.common.collect.ImmutableList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import my.studiojana.data.Prefs
import java.io.File
import kotlin.coroutines.resume
import kotlin.math.roundToInt

/**
 * Proses video selepas dimuat turun:
 * 1. Potong bucu kanan bawah (logo) — pilihan
 * 2. Besarkan ke 1080p (sisi pendek 1080)
 * 3. Letak sticker watermark sendiri (default: merah, tulisan PROMO putih)
 * Audio tidak diubah. Kalau gagal, fail asal dikekalkan.
 */
object VideoPost {

    data class Opts(
        val crop: Int,          // % potongan, 0 = tiada
        val sticker: Boolean,
        val text: String,
        val pos: String,        // br, bl, tr, tl
        val to1080: Boolean,
        val shape: String = "round",
        val size: Int = 14,     // % lebar video
        val offX: Int = 0,      // % lebar, + ke kanan
        val offY: Int = 0,      // % tinggi, + ke bawah
    )

    fun fromPrefs(): Opts {
        val mode = Prefs.wmMode
        return Opts(
            crop = if (mode == "crop" || mode == "both") Prefs.watermarkCrop else 0,
            sticker = mode == "sticker" || mode == "both",
            text = Prefs.stickerText,
            pos = Prefs.stickerPos,
            to1080 = Prefs.upscale1080,
            shape = Prefs.stickerShape,
            size = Prefs.stickerSize,
            offX = Prefs.stickerOffX,
            offY = Prefs.stickerOffY,
        )
    }

    /** Titik tengah lalai sticker (pecahan lebar/tinggi dari kiri/atas) ikut kedudukan. */
    fun baseCenter(pos: String): Pair<Float, Float> = when (pos) {
        "bl" -> 0.16f to 0.895f
        "tr" -> 0.84f to 0.10f
        "tl" -> 0.16f to 0.10f
        else -> 0.84f to 0.895f // kanan bawah — tutup logo
    }

    /** Lukis sticker ikut bentuk. frameWidth = lebar video (px). */
    fun stickerBitmap(text: String, frameWidth: Int, shape: String = "round", sizePct: Int = 14): Bitmap =
        if (shape == "box") boxSticker(text, frameWidth, sizePct) else roundSticker(text, frameWidth, sizePct)

    /** Bulat bergerigi merah, tulisan putih condong. */
    private fun roundSticker(text: String, frameWidth: Int, sizePct: Int): Bitmap {
        val label = text.ifBlank { "PROMO" }
        val d = (frameWidth * sizePct.coerceIn(6, 40) / 100f).roundToInt().coerceAtLeast(16)
        val bmp = Bitmap.createBitmap(d, d, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val cx = d / 2f
        val outer = d * 0.49f
        val inner = d * 0.41f
        val points = 18
        val path = android.graphics.Path()
        for (i in 0 until points * 2) {
            val a = Math.PI * i / points - Math.PI / 2
            val r = if (i % 2 == 0) outer else inner
            val x = (cx + r * Math.cos(a)).toFloat()
            val y = (cx + r * Math.sin(a)).toFloat()
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#E8102A") }
        c.drawPath(path, fill)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textSize = d * 0.2f
        }
        // muatkan tulisan dalam ~78% diameter
        val w0 = paint.measureText(label)
        if (w0 > 0) paint.textSize = (paint.textSize * (d * 0.74f / w0)).coerceAtMost(d * 0.26f)
        val fm = paint.fontMetrics
        val tw = paint.measureText(label)
        c.save()
        c.rotate(-20f, cx, cx)
        c.drawText(label, cx - tw / 2f, cx - (fm.ascent + fm.descent) / 2f, paint)
        c.restore()
        return bmp
    }

    /** Kotak merah bucu bulat, tulisan putih tebal. */
    private fun boxSticker(text: String, frameWidth: Int, sizePct: Int): Bitmap {
        val label = text.ifBlank { "PROMO" }
        val ts = frameWidth * 0.058f * (sizePct.coerceIn(6, 40) / 14f)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = ts
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            letterSpacing = 0.06f
        }
        val tw = paint.measureText(label)
        val padX = ts * 0.7f
        val w = (tw + padX * 2).roundToInt().coerceAtLeast(2)
        val h = (ts * 1.75f).roundToInt().coerceAtLeast(2)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val r = h / 3f
        val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#E53935") }
        c.drawRoundRect(RectF(0f, 0f, w.toFloat(), h.toFloat()), r, r, bg)
        val border = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.STROKE
            strokeWidth = ts * 0.07f
        }
        val inset = border.strokeWidth / 2
        c.drawRoundRect(RectF(inset, inset, w - inset, h - inset), r, r, border)
        val fm = paint.fontMetrics
        val y = h / 2f - (fm.ascent + fm.descent) / 2f
        c.drawText(label, padX, y, paint)
        return bmp
    }

    @OptIn(UnstableApi::class)
    suspend fun process(ctx: Context, file: File, o: Opts): Boolean {
        if (!file.exists()) return false
        val (w, h) = videoSize(file) ?: return false
        val shortSide = minOf(w, h)
        val scale = if (o.to1080 && shortSide < 1080) 1080f / shortSide else 1f
        val tw = even(w * scale)
        val th = even(h * scale)
        if (o.crop <= 0 && !o.sticker && scale == 1f) return false

        val effects = mutableListOf<Effect>()
        if (o.crop > 0) {
            val m = (o.crop.coerceIn(1, 25) / 100f) * 2f
            effects += Crop(-1f, 1f - m, -1f + m, 1f) // kekal kiri & atas
        }
        effects += Presentation.createForWidthAndHeight(tw, th, Presentation.LAYOUT_SCALE_TO_FIT)
        if (o.sticker) {
            val bmp = stickerBitmap(o.text, tw, o.shape, o.size)
            val (bx, by) = baseCenter(o.pos)
            val fx = (bx + o.offX / 100f).coerceIn(0f, 1f)
            val fy = (by + o.offY / 100f).coerceIn(0f, 1f)
            val settings = OverlaySettings.Builder()
                // titik tengah sticker diletak pada (fx, fy) dalam frame
                .setBackgroundFrameAnchor(fx * 2f - 1f, 1f - fy * 2f)
                .setOverlayFrameAnchor(0f, 0f)
                .build()
            val overlay: TextureOverlay = BitmapOverlay.createStaticBitmapOverlay(bmp, settings)
            effects += OverlayEffect(ImmutableList.of(overlay))
        }

        val out = File(file.parentFile, file.nameWithoutExtension + ".post.mp4")
        out.delete()
        val edited = EditedMediaItem.Builder(MediaItem.fromUri(android.net.Uri.fromFile(file)))
            .setEffects(Effects(emptyList(), effects))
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

    private fun even(v: Float): Int = ((v / 2f).roundToInt() * 2).coerceAtLeast(2)

    private fun videoSize(file: File): Pair<Int, Int>? {
        val r = MediaMetadataRetriever()
        return try {
            r.setDataSource(file.absolutePath)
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
}
