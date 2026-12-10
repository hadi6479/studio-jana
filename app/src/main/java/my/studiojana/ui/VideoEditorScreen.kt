@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.media3.common.util.UnstableApi::class)

package my.studiojana.ui

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.view.SurfaceView
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import my.studiojana.data.Library
import my.studiojana.data.MediaItem
import my.studiojana.net.GeminiApi
import my.studiojana.work.Caption
import my.studiojana.work.EditSpec
import my.studiojana.work.Overlay
import my.studiojana.work.OverlayFrames
import my.studiojana.work.VideoEdit
import java.io.File
import java.util.Locale
import android.graphics.Color as AColor

private fun fmtMs(ms: Long): String {
    val s = ms.coerceAtLeast(0) / 1000.0
    return String.format(Locale.US, "%d:%04.1f", (s / 60).toInt(), s % 60)
}

private enum class Tool(val label: String) {
    TRIM("✂️ Potong"), AUDIO("🔊 Audio"), SPEED("⚡ Laju"), TEXT("🔤 Teks"), SUB("💬 Sari kata"),
    OVERLAY("🖼️ Overlay"), ZOOM("🔍 Zoom"), CANVAS("📐 Nisbah/Putar"), ADJUST("🎨 Warna"),
}

/** Salin fail pilihan pengguna ke cache editor. */
private fun copyToCache(ctx: Context, uri: Uri, prefix: String): File? = runCatching {
    val dir = File(ctx.cacheDir, "edit").apply { mkdirs() }
    val mime = ctx.contentResolver.getType(uri).orEmpty()
    val ext = when {
        mime.contains("png") -> "png"
        mime.startsWith("image") -> "jpg"
        mime.startsWith("audio") -> mime.substringAfter("/").substringBefore(";").ifBlank { "m4a" }.replace("mpeg", "mp3")
        else -> "mp4"
    }
    val f = File(dir, "${prefix}_${System.currentTimeMillis()}.$ext")
    ctx.contentResolver.openInputStream(uri)?.use { i -> f.outputStream().use { i.copyTo(it) } } ?: return null
    f
}.getOrNull()

@Composable
fun VideoEditorDialog(item: MediaItem, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val path = item.filePath ?: return
    val src = remember(path) { VideoEdit.videoSize(path) ?: (1080 to 1920) }
    val dur = remember(path) { VideoEdit.durationMs(path).coerceAtLeast(1000) }
    var spec by remember { mutableStateOf(EditSpec(durationMs = dur)) }
    var tool by remember { mutableStateOf(Tool.TRIM) }
    var posMs by remember { mutableLongStateOf(0L) }
    var playing by remember { mutableStateOf(false) }
    val frames = remember { mutableStateMapOf<String, OverlayFrames>() }
    var askLeave by remember { mutableStateOf(false) }
    var saveAsk by remember { mutableStateOf(false) }
    var exporting by remember { mutableStateOf<Int?>(null) }
    var dirty by remember { mutableStateOf(false) }
    fun update(f: (EditSpec) -> EditSpec) { spec = f(spec); dirty = true }

    // ---- pemain pratonton ----
    val player = remember {
        ExoPlayer.Builder(ctx).build().apply {
            setMediaItem(androidx.media3.common.MediaItem.fromUri(Uri.fromFile(File(path))))
            setVideoEffects(VideoEdit.videoEffects(src, spec, false, 0L, emptyMap()))
            prepare()
        }
    }
    val music = remember { mutableStateOf<ExoPlayer?>(null) }
    DisposableEffect(Unit) {
        val l = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) { playing = isPlaying }
        }
        player.addListener(l)
        onDispose {
            player.removeListener(l)
            player.release()
            music.value?.release()
        }
    }
    // kesan video (debounce) — pemain disediakan semula
    val fxKey = listOf(
        spec.zoom, spec.panX, spec.panY, spec.rotate, spec.flipH, spec.aspect, spec.brightness, spec.contrast,
        spec.saturation, spec.bw, spec.captions, spec.overlays, frames.size, frames.keys.toList()
    )
    LaunchedEffect(fxKey) {
        delay(350)
        val pos = player.currentPosition
        val pw = player.playWhenReady
        runCatching {
            player.stop()
            player.setVideoEffects(VideoEdit.videoEffects(src, spec, false, 0L, frames.toMap()))
            player.prepare()
            player.seekTo(pos)
            player.playWhenReady = pw
        }
    }
    LaunchedEffect(spec.volume, spec.mute) { player.volume = if (spec.mute) 0f else spec.volume.coerceIn(0f, 1f) }
    LaunchedEffect(spec.speed) { player.setPlaybackSpeed(spec.speed) }
    LaunchedEffect(spec.musicPath) {
        music.value?.release()
        music.value = spec.musicPath?.let { mp ->
            ExoPlayer.Builder(ctx).build().apply {
                setMediaItem(androidx.media3.common.MediaItem.fromUri(Uri.fromFile(File(mp))))
                repeatMode = Player.REPEAT_MODE_ALL
                prepare()
            }
        }
    }
    LaunchedEffect(spec.musicVolume, music.value) { music.value?.volume = spec.musicVolume.coerceIn(0f, 1f) }
    // jejak kedudukan + ulang dalam julat potongan
    LaunchedEffect(Unit) {
        while (true) {
            val p = player.currentPosition
            if (p < spec.trimStartMs - 50) player.seekTo(spec.trimStartMs)
            else if (p >= spec.trimEndMs) {
                player.seekTo(spec.trimStartMs)
                music.value?.seekTo(0)
            }
            posMs = player.currentPosition
            music.value?.let { if (it.playWhenReady != player.isPlaying) it.playWhenReady = player.isPlaying }
            delay(80)
        }
    }

    fun doExport(replace: Boolean) {
        saveAsk = false
        exporting = 0
        player.pause()
        scope.launch {
            val dir = File(path).parentFile ?: ctx.filesDir
            val out = File(dir, "edit_${System.currentTimeMillis()}.mp4")
            val err = VideoEdit.export(ctx, path, spec, out, frames.toMap()) { exporting = it }
            exporting = null
            if (err == null && out.exists() && out.length() > 0) {
                if (replace) {
                    Library.update(item.id) { it.copy(filePath = out.absolutePath) }
                    runCatching { File(path).delete() }
                    Toast.makeText(ctx, "Video asal diganti", Toast.LENGTH_SHORT).show()
                } else {
                    val now = System.currentTimeMillis()
                    Library.add(listOf(item.copy(id = "edit$now", filePath = out.absolutePath, createdAt = now, jobId = null)))
                    Toast.makeText(ctx, "Video baru disimpan ke Galeri", Toast.LENGTH_SHORT).show()
                }
                onClose()
            } else {
                out.delete()
                Toast.makeText(ctx, "Eksport gagal: ${err ?: "fail kosong"}", Toast.LENGTH_LONG).show()
            }
        }
    }

    Dialog(
        onDismissRequest = { if (dirty) askLeave = true else onClose() },
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false)
    ) {
        BackHandler { if (dirty) askLeave = true else onClose() }
        Column(Modifier.fillMaxSize().background(Color(0xFF0B0816)).safeDrawingPadding()) {
            // ---- bar atas ----
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { if (dirty) askLeave = true else onClose() }) { Icon(Icons.Default.Close, "Tutup", tint = Color.White) }
                Text("Edit Video", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp, modifier = Modifier.weight(1f))
                GradientButton("Simpan", enabled = exporting == null, onClick = { saveAsk = true }, modifier = Modifier.width(104.dp))
            }
            // ---- pratonton ----
            val (ow, oh) = VideoEdit.outputSize(src, spec)
            Box(Modifier.weight(1f).fillMaxWidth().padding(8.dp), contentAlignment = Alignment.Center) {
                Box(
                    Modifier.fillMaxHeight().aspectRatio(ow.toFloat() / oh, matchHeightConstraintsFirst = true)
                        .clip(RoundedCornerShape(12.dp)).background(Color.Black)
                        .clickable { if (player.isPlaying) player.pause() else player.play() }
                ) {
                    AndroidView(
                        factory = { c -> SurfaceView(c).also { player.setVideoSurfaceView(it) } },
                        modifier = Modifier.fillMaxSize()
                    )
                    if (!playing) {
                        Box(
                            Modifier.align(Alignment.Center).size(56.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.45f)),
                            contentAlignment = Alignment.Center
                        ) { Icon(Icons.Default.PlayArrow, "Main", tint = Color.White, modifier = Modifier.size(34.dp)) }
                    }
                }
            }
            // ---- garis masa ----
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(fmtMs(posMs - spec.trimStartMs), color = Color.White, fontSize = 12.sp)
                Slider(
                    value = posMs.toFloat().coerceIn(spec.trimStartMs.toFloat(), spec.trimEndMs.toFloat()),
                    onValueChange = { player.seekTo(it.toLong()); posMs = it.toLong() },
                    valueRange = spec.trimStartMs.toFloat()..spec.trimEndMs.toFloat().coerceAtLeast(spec.trimStartMs + 1f),
                    modifier = Modifier.weight(1f).padding(horizontal = 8.dp)
                )
                Text(fmtMs(((spec.trimEndMs - spec.trimStartMs) / spec.speed).toLong()), color = Color.White, fontSize = 12.sp)
            }
            // ---- alat ----
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Tool.entries.forEach { t ->
                    FilterChip(tool == t, { tool = t }, { Text(t.label) })
                }
            }
            Column(
                Modifier.fillMaxWidth().heightIn(max = 300.dp).verticalScroll(rememberScrollState()).padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                when (tool) {
                    Tool.TRIM -> TrimPanel(path, spec, posMs, ::update)
                    Tool.AUDIO -> AudioPanel(spec, ::update)
                    Tool.SPEED -> SpeedPanel(spec, ::update)
                    Tool.TEXT -> TextPanel(spec, posMs, ::update)
                    Tool.SUB -> SubtitlePanel(path, spec, ::update)
                    Tool.OVERLAY -> OverlayPanel(spec, posMs, frames, ::update)
                    Tool.ZOOM -> ZoomPanel(spec, ::update)
                    Tool.CANVAS -> CanvasPanel(spec, ::update)
                    Tool.ADJUST -> AdjustPanel(spec, ::update)
                }
            }
        }
    }

    if (askLeave) {
        AlertDialog(
            onDismissRequest = { askLeave = false },
            title = { Text("Keluar tanpa simpan?") },
            text = { Text("Perubahan edit akan hilang.") },
            confirmButton = { TextButton(onClick = { askLeave = false; onClose() }) { Text("Keluar", color = Brand.Error) } },
            dismissButton = { TextButton(onClick = { askLeave = false }) { Text("Teruskan edit") } }
        )
    }
    if (saveAsk) {
        AlertDialog(
            onDismissRequest = { saveAsk = false },
            title = { Text("Simpan video") },
            text = { Text("Simpan sebagai video baru dalam Galeri, atau ganti video asal?") },
            confirmButton = { TextButton(onClick = { doExport(false) }) { Text("💾 Video baru") } },
            dismissButton = { TextButton(onClick = { doExport(true) }) { Text("♻️ Ganti asal", color = Brand.Orange) } }
        )
    }
    exporting?.let { p ->
        Dialog(onDismissRequest = {}, properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false)) {
            Column(
                Modifier.clip(RoundedCornerShape(24.dp)).background(Brand.Surface).padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("🎬", fontSize = 44.sp)
                Text("Sedang eksport… $p%", fontWeight = FontWeight.Bold)
                LinearProgressIndicator(progress = { p / 100f }, modifier = Modifier.width(220.dp))
                Text("Jangan tutup app.", fontSize = 12.sp, color = Brand.TextDim)
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Panel alat
// ---------------------------------------------------------------------------------------------

@Composable
private fun Label(t: String) = Text(t, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)

@Composable
private fun SliderRow(label: String, value: Float, range: ClosedFloatingPointRange<Float>, show: String, onChange: (Float) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = Color.White, fontSize = 13.sp, modifier = Modifier.width(92.dp))
        Slider(value = value.coerceIn(range), onValueChange = onChange, valueRange = range, modifier = Modifier.weight(1f))
        Text(show, color = Brand.TextDim, fontSize = 12.sp, modifier = Modifier.width(52.dp), textAlign = TextAlign.End)
    }
}

@Composable
private fun TrimPanel(path: String, spec: EditSpec, posMs: Long, update: ((EditSpec) -> EditSpec) -> Unit) {
    var thumbs by remember { mutableStateOf<List<Bitmap>>(emptyList()) }
    LaunchedEffect(path) { thumbs = withContext(Dispatchers.IO) { VideoEdit.thumbnails(path, 8, 120) } }
    Label("Potong video (seret hujung kiri & kanan)")
    Row(Modifier.fillMaxWidth().height(52.dp).clip(RoundedCornerShape(8.dp))) {
        thumbs.forEach { b ->
            Image(b.asImageBitmap(), null, Modifier.weight(1f).fillMaxHeight(), contentScale = ContentScale.Crop)
        }
    }
    RangeSlider(
        value = spec.trimStartMs.toFloat()..spec.trimEndMs.toFloat(),
        onValueChange = { r ->
            val a = r.start.toLong()
            val b = r.endInclusive.toLong()
            if (b - a >= 500) update { it.copy(trimStartMs = a, trimEndMs = b) }
        },
        valueRange = 0f..spec.durationMs.toFloat()
    )
    Text(
        "Mula ${fmtMs(spec.trimStartMs)} · Tamat ${fmtMs(spec.trimEndMs)} · Tempoh ${fmtMs(spec.trimEndMs - spec.trimStartMs)}",
        color = Brand.TextDim, fontSize = 12.sp
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = {
            if (spec.trimEndMs - posMs >= 500) update { it.copy(trimStartMs = posMs) }
        }) { Text("⇤ Mula di sini") }
        OutlinedButton(onClick = {
            if (posMs - spec.trimStartMs >= 500) update { it.copy(trimEndMs = posMs) }
        }) { Text("Tamat di sini ⇥") }
    }
    TextButton(onClick = { update { it.copy(trimStartMs = 0, trimEndMs = it.durationMs) } }) { Text("Set semula") }
}

@Composable
private fun AudioPanel(spec: EditSpec, update: ((EditSpec) -> EditSpec) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) scope.launch {
            val f = withContext(Dispatchers.IO) { copyToCache(ctx, uri, "music") }
            if (f != null) update { it.copy(musicPath = f.absolutePath) }
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Label("Senyapkan suara video")
        Spacer(Modifier.weight(1f))
        Switch(spec.mute, { m -> update { it.copy(mute = m) } })
    }
    if (!spec.mute) {
        SliderRow("Volum", spec.volume, 0f..2f, "${(spec.volume * 100).toInt()}%") { v -> update { it.copy(volume = v) } }
        if (spec.volume > 1f) Text("Volum lebih 100% hanya didengar selepas simpan.", color = Brand.TextDim, fontSize = 11.sp)
    }
    Label("Muzik latar")
    if (spec.musicPath == null) {
        OutlinedButton(onClick = { pick.launch("audio/*") }) { Text("🎵 Pilih muzik") }
    } else {
        Text("🎵 " + File(spec.musicPath).name, color = Color.White, fontSize = 12.sp)
        SliderRow("Volum muzik", spec.musicVolume, 0f..1.5f, "${(spec.musicVolume * 100).toInt()}%") { v -> update { it.copy(musicVolume = v) } }
        Row {
            TextButton(onClick = { pick.launch("audio/*") }) { Text("Tukar") }
            TextButton(onClick = { update { it.copy(musicPath = null) } }) { Text("Buang muzik", color = Brand.Error) }
        }
    }
}

@Composable
private fun SpeedPanel(spec: EditSpec, update: ((EditSpec) -> EditSpec) -> Unit) {
    Label("Kelajuan")
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f).forEach { s ->
            FilterChip(spec.speed == s, { update { it.copy(speed = s) } }, { Text("${s}x") })
        }
    }
    Text(
        "Tempoh akhir: ${fmtMs(((spec.trimEndMs - spec.trimStartMs) / spec.speed).toLong())}",
        color = Brand.TextDim, fontSize = 12.sp
    )
}

@Composable
private fun ZoomPanel(spec: EditSpec, update: ((EditSpec) -> EditSpec) -> Unit) {
    SliderRow("Zoom", spec.zoom, 1f..3f, String.format(Locale.US, "%.1fx", spec.zoom)) { v -> update { it.copy(zoom = v) } }
    if (spec.zoom > 1.01f) {
        SliderRow("Kiri ↔ Kanan", spec.panX, -1f..1f, "") { v -> update { it.copy(panX = v) } }
        SliderRow("Atas ↕ Bawah", spec.panY, -1f..1f, "") { v -> update { it.copy(panY = v) } }
    }
    TextButton(onClick = { update { it.copy(zoom = 1f, panX = 0f, panY = 0f) } }) { Text("Set semula") }
}

@Composable
private fun CanvasPanel(spec: EditSpec, update: ((EditSpec) -> EditSpec) -> Unit) {
    Label("Nisbah (potong untuk penuhkan)")
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf("asal" to "Asal", "9:16" to "9:16 TikTok", "1:1" to "1:1", "4:5" to "4:5", "16:9" to "16:9").forEach { (k, l) ->
            FilterChip(spec.aspect == k, { update { it.copy(aspect = k) } }, { Text(l) })
        }
    }
    Label("Putar & cermin")
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = { update { it.copy(rotate = (it.rotate + 90) % 360) } }) { Text("⟳ Putar 90° (${spec.rotate}°)") }
        OutlinedButton(onClick = { update { it.copy(flipH = !it.flipH) } }) { Text(if (spec.flipH) "⇋ Cermin: ON" else "⇋ Cermin") }
    }
}

@Composable
private fun AdjustPanel(spec: EditSpec, update: ((EditSpec) -> EditSpec) -> Unit) {
    Label("Penapis cepat")
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        FilterChip(false, { update { it.copy(brightness = 0f, contrast = 0f, saturation = 0f, bw = false) } }, { Text("Asal") })
        FilterChip(false, { update { it.copy(brightness = 0.08f, contrast = 0.08f, saturation = 10f, bw = false) } }, { Text("☀️ Terang") })
        FilterChip(false, { update { it.copy(brightness = 0f, contrast = 0.15f, saturation = 35f, bw = false) } }, { Text("🌈 Vivid") })
        FilterChip(false, { update { it.copy(brightness = 0.04f, contrast = -0.12f, saturation = -30f, bw = false) } }, { Text("🌫️ Pudar") })
        FilterChip(false, { update { it.copy(brightness = 0f, contrast = 0.1f, saturation = 0f, bw = true) } }, { Text("⚫ Hitam putih") })
    }
    SliderRow("Kecerahan", spec.brightness, -0.5f..0.5f, "${(spec.brightness * 200).toInt()}") { v -> update { it.copy(brightness = v) } }
    SliderRow("Kontras", spec.contrast, -0.5f..0.5f, "${(spec.contrast * 200).toInt()}") { v -> update { it.copy(contrast = v) } }
    SliderRow("Ketepuan", spec.saturation, -60f..60f, "${spec.saturation.toInt()}") { v -> update { it.copy(saturation = v) } }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Label("Hitam putih")
        Spacer(Modifier.weight(1f))
        Switch(spec.bw, { b -> update { it.copy(bw = b) } })
    }
}

private val TEXT_COLORS = listOf(AColor.WHITE, AColor.parseColor("#FFD54F"), AColor.BLACK, AColor.parseColor("#FF5252"), AColor.parseColor("#40C4FF"), AColor.parseColor("#69F0AE"))

@Composable
private fun TextPanel(spec: EditSpec, posMs: Long, update: ((EditSpec) -> EditSpec) -> Unit) {
    var editIdx by remember { mutableStateOf<Int?>(null) }
    OutlinedButton(onClick = {
        val start = posMs.coerceIn(spec.trimStartMs, spec.trimEndMs)
        val c = Caption("Teks anda", start, (start + 3000).coerceAtMost(spec.trimEndMs), pos = "mid", sizePct = 8)
        update { it.copy(captions = it.captions + c) }
        editIdx = spec.captions.size
    }) { Text("+ Tambah teks / caption") }
    if (spec.captions.isEmpty()) Text("Belum ada teks.", color = Brand.TextDim, fontSize = 12.sp)
    spec.captions.forEachIndexed { i, c ->
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Brand.Surface).clickable { editIdx = i }.padding(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(c.text, color = Color.White, fontSize = 13.sp, maxLines = 1)
                Text("${fmtMs(c.startMs)} – ${fmtMs(c.endMs)}", color = Brand.TextDim, fontSize = 11.sp)
            }
            TextButton(onClick = { update { s -> s.copy(captions = s.captions.filterIndexed { j, _ -> j != i }) } }) {
                Text("Padam", color = Brand.Error, fontSize = 12.sp)
            }
        }
    }
    editIdx?.let { i ->
        val c = spec.captions.getOrNull(i) ?: run { editIdx = null; return }
        CaptionEditor(c, spec, onDone = { editIdx = null }) { nc ->
            update { s -> s.copy(captions = s.captions.mapIndexed { j, o -> if (j == i) nc else o }) }
        }
    }
}

@Composable
private fun CaptionEditor(c: Caption, spec: EditSpec, onDone: () -> Unit, onChange: (Caption) -> Unit) {
    AlertDialog(
        onDismissRequest = onDone,
        title = { Text("Edit teks") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(c.text, { onChange(c.copy(text = it)) }, Modifier.fillMaxWidth(), label = { Text("Teks") }, minLines = 2)
                Text("Masa: ${fmtMs(c.startMs)} – ${fmtMs(c.endMs)}", fontSize = 12.sp)
                RangeSlider(
                    value = c.startMs.toFloat()..c.endMs.toFloat(),
                    onValueChange = { r -> if (r.endInclusive - r.start >= 300) onChange(c.copy(startMs = r.start.toLong(), endMs = r.endInclusive.toLong())) },
                    valueRange = spec.trimStartMs.toFloat()..spec.trimEndMs.toFloat()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("top" to "Atas", "mid" to "Tengah", "bot" to "Bawah").forEach { (k, l) ->
                        FilterChip(c.pos == k, { onChange(c.copy(pos = k)) }, { Text(l) })
                    }
                }
                Text("Saiz: ${c.sizePct}", fontSize = 12.sp)
                Slider(c.sizePct.toFloat(), { onChange(c.copy(sizePct = it.toInt())) }, valueRange = 3f..14f)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TEXT_COLORS.forEach { col ->
                        Box(
                            Modifier.size(30.dp).clip(CircleShape).background(Color(col))
                                .border(if (c.color == col) 3.dp else 1.dp, if (c.color == col) Brand.Violet else Color.Gray, CircleShape)
                                .clickable { onChange(c.copy(color = col)) }
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Latar kotak", Modifier.weight(1f)); Switch(c.box, { onChange(c.copy(box = it)) })
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Tebal", Modifier.weight(1f)); Switch(c.bold, { onChange(c.copy(bold = it)) })
                }
            }
        },
        confirmButton = { TextButton(onClick = onDone) { Text("Siap") } }
    )
}

@Composable
private fun SubtitlePanel(path: String, spec: EditSpec, update: ((EditSpec) -> EditSpec) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var msg by remember { mutableStateOf("") }
    var pos by remember { mutableStateOf("bot") }
    var size by remember { mutableStateOf(6) }
    var color by remember { mutableStateOf(AColor.WHITE) }
    var box by remember { mutableStateOf(true) }
    Label("Sari kata automatik (AI dengar suara dalam video)")
    GradientButton(if (busy) "Sedang mendengar…" else "✨ Jana sari kata", enabled = !busy, onClick = {
        if (!my.studiojana.net.ServerApi.activated.value) { my.studiojana.net.ServerApi.needLogin.value = true; return@GradientButton }
        busy = true
        msg = ""
        scope.launch {
            try {
                val segs = withContext(Dispatchers.IO) {
                    val a = File(ctx.cacheDir, "edit/sub_audio.m4a").apply { parentFile?.mkdirs() }
                    if (!VideoEdit.extractAudio(path, a, spec.trimStartMs, spec.trimEndMs)) throw Exception("Video tiada suara")
                    GeminiApi.transcribe(a)
                }
                if (segs.isEmpty()) msg = "Tiada percakapan dikesan."
                else {
                    val caps = segs.map { s ->
                        Caption(
                            s.text,
                            spec.trimStartMs + (s.start * 1000).toLong(),
                            (spec.trimStartMs + (s.end * 1000).toLong()).coerceAtMost(spec.trimEndMs),
                            pos = pos, sizePct = size, color = color, box = box
                        )
                    }
                    update { it.copy(captions = it.captions + caps) }
                    msg = "${caps.size} baris sari kata ditambah. Edit di tab 🔤 Teks."
                }
            } catch (e: Exception) {
                msg = e.message ?: "Gagal"
            }
            busy = false
        }
    })
    if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
    if (msg.isNotBlank()) Text(msg, color = Brand.TextDim, fontSize = 12.sp)
    Label("Gaya sari kata")
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf("top" to "Atas", "mid" to "Tengah", "bot" to "Bawah").forEach { (k, l) -> FilterChip(pos == k, { pos = k }, { Text(l) }) }
    }
    SliderRow("Saiz", size.toFloat(), 3f..12f, "$size") { size = it.toInt() }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TEXT_COLORS.forEach { col ->
            Box(
                Modifier.size(28.dp).clip(CircleShape).background(Color(col))
                    .border(if (color == col) 3.dp else 1.dp, if (color == col) Brand.Violet else Color.Gray, CircleShape)
                    .clickable { color = col }
            )
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) { Label("Latar kotak"); Spacer(Modifier.weight(1f)); Switch(box, { box = it }) }
    if (spec.captions.isNotEmpty()) {
        Row {
            TextButton(onClick = {
                update { s -> s.copy(captions = s.captions.map { it.copy(pos = pos, sizePct = size, color = color, box = box) }) }
            }) { Text("Guna gaya pada semua teks") }
            TextButton(onClick = { update { it.copy(captions = emptyList()) } }) { Text("Padam semua", color = Brand.Error) }
        }
    }
}

@Composable
private fun OverlayPanel(
    spec: EditSpec,
    posMs: Long,
    frames: MutableMap<String, OverlayFrames>,
    update: ((EditSpec) -> EditSpec) -> Unit,
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var sel by remember { mutableStateOf(if (spec.overlays.isEmpty()) -1 else 0) }
    var preparing by remember { mutableStateOf<Int?>(null) }
    fun add(uri: Uri, video: Boolean) {
        scope.launch {
            val f = withContext(Dispatchers.IO) { copyToCache(ctx, uri, if (video) "ovv" else "ovi") } ?: return@launch
            val start = posMs.coerceIn(spec.trimStartMs, spec.trimEndMs)
            val o = if (video) {
                val d = VideoEdit.durationMs(f.absolutePath).coerceAtLeast(500)
                val len = minOf(d, spec.trimEndMs - start).coerceAtLeast(500)
                Overlay(f.absolutePath, true, startMs = start, endMs = start + len, srcStartMs = 0, srcEndMs = len, srcDurMs = d)
            } else Overlay(f.absolutePath, false, startMs = start, endMs = (start + 3000).coerceAtMost(spec.trimEndMs))
            update { it.copy(overlays = it.overlays + o) }
            sel = spec.overlays.size
        }
    }
    val pickImg = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { it?.let { u -> add(u, false) } }
    val pickVid = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { it?.let { u -> add(u, true) } }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = { pickImg.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) { Text("+ Gambar") }
        OutlinedButton(onClick = { pickVid.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)) }) { Text("+ Video") }
    }
    if (spec.overlays.isEmpty()) {
        Text("Tambah logo, gambar produk atau video kecil di atas video.", color = Brand.TextDim, fontSize = 12.sp)
        return
    }
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        spec.overlays.forEachIndexed { i, o -> FilterChip(sel == i, { sel = i }, { Text((if (o.isVideo) "🎞️ " else "🖼️ ") + (i + 1)) }) }
    }
    val i = sel.coerceIn(0, spec.overlays.size - 1)
    val o = spec.overlays[i]
    fun set(n: Overlay) = update { s -> s.copy(overlays = s.overlays.mapIndexed { j, x -> if (j == i) n else x }) }

    // sediakan bingkai overlay video (debounce bila potongan berubah)
    if (o.isVideo) {
        LaunchedEffect(o.path, o.srcStartMs, o.srcEndMs) {
            delay(600)
            preparing = 0
            val fr = withContext(Dispatchers.IO) {
                OverlayFrames.extract(o.path, File(ctx.cacheDir, "edit/frames_" + File(o.path).nameWithoutExtension), o.srcStartMs, o.srcEndMs, 720) { p -> preparing = p }
            }
            frames[o.path] = fr
            preparing = null
        }
        preparing?.let { Text("Menyediakan overlay video… $it%", color = Brand.Orange, fontSize = 12.sp) }
    }

    SliderRow("Kiri ↔ Kanan", o.x, 0f..1f, "${(o.x * 100).toInt()}%") { set(o.copy(x = it)) }
    SliderRow("Atas ↕ Bawah", o.y, 0f..1f, "${(o.y * 100).toInt()}%") { set(o.copy(y = it)) }
    SliderRow("Saiz", o.sizePct.toFloat(), 10f..100f, "${o.sizePct}%") { set(o.copy(sizePct = it.toInt())) }
    SliderRow("Kelegapan", o.opacity, 0.1f..1f, "${(o.opacity * 100).toInt()}%") { set(o.copy(opacity = it)) }
    if (o.isVideo) {
        Label("Potong overlay video")
        RangeSlider(
            value = o.srcStartMs.toFloat()..o.srcEndMs.toFloat().coerceAtMost(o.srcDurMs.toFloat()),
            onValueChange = { r ->
                val a = r.start.toLong()
                val b = r.endInclusive.toLong()
                if (b - a >= 500) set(o.copy(srcStartMs = a, srcEndMs = b, endMs = (o.startMs + (b - a)).coerceAtMost(spec.trimEndMs)))
            },
            valueRange = 0f..o.srcDurMs.toFloat().coerceAtLeast(1f)
        )
        Text("Overlay: ${fmtMs(o.srcStartMs)} – ${fmtMs(o.srcEndMs)}", color = Brand.TextDim, fontSize = 12.sp)
        Label("Mula muncul pada")
        Slider(
            value = o.startMs.toFloat().coerceIn(spec.trimStartMs.toFloat(), spec.trimEndMs.toFloat()),
            onValueChange = { v ->
                val s = v.toLong()
                set(o.copy(startMs = s, endMs = (s + (o.srcEndMs - o.srcStartMs)).coerceAtMost(spec.trimEndMs)))
            },
            valueRange = spec.trimStartMs.toFloat()..spec.trimEndMs.toFloat()
        )
        Text("Muncul ${fmtMs(o.startMs)} – ${fmtMs(o.endMs)} (tanpa suara overlay)", color = Brand.TextDim, fontSize = 12.sp)
    } else {
        Label("Masa muncul")
        RangeSlider(
            value = o.startMs.toFloat()..o.endMs.toFloat().coerceAtMost(spec.trimEndMs.toFloat()),
            onValueChange = { r -> if (r.endInclusive - r.start >= 300) set(o.copy(startMs = r.start.toLong(), endMs = r.endInclusive.toLong())) },
            valueRange = spec.trimStartMs.toFloat()..spec.trimEndMs.toFloat()
        )
        Text("${fmtMs(o.startMs)} – ${fmtMs(o.endMs)}", color = Brand.TextDim, fontSize = 12.sp)
        TextButton(onClick = { set(o.copy(startMs = spec.trimStartMs, endMs = spec.trimEndMs)) }) { Text("Sepanjang video") }
    }
    TextButton(onClick = {
        frames.remove(o.path)
        update { s -> s.copy(overlays = s.overlays.filterIndexed { j, _ -> j != i }) }
        sel = (i - 1).coerceAtLeast(0)
    }) { Text("Padam overlay", color = Brand.Error) }
}
