package my.studiojana.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import my.studiojana.net.HotProduct
import my.studiojana.net.ServerApi
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private fun soldText(n: Long): String = when {
    n >= 1_000_000 -> String.format(Locale.US, "%.1fJ", n / 1_000_000.0)
    n >= 1_000 -> String.format(Locale.US, "%.1fK", n / 1_000.0)
    else -> n.toString()
}

private fun rm(v: Double?): String = if (v == null) "" else "RM" + String.format(Locale.US, "%.2f", v)

/** Carian produk hot TikTok Shop Malaysia melalui server (Scrapier), disusun ikut jualan terkini. */
@Composable
fun HotApiScreen() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    val signed by ServerApi.activated.collectAsStateWithLifecycle()
    var on by remember { mutableStateOf<Boolean?>(null) }
    var keywords by remember { mutableStateOf<List<String>>(emptyList()) }
    var q by rememberSaveable { mutableStateOf("") }
    var current by rememberSaveable { mutableStateOf("") }
    var products by remember { mutableStateOf<List<HotProduct>>(emptyList()) }
    var cursor by remember { mutableStateOf("") }
    var at by remember { mutableStateOf(0L) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        runCatching { withContext(Dispatchers.IO) { ServerApi.hotConfig() } }
            .onSuccess { on = it.on; keywords = it.keywords }
            .onFailure { on = false; error = it.message ?: "Gagal" }
    }

    fun search(term: String, more: Boolean = false) {
        if (!signed) { ServerApi.needLogin.value = true; return }
        val t = term.trim()
        if (t.isBlank() || busy) return
        focus.clearFocus()
        busy = true
        error = ""
        if (!more) { current = t; products = emptyList(); cursor = "" }
        scope.launch {
            try {
                val r = withContext(Dispatchers.IO) { ServerApi.hotSearch(t, if (more) cursor else "") }
                products = if (more) products + r.products else r.products
                cursor = r.nextCursor
                at = r.at
                if (r.products.isEmpty() && !more) error = "Tiada produk dijumpai untuk \"$t\"."
            } catch (e: Exception) {
                error = e.message ?: "Gagal"
            }
            busy = false
        }
    }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Cari produk paling laris di TikTok Shop Malaysia (disusun ikut jualan terkini). Tak perlu buka TikTok.",
                    fontSize = 12.sp, color = Brand.TextDim
                )
                if (on == false) {
                    Text("Carian pantas belum diaktifkan admin. Guna 📱 Mod telefon.", color = Brand.Orange, fontSize = 13.sp)
                }
                if (keywords.isNotEmpty()) {
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        keywords.forEach { k ->
                            FilterChip(current == k, { q = k; search(k) }, { Text(k) }, enabled = on != false)
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        q, { q = it }, Modifier.weight(1f),
                        label = { Text("Kata kunci (cth sarung sofa)") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { search(q) })
                    )
                    Spacer(Modifier.width(8.dp))
                    GradientButton("Cari", enabled = !busy && q.isNotBlank() && on != false, onClick = { search(q) }, modifier = Modifier.width(92.dp))
                }
                if (current.isNotBlank() && products.isNotEmpty()) {
                    Text(
                        "\"$current\" · ${products.size} produk" +
                            (if (at > 0) " · data ${SimpleDateFormat("d MMM, h:mm a", Locale("ms", "MY")).format(Date(at))}" else ""),
                        fontSize = 12.sp, color = Brand.TextDim
                    )
                }
                if (error.isNotBlank()) Text(error, color = Brand.Error, fontSize = 13.sp)
            }
        }
        itemsIndexed(products, key = { i, p -> "${p.id}_$i" }) { i, p -> HotApiCard(i + 1, p) }
        item {
            when {
                busy -> Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                cursor.isNotBlank() && products.isNotEmpty() ->
                    OutlinedButton(onClick = { search(current, more = true) }, modifier = Modifier.fillMaxWidth()) { Text("Muat lagi") }
                else -> {}
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

/** Ranking produk paling laris ikut kategori (Nexscope / FastMoss). */
@Composable
fun HotRankScreen() {
    val scope = rememberCoroutineScope()
    val signed by ServerApi.activated.collectAsStateWithLifecycle()
    var cfg by remember { mutableStateOf<my.studiojana.net.HotConfig?>(null) }
    var cat by rememberSaveable { mutableStateOf("") }
    var main by rememberSaveable { mutableStateOf("") }
    var period by rememberSaveable { mutableStateOf("week") }
    var products by remember { mutableStateOf<List<HotProduct>>(emptyList()) }
    var page by remember { mutableStateOf(1) }
    var more by remember { mutableStateOf(false) }
    var date by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var loadedKey by rememberSaveable { mutableStateOf("") }

    LaunchedEffect(Unit) {
        runCatching { withContext(Dispatchers.IO) { ServerApi.hotConfig() } }
            .onSuccess {
                cfg = it
                if (cat.isBlank()) {
                    val first = it.categories.firstOrNull { c -> c.parent.isBlank() }
                    main = first?.label.orEmpty()
                    cat = first?.value.orEmpty()
                }
            }
            .onFailure { error = it.message ?: "Gagal" }
    }

    fun load(next: Boolean = false) {
        if (!signed) { ServerApi.needLogin.value = true; return }
        if (busy) return
        val pg = if (next) page + 1 else 1
        busy = true
        error = ""
        if (!next) products = emptyList()
        scope.launch {
            try {
                val r = withContext(Dispatchers.IO) { ServerApi.hotRank(cat, period, pg) }
                products = if (next) products + r.products else r.products
                page = pg
                more = r.hasMore
                date = r.date
                loadedKey = "$cat|$period"
                if (r.products.isEmpty() && !next) error = "Tiada data ranking untuk pilihan ini."
            } catch (e: Exception) {
                error = e.message ?: "Gagal"
            }
            busy = false
        }
    }
    LaunchedEffect(cfg, cat, period, signed) {
        if (cfg?.rankOn == true && signed && "$cat|$period" != loadedKey) load()
    }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Produk paling laris di TikTok Shop Malaysia ikut kategori, dengan kadar komisen affiliate.", fontSize = 12.sp, color = Brand.TextDim)
                val c = cfg
                if (c != null && !c.rankOn) Text("Ranking kategori belum diaktifkan admin.", color = Brand.Orange, fontSize = 13.sp)
                if (!signed) GradientButton("Log masuk untuk lihat ranking", enabled = true, onClick = { ServerApi.needLogin.value = true })
                if (c != null && c.categories.isNotEmpty()) {
                    // kategori utama
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        c.categories.filter { it.parent.isBlank() }.forEach { m ->
                            FilterChip(main == m.label, { main = m.label; cat = m.value }, { Text(m.label) })
                        }
                    }
                    // sub-kategori
                    val subs = c.categories.filter { it.parent.equals(main, ignoreCase = true) }
                    if (subs.isNotEmpty()) {
                        val mainVal = c.categories.firstOrNull { it.parent.isBlank() && it.label == main }?.value ?: main
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            FilterChip(cat == mainVal, { cat = mainVal }, { Text("Semua") })
                            subs.forEach { sc -> FilterChip(cat == sc.value, { cat = sc.value }, { Text(sc.label) }) }
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("day" to "Semalam", "week" to "Minggu lepas", "month" to "Bulan ini").forEach { (k, l) ->
                        FilterChip(period == k, { period = k }, { Text(l) })
                    }
                }
                if (products.isNotEmpty()) {
                    Text(
                        "${products.size} produk · tempoh $date · jualan = " +
                            (when (period) { "day" -> "1 hari"; "week" -> "7 hari"; else -> "30 hari" }),
                        fontSize = 12.sp, color = Brand.TextDim
                    )
                }
                if (error.isNotBlank()) Text(error, color = Brand.Error, fontSize = 13.sp)
            }
        }
        itemsIndexed(products, key = { i, p -> "r${p.id}_$i" }) { i, p -> HotApiCard(i + 1, p) }
        item {
            when {
                busy -> Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                more && products.isNotEmpty() -> OutlinedButton(onClick = { load(next = true) }, modifier = Modifier.fillMaxWidth()) { Text("Muat 10 lagi") }
                else -> {}
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun HotApiCard(rank: Int, p: HotProduct) {
    val ctx = LocalContext.current
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Brand.Surface)
            .border(1.dp, Brand.Outline, RoundedCornerShape(18.dp))
            .clickable(enabled = p.url.isNotBlank()) {
                runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(p.url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            }
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box {
            AsyncImage(
                model = p.img, contentDescription = null, contentScale = ContentScale.Crop,
                modifier = Modifier.size(92.dp).clip(RoundedCornerShape(12.dp)).background(Brand.Surface2)
            )
            Text(
                "#$rank", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 11.sp,
                modifier = Modifier.padding(4.dp).clip(RoundedCornerShape(50))
                    .background(if (rank <= 3) Color(0xFFFE2C55) else Color.Black.copy(alpha = 0.6f))
                    .padding(horizontal = 6.dp, vertical = 1.dp)
            )
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(p.name, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(rm(p.price), color = Color(0xFFFFD54F), fontWeight = FontWeight.Bold)
                if (p.orig != null && p.price != null && p.orig > p.price) {
                    Spacer(Modifier.width(6.dp))
                    Text(rm(p.orig), color = Brand.TextDim, fontSize = 11.sp, textDecoration = TextDecoration.LineThrough)
                }
                if (p.off.isNotBlank() && p.off != "0") {
                    Spacer(Modifier.width(6.dp))
                    Text(if (p.off.endsWith("%")) "-${p.off}" else "-${p.off}%", color = Color(0xFFFE2C55), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }
            Text(
                "🔥 ${soldText(p.sold)} terjual" + (p.rating?.takeIf { it > 0 }?.let {
                    " · ⭐ " + String.format(Locale.US, "%.1f", it) + (if (p.reviews > 0) " (${soldText(p.reviews)})" else "")
                } ?: ""),
                fontSize = 12.sp, color = Color(0xFF34D399)
            )
            if ((p.commission ?: 0.0) > 0 || p.totalSold > 0 || p.growth != null) {
                Text(
                    listOfNotNull(
                        p.commission?.takeIf { it > 0 }?.let { "💰 Komisen " + String.format(Locale.US, "%.0f%%", if (it <= 1) it * 100 else it) },
                        p.totalSold.takeIf { it > 0 }?.let { "Jumlah ${soldText(it)}" },
                        p.growth?.let { (if (it >= 0) "📈 +" else "📉 ") + String.format(Locale.US, "%.0f%%", if (kotlin.math.abs(it) <= 10) it * 100 else it) },
                    ).joinToString(" · "),
                    fontSize = 11.sp, color = Color(0xFFFFD54F)
                )
            }
            if (p.seller.isNotBlank()) Text("🏪 ${p.seller}", fontSize = 11.sp, color = Brand.TextDim, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row {
                TextButton(onClick = {
                    runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(p.url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                }, enabled = p.url.isNotBlank()) { Text("Buka", fontSize = 12.sp) }
                TextButton(onClick = {
                    ctx.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("Produk", p.url.ifBlank { p.name }))
                    Toast.makeText(ctx, "Pautan disalin", Toast.LENGTH_SHORT).show()
                }) { Text("Salin pautan", fontSize = 12.sp) }
            }
        }
    }
}
