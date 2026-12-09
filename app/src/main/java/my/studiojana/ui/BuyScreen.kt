package my.studiojana.ui

import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Environment
import android.util.Base64
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import my.studiojana.net.Order
import my.studiojana.net.OrderStart
import my.studiojana.net.Package
import my.studiojana.net.PayMethods
import my.studiojana.net.ServerApi
import java.io.ByteArrayOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Isyarat "kembali dari halaman bayaran" (pautan studiojana://pay). */
object PayBus {
    val returned = MutableStateFlow(0)
}

private val orderTime = SimpleDateFormat("d MMM, h:mm a", Locale("ms", "MY"))

fun pkgSummary(p: Package): String = if (p.kind == "unlimited") {
    "♾ Unlimited" + (if (p.days > 0) " ${p.days} hari" else "") + (if (p.dailyLimit > 0) " · had ${p.dailyLimit}/hari" else "")
} else "🪙 ${p.coins} koin"

@Composable
fun BuyScreen() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val signed by ServerApi.activated.collectAsStateWithLifecycle()
    val acc by ServerApi.account.collectAsStateWithLifecycle()
    val prefs = remember { ctx.getSharedPreferences("ui", Context.MODE_PRIVATE) }
    var pkgs by remember { mutableStateOf<List<Package>?>(null) }
    var methods by remember { mutableStateOf(PayMethods(false, false, false)) }
    var orders by remember { mutableStateOf<List<Order>>(emptyList()) }
    var reload by remember { mutableStateOf(0) }
    var choose by remember { mutableStateOf<Package?>(null) }
    var tng by remember { mutableStateOf<Pair<Package, OrderStart>?>(null) }
    var checking by remember { mutableStateOf<String?>(null) } // id pesanan online yang sedang disemak
    var success by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    val returned by PayBus.returned.collectAsStateWithLifecycle()

    LaunchedEffect(reload, signed) {
        runCatching { withContext(Dispatchers.IO) { ServerApi.packages() } }.onSuccess { pkgs = it.first; methods = it.second }
            .onFailure { pkgs = emptyList(); error = it.message ?: "Gagal memuatkan pakej" }
        if (signed) orders = runCatching { withContext(Dispatchers.IO) { ServerApi.orders() } }.getOrDefault(orders)
    }

    fun checkPending() {
        val id = prefs.getString("pending_order", "").orEmpty()
        if (id.isNotBlank() && signed) checking = id
    }
    // kembali ke app dari pelayar bayaran -> semak status
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) checkPending() }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }
    LaunchedEffect(returned) { if (returned > 0) checkPending() }

    fun start(p: Package, method: String) {
        if (!signed) { ServerApi.needLogin.value = true; return }
        busy = true
        error = ""
        scope.launch {
            try {
                val o = withContext(Dispatchers.IO) { ServerApi.createOrder(p.id, method) }
                choose = null
                if (o.method == "toyyib") {
                    prefs.edit().putString("pending_order", o.id).apply()
                    ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(o.payUrl)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                } else {
                    tng = p to o
                }
            } catch (e: Exception) {
                error = e.message ?: "Gagal"
            }
            busy = false
        }
    }

    if (!signed) {
        Column(Modifier.fillMaxSize().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Text("💳", fontSize = 56.sp)
            Text("Log masuk untuk beli pakej", fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(12.dp))
            GradientButton("Log masuk / Daftar", enabled = true, onClick = { ServerApi.needLogin.value = true })
        }
        return
    }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Brand.heroGradient)
                    .border(1.5.dp, Brand.glowBorder, RoundedCornerShape(22.dp)).padding(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Baki anda", color = Color.White.copy(alpha = 0.8f), fontSize = 13.sp)
                    Text(
                        if (acc?.kind == "unlimited") "♾ Unlimited" else "🪙 ${acc?.coins ?: 0} koin",
                        color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold
                    )
                }
                Text("💳", fontSize = 40.sp)
            }
        }
        if (methods.sandbox) item {
            Text("⚠️ Mod ujian (sandbox) — bayaran tidak sebenar.", color = Brand.Orange, fontSize = 13.sp)
        }
        if (error.isNotBlank()) item { Text(error, color = Brand.Error) }
        item { Text("Pilih pakej", fontWeight = FontWeight.Bold, fontSize = 18.sp) }
        val list = pkgs
        when {
            list == null -> item { CircularProgressIndicator(Modifier.size(28.dp)) }
            list.isEmpty() -> item { Text("Admin belum tetapkan pakej.", color = Brand.TextDim) }
            else -> items(list) { p -> PackageCard(p) { choose = p } }
        }
        if (orders.isNotEmpty()) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Pesanan saya", fontWeight = FontWeight.Bold, fontSize = 18.sp, modifier = Modifier.weight(1f))
                    TextButton(onClick = { reload++ }) { Text("↻ Muat semula") }
                }
            }
            items(orders) { o -> OrderRow(o) { if (o.method == "toyyib" && o.status == "pending") checking = o.id } }
        }
    }

    // ---- pilih cara bayar ----
    choose?.let { p ->
        Dialog(onDismissRequest = { if (!busy) choose = null }) {
            Column(
                Modifier.clip(RoundedCornerShape(28.dp)).background(Brand.Surface)
                    .border(1.5.dp, Brand.glowBorder, RoundedCornerShape(28.dp)).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(p.name, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Text(
                    pkgSummary(p) + " · " + p.priceText + (if (p.discount > 0) "  (diskaun ${p.discount}%, asal ${p.oldPriceText})" else ""),
                    color = Brand.TextDim
                )
                Text("Pilih cara bayaran", fontWeight = FontWeight.SemiBold)
                if (methods.toyyib) {
                    MethodRow("⚡", "Bayar online — automatik", "FPX online banking / DuitNow QR. Koin masuk serta-merta.") { start(p, "toyyib") }
                }
                if (methods.tng) {
                    MethodRow("📷", "Scan QR (TNG / DuitNow)", "Bayar guna QR admin, kemudian hantar resit. Disahkan admin.") { start(p, "tng") }
                }
                if (!methods.toyyib && !methods.tng) Text("Admin belum aktifkan cara bayaran.", color = Brand.Error)
                if (busy) CircularProgressIndicator(Modifier.size(24.dp).align(Alignment.CenterHorizontally), strokeWidth = 2.dp)
                if (error.isNotBlank()) Text(error, color = Brand.Error, fontSize = 13.sp)
                TextButton(onClick = { choose = null }, modifier = Modifier.align(Alignment.End)) { Text("Batal") }
            }
        }
    }

    // ---- bayaran QR manual ----
    tng?.let { (p, o) ->
        TngPayDialog(p, o, onClose = { tng = null; reload++ }, onSent = { tng = null; success = "review"; reload++ })
    }

    // ---- semak bayaran online ----
    checking?.let { id ->
        CheckingDialog(id, onPaid = {
            prefs.edit().remove("pending_order").apply()
            checking = null
            success = "paid"
            reload++
            ServerApi.refreshQuietly()
        }, onFailed = {
            prefs.edit().remove("pending_order").apply()
            checking = null
            reload++
        }, onClose = { checking = null; reload++ })
    }

    success?.let { kind -> SuccessDialog(kind) { success = null } }
}

@Composable
private fun PackageCard(p: Package, onClick: () -> Unit) {
    val unl = p.kind == "unlimited"
    Box(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp))
            .background(if (unl) Brand.tile(Color(0xFF6D28D9), Color(0xFFDB2777)) else Brand.tile(Color(0xFF1E3A8A), Color(0xFF0E7490)))
            .border(1.dp, Color.White.copy(alpha = 0.2f), RoundedCornerShape(22.dp))
            .clickable(onClick = onClick).padding(16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(if (unl) "♾" else "🪙", fontSize = 38.sp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(p.name, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                Text(pkgSummary(p), color = Color.White.copy(alpha = 0.85f), fontSize = 13.sp)
            }
            Column(horizontalAlignment = Alignment.End) {
                if (p.discount > 0) {
                    Text(
                        p.oldPriceText, color = Color.White.copy(alpha = 0.6f), fontSize = 12.sp,
                        textDecoration = androidx.compose.ui.text.style.TextDecoration.LineThrough
                    )
                }
                Text(p.priceText, color = if (p.discount > 0) Color(0xFFFFD54F) else Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                Text("Beli ›", color = Color.White.copy(alpha = 0.85f), fontSize = 12.sp)
            }
        }
        if (p.tag.isNotBlank() || p.discount > 0) {
            val t = rememberInfiniteTransition(label = "tag")
            val sc by t.animateFloat(1f, 1.08f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "sc")
            Text(
                listOfNotNull(p.discount.takeIf { it > 0 }?.let { "🔥 -$it%" }, p.tag.ifBlank { null }).joinToString(" · "),
                color = Color.Black, fontWeight = FontWeight.Bold, fontSize = 11.sp,
                modifier = Modifier.align(Alignment.TopEnd).scale(sc).clip(RoundedCornerShape(50))
                    .background(Color(0xFFFFD54F)).padding(horizontal = 8.dp, vertical = 2.dp)
            )
        }
    }
}

@Composable
private fun MethodRow(icon: String, title: String, sub: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Brand.Surface2)
            .border(1.dp, Brand.Outline, RoundedCornerShape(18.dp)).clickable(onClick = onClick).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(icon, fontSize = 28.sp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.Bold)
            Text(sub, fontSize = 12.sp, color = Brand.TextDim)
        }
        Text("›", fontSize = 22.sp)
    }
}

@Composable
private fun OrderRow(o: Order, onClick: () -> Unit) {
    val (chip, color) = when (o.status) {
        "paid" -> "✅ Berjaya" to Color(0xFF34D399)
        "review" -> "🔎 Disemak admin" to Color(0xFF60A5FA)
        "rejected" -> "❌ Ditolak" to Color(0xFFFF6B81)
        "failed" -> "❌ Gagal" to Color(0xFFFF6B81)
        else -> (if (o.method == "toyyib") "⏳ Belum bayar — tekan untuk semak" else "⏳ Belum hantar resit") to Brand.Orange
    }
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Brand.Surface).clickable(onClick = onClick).padding(12.dp)
    ) {
        Row {
            Text(o.pkg.name, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            Text("RM" + String.format(Locale.US, "%.2f", o.amount / 100.0), fontWeight = FontWeight.Bold)
        }
        Text(chip, color = color, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        if (o.status == "rejected" && o.note.isNotBlank()) Text("Sebab: ${o.note}", fontSize = 12.sp, color = Brand.TextDim)
        Text(
            orderTime.format(Date(o.createdAt)) + " · " + (if (o.method == "toyyib") "Online" else "QR") + " · ${o.id}",
            fontSize = 11.sp, color = Brand.TextDim
        )
    }
}

/** Kecilkan gambar resit dan tukar ke data URI (JPEG). */
private fun imageToDataUri(ctx: Context, uri: Uri): String? = runCatching {
    val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
    var sample = 1
    while (maxOf(opts.outWidth, opts.outHeight) / sample > 1600) sample *= 2
    val bmp = ctx.contentResolver.openInputStream(uri)?.use {
        BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
    } ?: return null
    val scale = minOf(1f, 1280f / maxOf(bmp.width, bmp.height))
    val out = if (scale < 1f) Bitmap.createScaledBitmap(bmp, (bmp.width * scale).toInt(), (bmp.height * scale).toInt(), true) else bmp
    val bos = ByteArrayOutputStream()
    out.compress(Bitmap.CompressFormat.JPEG, 72, bos)
    "data:image/jpeg;base64," + Base64.encodeToString(bos.toByteArray(), Base64.NO_WRAP)
}.getOrNull()

private fun saveQr(ctx: Context, url: String) {
    runCatching {
        val req = DownloadManager.Request(Uri.parse(url))
            .setTitle("QR bayaran Studio Jana")
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            .setDestinationInExternalPublicDir(Environment.DIRECTORY_PICTURES, "StudioJana-QR-${System.currentTimeMillis()}.png")
        ctx.getSystemService(DownloadManager::class.java).enqueue(req)
        Toast.makeText(ctx, "QR disimpan ke galeri (Pictures)", Toast.LENGTH_LONG).show()
    }.onFailure { Toast.makeText(ctx, "Gagal simpan QR", Toast.LENGTH_SHORT).show() }
}

@Composable
private fun TngPayDialog(p: Package, o: OrderStart, onClose: () -> Unit, onSent: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var ref by remember { mutableStateOf("") }
    var img by remember { mutableStateOf<String?>(null) }
    var preview by remember { mutableStateOf<android.graphics.Bitmap?>(null) }
    var busy by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf("") }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            scope.launch {
                val d = withContext(Dispatchers.IO) { imageToDataUri(ctx, uri) }
                img = d
                preview = d?.let {
                    val bytes = Base64.decode(it.substringAfter(","), Base64.DEFAULT)
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                }
            }
        }
    }
    Dialog(onDismissRequest = {}, properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false)) {
        Column(
            Modifier.padding(12.dp).fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(Brand.Surface)
                .border(1.5.dp, Brand.glowBorder, RoundedCornerShape(28.dp))
                .verticalScroll(rememberScrollState()).padding(18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("Bayar dengan QR", fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Text(p.name + " · " + pkgSummary(p), color = Brand.TextDim, textAlign = TextAlign.Center)
            Text(
                "Jumlah: RM" + String.format(Locale.US, "%.2f", o.amount / 100.0),
                fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Color(0xFFFFD54F)
            )
            Box(Modifier.size(240.dp).clip(RoundedCornerShape(16.dp)).background(Color.White), contentAlignment = Alignment.Center) {
                AsyncImage(model = o.qrUrl, contentDescription = "QR bayaran", contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize().padding(8.dp))
            }
            OutlinedButton(onClick = { saveQr(ctx, o.qrUrl) }) { Text("⬇ Simpan QR ke galeri") }
            Text(
                "1. Simpan QR, buka app bank / TNG › Scan › pilih gambar QR dari galeri.\n" +
                    "2. Bayar tepat RM" + String.format(Locale.US, "%.2f", o.amount / 100.0) + ". Tulis \"${o.id}\" di ruang rujukan jika ada.\n" +
                    "3. Masukkan no rujukan dan muat naik screenshot resit di bawah.",
                fontSize = 13.sp, color = Brand.TextDim
            )
            OutlinedTextField(ref, { ref = it.take(60); err = "" }, Modifier.fillMaxWidth(), label = { Text("No rujukan / transaksi") }, singleLine = true)
            preview?.let {
                Image(it.asImageBitmap(), "Resit", Modifier.height(180.dp).clip(RoundedCornerShape(12.dp)), contentScale = ContentScale.Fit)
            }
            OutlinedButton(onClick = {
                picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            }) { Text(if (img == null) "📎 Pilih screenshot resit" else "📎 Tukar resit") }
            if (err.isNotBlank()) Text(err, color = Brand.Error, fontSize = 13.sp)
            GradientButton(if (busy) "Menghantar…" else "Hantar untuk pengesahan", enabled = !busy && (ref.isNotBlank() || img != null), onClick = {
                busy = true
                scope.launch {
                    try {
                        withContext(Dispatchers.IO) { ServerApi.submitProof(o.id, ref.trim(), img) }
                        onSent()
                    } catch (e: Exception) {
                        err = e.message ?: "Gagal"
                    }
                    busy = false
                }
            }, modifier = Modifier.fillMaxWidth())
            TextButton(onClick = onClose) { Text("Tutup (hantar resit kemudian)") }
        }
    }
}

@Composable
private fun CheckingDialog(id: String, onPaid: () -> Unit, onFailed: () -> Unit, onClose: () -> Unit) {
    var status by remember { mutableStateOf("pending") }
    var tries by remember { mutableStateOf(0) }
    var manual by remember { mutableStateOf(0) }
    LaunchedEffect(id, manual) {
        tries = 0
        while (tries < 6) {
            status = runCatching { withContext(Dispatchers.IO) { ServerApi.orderStatus(id) } }.getOrDefault(status)
            if (status == "paid") { delay(300); onPaid(); return@LaunchedEffect }
            if (status == "failed" || status == "rejected") return@LaunchedEffect
            tries++
            delay(2500)
        }
    }
    val spin = rememberInfiniteTransition(label = "spin")
    val r by spin.animateFloat(0f, 360f, infiniteRepeatable(tween(1200)), label = "r")
    Dialog(onDismissRequest = onClose) {
        Column(
            Modifier.clip(RoundedCornerShape(28.dp)).background(Brand.Surface)
                .border(1.5.dp, Brand.glowBorder, RoundedCornerShape(28.dp)).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            when (status) {
                "failed", "rejected" -> {
                    Text("❌", fontSize = 52.sp)
                    Text("Pembayaran tidak berjaya", fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    Text("Tiada caj dibuat. Anda boleh cuba lagi.", color = Brand.TextDim, textAlign = TextAlign.Center)
                    GradientButton("OK", enabled = true, onClick = onFailed, modifier = Modifier.fillMaxWidth())
                }
                else -> {
                    Text("💳", fontSize = 52.sp, modifier = Modifier.graphicsLayer { rotationZ = if (tries < 6) r else 0f })
                    Text(if (tries < 6) "Menyemak pembayaran…" else "Belum menerima bayaran", fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    Text(
                        if (tries < 6) "Sila tunggu sebentar." else "Jika anda sudah bayar, tekan Semak semula. Jika belum, buka semula pesanan dari senarai.",
                        color = Brand.TextDim, textAlign = TextAlign.Center
                    )
                    if (tries >= 6) GradientButton("↻ Semak semula", enabled = true, onClick = { manual++ }, modifier = Modifier.fillMaxWidth())
                    TextButton(onClick = onClose) { Text("Tutup") }
                }
            }
        }
    }
}

@Composable
private fun SuccessDialog(kind: String, onClose: () -> Unit) {
    val pop = remember { Animatable(0.4f) }
    LaunchedEffect(Unit) { pop.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow)) }
    Dialog(onDismissRequest = onClose) {
        Column(
            Modifier.scale(pop.value).clip(RoundedCornerShape(28.dp)).background(Brand.Surface)
                .border(1.5.dp, Brand.glowBorder, RoundedCornerShape(28.dp)).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(if (kind == "paid") "🎉" else "📨", fontSize = 60.sp)
            Text(
                if (kind == "paid") "Pembayaran berjaya!" else "Resit dihantar!",
                fontSize = 22.sp, fontWeight = FontWeight.Bold
            )
            Text(
                if (kind == "paid") "Koin / pakej sudah masuk ke akaun anda." else "Admin akan menyemak dan mengesahkan bayaran anda. Status boleh dilihat di Pesanan saya.",
                textAlign = TextAlign.Center, color = Brand.TextDim
            )
            GradientButton("OK", enabled = true, onClick = onClose, modifier = Modifier.fillMaxWidth())
        }
    }
}
