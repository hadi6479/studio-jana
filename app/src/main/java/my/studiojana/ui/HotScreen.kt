package my.studiojana.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import my.studiojana.hot.HotProduct
import my.studiojana.hot.HotStore
import my.studiojana.hot.RankingService
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val TIKTOK_PKGS = listOf("com.ss.android.ugc.trill", "com.zhiliaoapp.musically")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HotScreen() {
    var mode by rememberSaveable { mutableStateOf("rank") }
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            FilterChip(selected = mode == "rank", onClick = { mode = "rank" }, label = { Text("🏆 Ranking") })
            FilterChip(selected = mode == "api", onClick = { mode = "api" }, label = { Text("🔎 Carian") })
            FilterChip(selected = mode == "phone", onClick = { mode = "phone" }, label = { Text("📱 Mod telefon") })
        }
        Box(Modifier.weight(1f)) {
            when (mode) {
                "rank" -> HotRankScreen()
                "api" -> HotApiScreen()
                else -> HotPhoneScreen()
            }
        }
    }
}

@Composable
private fun HotPhoneScreen() {
    val ctx = LocalContext.current
    val items by HotStore.items.collectAsStateWithLifecycle()
    val status by HotStore.status.collectAsStateWithLifecycle()
    val running by HotStore.running.collectAsStateWithLifecycle()
    var enabled by remember { mutableStateOf(isServiceEnabled(ctx)) }
    var showHelp by remember { mutableStateOf(false) }
    var filter by rememberSaveable { mutableStateOf("") }
    var confirmClear by remember { mutableStateOf(false) }

    // semak semula status Accessibility bila kembali ke app
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val obs = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_RESUME) enabled = isServiceEnabled(ctx)
        }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }

    val cats = items.map { it.category }.distinct()
    val groups = cats.filter { filter.isBlank() || it == filter }
        .map { c -> c to items.filter { it.category == c }.sortedByDescending { it.sold } }

    LazyColumn(
        Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Spacer(Modifier.height(8.dp))
            OutlinedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionTitle("Produk hot sale · Rumah & dapur")
                    Text(
                        "Tekan Start — app akan buka TikTok sendiri, pergi ke Product ranking dan kumpul produk " +
                            "hot kategori Rumah & dapur. Jangan sentuh telefon semasa mengumpul (10–20 minit).",
                        style = MaterialTheme.typography.bodySmall
                    )
                    if (!enabled) {
                        Text(
                            "Accessibility untuk Studio Jana belum dihidupkan.",
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { showHelp = true }) { Text("Hidupkan") }
                        }
                    } else {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(enabled = !running, onClick = { start(ctx) }) { Text("Start") }
                            if (HotStore.dumpFile.exists() || HotStore.logFile.exists()) {
                                OutlinedButton(onClick = { shareDump(ctx) }) { Text("Kongsi log") }
                            }
                        }
                    }
                    if (status.isNotBlank()) {
                        Text(status, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }

        if (cats.isNotEmpty()) {
            item {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "${items.size} produk · dikemas kini ${fmt(items.maxOf { it.time })}",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = { confirmClear = true }) { Text("Padam semua") }
                }
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FilterChip(selected = filter.isBlank(), onClick = { filter = "" }, label = { Text("Semua") })
                    cats.forEach { c ->
                        FilterChip(selected = filter == c, onClick = { filter = c }, label = { Text(c) })
                    }
                }
            }
        }

        groups.forEach { (cat, list) ->
            item(key = "h_$cat") {
                Text(
                    "$cat (${list.size})",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(top = 6.dp)
                )
            }
            itemsIndexed(list, key = { i, _ -> "p_${cat}_$i" }) { _, p -> ProductCard(p) }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }

    if (showHelp) {
        AlertDialog(
            onDismissRequest = { showHelp = false },
            title = { Text("Hidupkan Accessibility") },
            text = {
                Text(
                    "1. Tekan Buka Tetapan.\n" +
                        "2. Cari \"Studio Jana · Produk Hot\" (biasanya di bawah App dimuat turun / Installed apps) dan hidupkan.\n\n" +
                        "Kalau suis kelabu / \"Tetapan terhad\": pergi Tetapan > Apl > Studio Jana > ⋮ (atas kanan) > " +
                        "Benarkan tetapan terhad, kemudian cuba lagi.\n\n" +
                        "App hanya mengawal TikTok bila anda tekan Mula pada bar terapung."
                )
            },
            confirmButton = {
                Button(onClick = {
                    showHelp = false
                    ctx.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }) { Text("Buka Tetapan") }
            },
            dismissButton = { TextButton(onClick = { showHelp = false }) { Text("Batal") } }
        )
    }
    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Padam semua produk?") },
            confirmButton = {
                TextButton(onClick = { HotStore.clearAll(); filter = ""; confirmClear = false }) { Text("Padam") }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Batal") } }
        )
    }
}

@Composable
private fun ProductCard(p: HotProduct) {
    val ctx = LocalContext.current
    Card(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
            AsyncImage(
                model = p.image.takeIf { it.isNotBlank() }?.let { File(it) },
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(84.dp).clip(RoundedCornerShape(10.dp))
            )
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    p.name.ifBlank { p.subcategory.ifBlank { "Produk" } },
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (p.subcategory.isNotBlank()) {
                    Text(p.subcategory, style = MaterialTheme.typography.labelSmall)
                }
                Text(
                    "🔥 ${p.soldText.ifBlank { "-" }}",
                    style = MaterialTheme.typography.bodySmall
                )
                Text(
                    p.earn,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (p.link.isNotBlank()) {
                        Button(onClick = { openLink(ctx, p.link) }) { Text("Buka di TikTok") }
                        TextButton(onClick = {
                            ctx.getSystemService(ClipboardManager::class.java)
                                .setPrimaryClip(ClipData.newPlainText("link", p.link))
                            Toast.makeText(ctx, "Pautan disalin", Toast.LENGTH_SHORT).show()
                        }) { Text("Salin") }
                    } else {
                        OutlinedButton(onClick = { searchTikTok(ctx, p) }) { Text("Cari di TikTok") }
                    }
                }
            }
        }
    }
}

private fun fmt(t: Long) = SimpleDateFormat("d MMM, h:mm a", Locale("ms", "MY")).format(Date(t))

fun isServiceEnabled(ctx: Context): Boolean {
    if (RankingService.instance != null) return true
    val want = ComponentName(ctx, RankingService::class.java).flattenToString()
    val list = Settings.Secure.getString(ctx.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
    return list.split(':').any { it.equals(want, ignoreCase = true) }
}

private fun start(ctx: Context) {
    val svc = RankingService.instance
    if (svc != null) {
        // app sendiri buka TikTok > Product ranking dan terus mula mengumpul
        HotStore.status.value = "Memulakan…"
        svc.autoRun()
        return
    }
    HotStore.status.value = "Masuk ke Product ranking, kemudian tekan Mula."
    HotStore.armed.value = true
    val launch = TIKTOK_PKGS.firstNotNullOfOrNull { ctx.packageManager.getLaunchIntentForPackage(it) }
    if (launch == null) {
        Toast.makeText(ctx, "App TikTok tidak dijumpai", Toast.LENGTH_LONG).show()
        return
    }
    ctx.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

private fun openLink(ctx: Context, link: String) {
    val uri = Uri.parse(link)
    val intent = Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    // cuba buka terus dalam app TikTok
    for (pkg in TIKTOK_PKGS) {
        try {
            ctx.startActivity(Intent(intent).setPackage(pkg))
            return
        } catch (_: Exception) {
        }
    }
    try {
        ctx.startActivity(intent)
    } catch (_: Exception) {
        Toast.makeText(ctx, "Tidak dapat buka pautan", Toast.LENGTH_SHORT).show()
    }
}

/** Tiada pautan: salin nama produk dan buka TikTok — tampal dalam carian Shop. */
private fun searchTikTok(ctx: Context, p: HotProduct) {
    val q = p.name.ifBlank { p.subcategory }
    if (q.isBlank()) return
    ctx.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("produk", q))
    Toast.makeText(ctx, "Nama produk disalin — tampal dalam carian TikTok Shop", Toast.LENGTH_LONG).show()
    val launch = TIKTOK_PKGS.firstNotNullOfOrNull { ctx.packageManager.getLaunchIntentForPackage(it) } ?: return
    ctx.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

private fun shareDump(ctx: Context) {
    // gabung log langkah + dump skrin dalam satu fail
    val f = java.io.File(HotStore.dumpFile.parentFile, "laporan.txt")
    val parts = listOf(HotStore.logFile, HotStore.dumpFile).filter { it.exists() }
    if (parts.isEmpty()) return
    f.writeText(parts.joinToString("\n\n") { "===== ${it.name} =====\n" + it.readText() })
    val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".files", f)
    val send = Intent(Intent.ACTION_SEND)
        .setType("text/plain")
        .putExtra(Intent.EXTRA_STREAM, uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    ctx.startActivity(Intent.createChooser(send, "Kongsi dump").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}
