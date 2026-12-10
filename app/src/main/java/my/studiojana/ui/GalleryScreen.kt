package my.studiojana.ui

import android.content.Context
import android.content.Intent
import android.widget.MediaController
import android.widget.VideoView
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.zIndex
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import coil.compose.AsyncImage
import android.widget.Toast
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import my.studiojana.data.GallerySaver
import my.studiojana.data.Kind
import my.studiojana.data.MediaItem
import my.studiojana.data.Status
import my.studiojana.work.Jobs
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GalleryScreen(all: List<MediaItem>) {
    val ctx = LocalContext.current
    var filter by rememberSaveable { mutableStateOf("all") }
    var catFilter by rememberSaveable { mutableStateOf("") }
    val cats = all.mapNotNull { it.options["category"] }.filter { it.isNotBlank() }.distinct().sorted()
    var viewingId by rememberSaveable { mutableStateOf<String?>(null) }
    var toDelete by remember { mutableStateOf<MediaItem?>(null) }
    var deleteMany by remember { mutableStateOf<List<MediaItem>?>(null) }
    var editing by remember { mutableStateOf<MediaItem?>(null) }
    val scope = rememberCoroutineScope()
    var saving by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf(setOf<String>()) }

    fun saveAll(targets: List<MediaItem>) {
        if (targets.isEmpty() || saving) return
        saving = true
        scope.launch {
            val ok = withContext(Dispatchers.IO) { targets.count { GallerySaver.save(ctx, it) } }
            saving = false
            val fail = targets.size - ok
            val msg = when {
                fail == 0 && ok == 1 -> "Disimpan ke galeri telefon (folder Studio Jana) ✅"
                fail == 0 -> "$ok fail disimpan ke galeri telefon ✅"
                else -> "$ok disimpan, $fail gagal"
            }
            Toast.makeText(ctx, msg, Toast.LENGTH_LONG).show()
        }
    }

    val list = all
        .filter { filter == "all" || it.kind == filter }
        .filter { catFilter.isBlank() || it.options["category"] == catFilter }
        .sortedByDescending { it.createdAt }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf("all" to "Semua (${all.size})", Kind.VIDEO to "Video", Kind.IMAGE to "Gambar").forEach { (v, t) ->
                FilterChip(selected = filter == v, onClick = { filter = v }, label = { Text(t) })
            }
        }
        if (cats.isNotEmpty()) {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(selected = catFilter.isBlank(), onClick = { catFilter = "" }, label = { Text("Semua kategori") })
                cats.forEach { c ->
                    FilterChip(selected = catFilter == c, onClick = { catFilter = c }, label = { Text(c) })
                }
            }
        }
        val unsaved = list.filter { it.status == Status.DONE && it.options["saved"] != "1" }
        if (unsaved.isNotEmpty()) {
            TextButton(
                onClick = { saveAll(unsaved) },
                enabled = !saving,
                modifier = Modifier.padding(horizontal = 4.dp)
            ) {
                if (saving) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                Text(if (saving) "  Menyimpan…" else "⬇  Simpan semua ke galeri telefon (${unsaved.size})")
            }
        }
        if (list.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
                Text(
                    "Belum ada hasil. Jana video atau gambar dulu — semuanya auto simpan di sini.",
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                contentPadding = PaddingValues(12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth().weight(1f)
            ) {
                items(list, key = { it.id }) { item ->
                    MediaCard(
                        item = item,
                        selected = item.id in selected,
                        onToggle = { selected = if (item.id in selected) selected - item.id else selected + item.id },
                        onOpen = { if (item.status == Status.DONE) viewingId = item.id },
                        onDelete = { toDelete = item },
                        onRetry = { Jobs.retry(ctx, item) },
                        onSave = { saveAll(listOf(item)) },
                        onShare = { share(ctx, item) },
                        onEdit = { editing = item }
                    )
                }
            }
        }
        val doneVideos = list.filter { it.isVideo && it.status == Status.DONE }
        val sel = all.filter { it.id in selected && it.status == Status.DONE }
        if (sel.isNotEmpty()) {
            SelectionBar(
                count = sel.size,
                allVideos = doneVideos.size,
                onSelectAll = { selected = selected + doneVideos.map { it.id } },
                onClear = { selected = emptySet() },
                onShare = { shareMany(ctx, sel) },
                onDelete = { deleteMany = sel },
                onTikTok = {
                    val vids = sel.filter { it.isVideo }
                    if (vids.isEmpty()) {
                        Toast.makeText(ctx, "Pilih video (bukan gambar) untuk draf TikTok", Toast.LENGTH_SHORT).show()
                    } else if (sendToTikTokDrafts(ctx, vids.map { it.id })) {
                        selected = emptySet()
                    }
                }
            )
        }
    }

    val viewing = all.firstOrNull { it.id == viewingId }
    if (viewing != null) {
        Viewer(
            viewing,
            onClose = { viewingId = null },
            onDelete = { toDelete = viewing },
            onSave = { saveAll(listOf(viewing)) },
            onTikTok = { if (sendToTikTokDrafts(ctx, listOf(viewing.id))) viewingId = null },
            onEdit = { editing = viewing; viewingId = null }
        )
    }
    editing?.let { e -> VideoEditorDialog(e) { editing = null } }

    deleteMany?.let { items ->
        AlertDialog(
            onDismissRequest = { deleteMany = null },
            icon = { Icon(Icons.Default.Delete, null, tint = MaterialTheme.colorScheme.error) },
            title = { Text("Padam ${items.size} fail?") },
            text = {
                Text(
                    "${items.count { it.isVideo }} video dan ${items.count { !it.isVideo }} gambar akan dibuang dari app secara kekal. " +
                        "Fail yang sudah disimpan ke galeri telefon tidak terjejas."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    items.forEach { Jobs.delete(ctx, it) }
                    selected = selected - items.map { it.id }.toSet()
                    deleteMany = null
                    Toast.makeText(ctx, "${items.size} fail dipadam", Toast.LENGTH_SHORT).show()
                }) { Text("Padam ${items.size}", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { deleteMany = null }) { Text("Batal") } }
        )
    }

    toDelete?.let { item ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text("Padam ${if (item.isVideo) "video" else "gambar"}?") },
            text = {
                Text(
                    if (item.isActive) "Masih sedang dijana. Padam akan batalkan proses ini."
                    else "Fail akan dibuang dari app secara kekal."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    if (viewingId == item.id) viewingId = null
                    Jobs.delete(ctx, item)
                    toDelete = null
                }) { Text("Padam", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { toDelete = null }) { Text("Batal") } }
        )
    }
}

@Composable
private fun MediaCard(
    item: MediaItem,
    selected: Boolean,
    onToggle: () -> Unit,
    onOpen: () -> Unit,
    onDelete: () -> Unit,
    onRetry: () -> Unit,
    onSave: () -> Unit,
    onShare: () -> Unit,
    onEdit: () -> Unit = {},
) {
    Card(
        Modifier.fillMaxWidth()
            .border(1.dp, if (selected) Brand.glowBorder else androidx.compose.ui.graphics.SolidColor(Brand.Outline), RoundedCornerShape(18.dp))
            .clickable(onClick = onOpen),
        shape = RoundedCornerShape(18.dp),
        colors = androidx.compose.material3.CardDefaults.cardColors(containerColor = Brand.Surface)
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(3f / 4f).background(Color(0xFF1E1E24))) {
            if (item.status == Status.DONE) {
                // tanda tick di bucu kanan atas untuk pilih
                Box(
                    Modifier.align(Alignment.TopEnd).padding(6.dp).size(30.dp).clip(CircleShape)
                        .background(if (selected) Brand.Cyan else Color.Black.copy(alpha = 0.45f))
                        .border(2.dp, Color.White, CircleShape)
                        .clickable(onClick = onToggle)
                        .zIndex(2f),
                    contentAlignment = Alignment.Center
                ) {
                    if (selected) Icon(Icons.Default.Check, "Dipilih", tint = Color.Black, modifier = Modifier.size(20.dp))
                }
                if (item.options["tiktok"] == "1") {
                    Text(
                        "✓ Draf TikTok",
                        color = Color.White,
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.align(Alignment.TopStart).padding(6.dp).zIndex(2f)
                            .clip(RoundedCornerShape(8.dp)).background(Color(0xCCFE2C55))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }
            when {
                item.status == Status.DONE && item.filePath != null -> {
                    AsyncImage(
                        model = File(item.filePath),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    if (item.isVideo) {
                        Box(
                            Modifier.align(Alignment.Center).size(44.dp).clip(CircleShape)
                                .background(Color.Black.copy(alpha = 0.55f)),
                            contentAlignment = Alignment.Center
                        ) { Icon(Icons.Default.PlayArrow, null, tint = Color.White) }
                        DurationBadge(item.filePath, Modifier.align(Alignment.BottomEnd).padding(6.dp))
                    }
                }
                item.status == Status.FAILED -> {
                    Column(
                        Modifier.fillMaxSize().padding(10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(Icons.Default.Warning, null, tint = Color(0xFFFF8A80))
                        Text(
                            item.error ?: "Gagal",
                            color = Color.White,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 5,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center
                        )
                        TextButton(onClick = onRetry) {
                            Icon(Icons.Default.Refresh, null, tint = Color.White)
                            Text(" Cuba lagi", color = Color.White)
                        }
                    }
                }
                else -> {
                    if (item.inputs.isNotEmpty()) {
                        AsyncImage(
                            model = File(item.inputs.first()),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                            alpha = 0.25f
                        )
                    }
                    Column(
                        Modifier.fillMaxSize().padding(10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        CircularProgressIndicator(color = Color.White)
                        Spacer(Modifier.size(8.dp))
                        Text(
                            item.progress ?: "Sedang dijana…",
                            color = Color.White,
                            style = MaterialTheme.typography.bodySmall,
                            textAlign = TextAlign.Center,
                            maxLines = 3
                        )
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(start = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                (if (item.isVideo) "🎬 " else "🖼️ ") +
                    (item.options["category"]?.takeIf { it.isNotBlank() }?.let { "[$it] " } ?: "") + item.prompt,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (item.status == Status.DONE) {
                if (item.isVideo) {
                    IconButton(onClick = onEdit, modifier = Modifier.size(34.dp)) {
                        Text("✂️", style = MaterialTheme.typography.titleMedium)
                    }
                }
                IconButton(onClick = onShare, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.Default.Share, "Kongsi", modifier = Modifier.size(20.dp))
                }
                IconButton(onClick = onSave, modifier = Modifier.size(36.dp)) {
                    if (item.options["saved"] == "1") {
                        Icon(Icons.Default.Check, "Sudah disimpan", tint = Brand.Cyan)
                    } else {
                        Text("⬇", style = MaterialTheme.typography.titleLarge, color = Brand.Cyan)
                    }
                }
            }
            IconButton(onClick = onDelete, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Default.Delete, "Padam", modifier = Modifier.size(20.dp))
            }
        }
    }
}

/** Bar bawah bila ada kad dipilih: Kongsi semua / Simpan ke draf TikTok. */
@Composable
private fun SelectionBar(
    count: Int,
    allVideos: Int,
    onSelectAll: () -> Unit,
    onClear: () -> Unit,
    onShare: () -> Unit,
    onTikTok: () -> Unit,
    onDelete: () -> Unit,
) {
    Surface(color = MaterialTheme.colorScheme.surfaceVariant, tonalElevation = 4.dp) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("$count dipilih", style = MaterialTheme.typography.titleSmall)
                // Padam diletak jauh dari butang Draf TikTok (kanan bawah) supaya tidak tertekan
                TextButton(onClick = onDelete) {
                    Icon(Icons.Default.Delete, null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.error)
                    Text(" Padam", color = MaterialTheme.colorScheme.error)
                }
                Spacer(Modifier.weight(1f))
                if (count < allVideos) TextButton(onClick = onSelectAll) { Text("Pilih semua video") }
                TextButton(onClick = onClear) { Text("Batal") }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                androidx.compose.material3.OutlinedButton(onClick = onShare, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Default.Share, null, modifier = Modifier.size(18.dp))
                    Text("  Kongsi")
                }
                androidx.compose.material3.Button(
                    onClick = onTikTok,
                    modifier = Modifier.weight(1.4f),
                    colors = androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = Color(0xFFFE2C55))
                ) { Text("⬆ Draf TikTok (auto)", color = Color.White) }
            }
        }
    }
}

@Composable
private fun Viewer(
    item: MediaItem,
    onClose: () -> Unit,
    onDelete: () -> Unit,
    onSave: () -> Unit,
    onTikTok: () -> Unit,
    onEdit: () -> Unit = {},
) {
    val ctx = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val path = item.filePath ?: return
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = Color.Black) {
            Column(Modifier.fillMaxSize().safeDrawingPadding()) {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    if (item.isVideo) {
                        AndroidView(
                            factory = { c ->
                                VideoView(c).apply {
                                    val mc = MediaController(c)
                                    mc.setAnchorView(this)
                                    setMediaController(mc)
                                    setVideoPath(path)
                                    setOnPreparedListener { mp ->
                                        mp.isLooping = true
                                        start()
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                    } else {
                        AsyncImage(
                            model = File(path),
                            contentDescription = null,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
                Text(
                    item.prompt,
                    color = Color.White,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                        .clickable { clipboard.setText(AnnotatedString(item.prompt)) }
                )
                if (item.isVideo) CaptionBox(item, onTikTok)
                Row(
                    Modifier.fillMaxWidth().padding(8.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    TextButton(onClick = onSave) {
                        Text(
                            if (item.options["saved"] == "1") "✓ Disimpan" else "⬇ Simpan",
                            color = Brand.Cyan
                        )
                    }
                    if (item.isVideo) TextButton(onClick = onEdit) { Text("✂️ Edit", color = Color.White) }
                    TextButton(onClick = { share(ctx, item) }) {
                        Icon(Icons.Default.Share, null, tint = Color.White)
                        Text(" Kongsi", color = Color.White)
                    }
                    TextButton(onClick = onDelete) {
                        Icon(Icons.Default.Delete, null, tint = Color(0xFFFF8A80))
                        Text(" Padam", color = Color(0xFFFF8A80))
                    }
                    TextButton(onClick = onClose) {
                        Icon(Icons.Default.Close, "Tutup", tint = Color.White)
                    }
                }
            }
        }
    }
}

private fun share(ctx: Context, item: MediaItem) {
    val f = File(item.filePath ?: return)
    if (!f.exists()) return
    val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".files", f)
    val send = Intent(Intent.ACTION_SEND)
        .setType(if (item.isVideo) "video/mp4" else "image/*")
        .putExtra(Intent.EXTRA_STREAM, uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    ctx.startActivity(Intent.createChooser(send, "Kongsi"))
}


/** Caption + hashtag (Gemini) untuk TikTok — boleh salin atau jana semula. */
@Composable
private fun CaptionBox(item: MediaItem, onTikTok: () -> Unit) {
    val ctx = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    val cap = item.options["caption"].orEmpty()
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        if (cap.isNotBlank()) {
            Text(
                cap,
                color = Color(0xFFB4F0FF),
                style = MaterialTheme.typography.bodySmall,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.clickable {
                    clipboard.setText(AnnotatedString(cap))
                    Toast.makeText(ctx, "Caption disalin", Toast.LENGTH_SHORT).show()
                }
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(enabled = !busy, onClick = {
                busy = true
                scope.launch {
                    try {
                        val c = withContext(Dispatchers.IO) {
                            my.studiojana.net.GeminiApi.caption(
                                item.inputs.map { File(it) }.filter { it.exists() },
                                item.prompt, item.options["category"].orEmpty()
                            )
                        }
                        my.studiojana.data.Library.update(item.id) { it.copy(options = it.options + ("caption" to c)) }
                    } catch (e: Exception) {
                        Toast.makeText(ctx, e.message ?: "Gagal jana caption", Toast.LENGTH_LONG).show()
                    }
                    busy = false
                }
            }) {
                if (busy) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                Text(if (cap.isBlank()) " ✨ Jana caption & hashtag" else " ✨ Jana semula", color = Brand.Cyan)
            }
            TextButton(onClick = onTikTok) { Text("⬆ Draf TikTok", color = Color(0xFFFE2C55)) }
        }
    }
}

private fun shareMany(ctx: Context, items: List<MediaItem>) {
    val uris = ArrayList(items.mapNotNull { it.filePath?.let { p -> File(p) }?.takeIf { f -> f.exists() } }
        .map { FileProvider.getUriForFile(ctx, ctx.packageName + ".files", it) })
    if (uris.isEmpty()) return
    if (uris.size == 1) {
        share(ctx, items.first())
        return
    }
    val allVideo = items.all { it.isVideo }
    val allImage = items.none { it.isVideo }
    val send = Intent(Intent.ACTION_SEND_MULTIPLE)
        .setType(if (allVideo) "video/*" else if (allImage) "image/*" else "*/*")
        .putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    ctx.startActivity(Intent.createChooser(send, "Kongsi ${uris.size} fail"))
}

/** Hantar video ke draf TikTok melalui servis Accessibility (sama dengan tab Hot). */
private fun sendToTikTokDrafts(ctx: Context, ids: List<String>): Boolean {
    val svc = my.studiojana.hot.RankingService.instance
    if (svc == null) {
        Toast.makeText(
            ctx,
            "Hidupkan Accessibility \"Studio Jana · Produk Hot\" dulu (tab Hot > Hidupkan)",
            Toast.LENGTH_LONG
        ).show()
        return false
    }
    Toast.makeText(ctx, "Menyimpan ${ids.size} video ke draf TikTok… jangan sentuh telefon", Toast.LENGTH_LONG).show()
    svc.uploadDrafts(ids)
    return true
}
