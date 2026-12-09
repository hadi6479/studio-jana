package my.studiojana.ui

import android.media.MediaMetadataRetriever
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.core.animateFloat
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import my.studiojana.data.MediaItem
import my.studiojana.data.Saved
import my.studiojana.data.Status
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/** Skrin Utama: banner, jalan pintas, projek terkini. */
@Composable
fun HomeScreen(
    items: List<MediaItem>,
    onVideo: () -> Unit,
    onImage: () -> Unit,
    onGallery: () -> Unit,
    onHot: () -> Unit,
    onSettings: () -> Unit,
    onEarn: () -> Unit = {},
) {
    var showCats by remember { mutableStateOf(false) }
    val done = items.filter { it.status == Status.DONE && it.filePath != null }.sortedByDescending { it.createdAt }
    val active = items.count { it.isActive }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // ---- kepala ----
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(Brand.gradient),
                contentAlignment = Alignment.Center
            ) { Icon(Icons.Default.PlayArrow, null, tint = Color.White, modifier = Modifier.size(28.dp)) }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("Studio Jana", fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Text("Jana Gambar & Video AI", style = MaterialTheme.typography.bodySmall, color = Brand.TextDim)
            }
            AccountChip()
            Spacer(Modifier.width(8.dp))
            Box(
                Modifier.size(42.dp).clip(CircleShape).background(Brand.gradient).clickable(onClick = onSettings),
                contentAlignment = Alignment.Center
            ) { Icon(Icons.Default.Settings, "Tetapan", tint = Color.White) }
        }

        // ---- banner utama ----
        Box(
            Modifier.fillMaxWidth().height(170.dp).clip(RoundedCornerShape(26.dp))
                .background(Brand.heroGradient)
                .border(1.5.dp, Brand.glowBorder, RoundedCornerShape(26.dp))
                .clickable(onClick = onVideo)
        ) {
            Box(
                Modifier.align(Alignment.BottomEnd).size(200.dp).padding(start = 40.dp, top = 40.dp)
                    .clip(CircleShape).background(Color.White.copy(alpha = 0.06f))
            )
            val latest = done.firstOrNull()
            Box(
                Modifier.align(Alignment.CenterEnd).padding(end = 14.dp).size(width = 110.dp, height = 140.dp)
                    .clip(RoundedCornerShape(18.dp)).background(Color.Black.copy(alpha = 0.25f))
                    .border(2.dp, Color.White.copy(alpha = 0.35f), RoundedCornerShape(18.dp)),
                contentAlignment = Alignment.Center
            ) {
                if (latest != null) {
                    AsyncImage(
                        model = File(latest.filePath!!), contentDescription = null,
                        contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()
                    )
                } else Text("🎬", fontSize = 48.sp)
            }
            Column(Modifier.align(Alignment.CenterStart).padding(start = 20.dp, end = 140.dp)) {
                Text("Jana Video AI\nDengan Mudah", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold, lineHeight = 28.sp)
                Spacer(Modifier.height(10.dp))
                Box(
                    Modifier.clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.2f))
                        .padding(horizontal = 14.dp, vertical = 6.dp)
                ) { Text("Mula sekarang ›", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 13.sp) }
            }
        }

        // ---- jalan pintas ----
        Row(Modifier.height(androidx.compose.foundation.layout.IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Tile("🎬", "Jana Video AI", "Gambar → Video", Brand.tile(Color(0xFF7C3AED), Color(0xFFA855F7)), Modifier.weight(1f), onVideo)
            Tile("🖼️", "Jana Gambar AI", "Nano Banana Pro", Brand.tile(Color(0xFF2563EB), Color(0xFF38BDF8)), Modifier.weight(1f), onImage)
            Tile("🗂️", "Galeri", "Koleksi hasil", Brand.tile(Color(0xFF0D9488), Color(0xFF2DD4BF)), Modifier.weight(1f), onGallery)
            Tile("🏷️", "Kategori", "Urus kategori", Brand.tile(Color(0xFFEA580C), Color(0xFFFBBF24)), Modifier.weight(1f)) { showCats = true }
        }

        // ---- ringkasan ----
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            InfoPill("🎬 ${done.count { it.isVideo }} video")
            InfoPill("🖼️ ${done.count { !it.isVideo }} gambar")
            if (active > 0) InfoPill("⏳ $active sedang dijana")
        }

        // ---- earn koin (roda) ----
        run {
            val t = androidx.compose.animation.core.rememberInfiniteTransition(label = "earn")
            val spin by t.animateFloat(
                0f, 360f,
                androidx.compose.animation.core.infiniteRepeatable(androidx.compose.animation.core.tween(4000, easing = androidx.compose.animation.core.LinearEasing)),
                label = "spin"
            )
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp))
                    .background(Brand.tile(Color(0xFF4C1D95), Color(0xFFBE185D)))
                    .border(1.dp, Brand.glowBorder, RoundedCornerShape(20.dp))
                    .clickable(onClick = onEarn).padding(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("🎡", fontSize = 30.sp, modifier = Modifier.graphicsLayer { rotationZ = spin })
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Earn koin percuma", fontWeight = FontWeight.Bold, color = Color.White)
                    Text("Pusing roda setiap hari · hari ke-5 berpeluang 5 koin", style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.85f))
                }
                Text("›", fontSize = 24.sp, color = Color.White)
            }
        }

        // ---- produk hot ----
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp))
                .background(Brand.tile(Color(0xFF3B1D12), Color(0xFF5B2A12)))
                .border(1.dp, Brand.Orange.copy(alpha = 0.6f), RoundedCornerShape(20.dp))
                .clickable(onClick = onHot).padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("🔥", fontSize = 28.sp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("Produk Hot TikTok Shop", fontWeight = FontWeight.Bold)
                Text("Senarai produk paling laris + pautan affiliate", style = MaterialTheme.typography.bodySmall, color = Brand.TextDim)
            }
            Text("›", fontSize = 24.sp, color = Brand.Orange)
        }

        // ---- projek terkini ----
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("▶ ", color = Brand.Pink, fontWeight = FontWeight.Bold)
            Text("Projek Terkini", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            TextButton(onClick = onGallery) { Text("Lihat Semua ›", color = Brand.Purple) }
        }
        if (done.isEmpty()) {
            Text(
                "Belum ada projek. Tekan Jana Video AI untuk mula.",
                style = MaterialTheme.typography.bodySmall, color = Brand.TextDim
            )
        } else {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(done.take(12), key = { it.id }) { item -> RecentCard(item, onGallery) }
            }
        }
        Spacer(Modifier.height(8.dp))
    }

    if (showCats) CategoryManager(items) { showCats = false }
}

@Composable
private fun Tile(emoji: String, title: String, sub: String, bg: Brush, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier.fillMaxHeight().heightIn(min = 120.dp).clip(RoundedCornerShape(18.dp)).background(bg)
            .border(1.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(18.dp))
            .clickable(onClick = onClick).padding(horizontal = 6.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(emoji, fontSize = 30.sp)
        Spacer(Modifier.height(6.dp))
        Text(title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp, maxLines = 2, lineHeight = 14.sp,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        Spacer(Modifier.height(2.dp))
        Text(sub, color = Color.White.copy(alpha = 0.85f), fontSize = 10.sp, lineHeight = 12.sp, maxLines = 2,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    }
}

@Composable
private fun RecentCard(item: MediaItem, onClick: () -> Unit) {
    Box(
        Modifier.size(width = 170.dp, height = 120.dp).clip(RoundedCornerShape(18.dp))
            .background(Brand.Surface2).border(1.dp, Brand.Outline, RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
    ) {
        AsyncImage(
            model = File(item.filePath!!), contentDescription = null,
            contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()
        )
        if (item.isVideo) {
            Box(
                Modifier.align(Alignment.Center).size(36.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.5f)),
                contentAlignment = Alignment.Center
            ) { Icon(Icons.Default.PlayArrow, null, tint = Color.White) }
            DurationBadge(item.filePath, Modifier.align(Alignment.BottomEnd).padding(6.dp))
        }
        item.options["category"]?.takeIf { it.isNotBlank() }?.let {
            Text(
                it, color = Color.White, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.align(Alignment.TopStart).padding(6.dp)
                    .clip(RoundedCornerShape(8.dp)).background(Color.Black.copy(alpha = 0.55f))
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            )
        }
    }
}

private val durCache = ConcurrentHashMap<String, String>()

/** Lencana tempoh video (cth 00:15). */
@Composable
fun DurationBadge(path: String, modifier: Modifier = Modifier) {
    val text by produceState(durCache[path] ?: "", path) {
        if (value.isBlank()) {
            value = withContext(Dispatchers.IO) {
                try {
                    val r = MediaMetadataRetriever()
                    r.setDataSource(path)
                    val ms = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                    r.release()
                    val s = (ms / 1000).toInt()
                    "%02d:%02d".format(s / 60, s % 60).also { durCache[path] = it }
                } catch (e: Exception) {
                    ""
                }
            }
        }
    }
    if (text.isNotBlank()) {
        Text(
            text, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
            modifier = modifier.clip(RoundedCornerShape(8.dp)).background(Color.Black.copy(alpha = 0.6f))
                .padding(horizontal = 6.dp, vertical = 2.dp)
        )
    }
}

/** Urus kategori: lihat bilangan hasil, tambah & padam. */
@Composable
private fun CategoryManager(items: List<MediaItem>, onDismiss: () -> Unit) {
    val cats by Saved.categories.collectAsStateWithLifecycle()
    var newName by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Kategori") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        newName, { newName = it }, Modifier.weight(1f),
                        label = { Text("Kategori baru") }, singleLine = true
                    )
                    TextButton(onClick = {
                        if (newName.isNotBlank()) Saved.addCategory(newName.trim())
                        newName = ""
                    }) { Text("Tambah") }
                }
                if (cats.isEmpty()) Text("Belum ada kategori.", style = MaterialTheme.typography.bodySmall)
                cats.forEach { c ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("🏷️ $c", modifier = Modifier.weight(1f))
                        Text(
                            "${items.count { it.options["category"] == c }} hasil",
                            style = MaterialTheme.typography.bodySmall, color = Brand.TextDim
                        )
                        IconButton(onClick = { Saved.removeCategory(c) }) {
                            Icon(Icons.Default.Delete, "Padam", tint = Brand.Error)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Tutup") } }
    )
}
