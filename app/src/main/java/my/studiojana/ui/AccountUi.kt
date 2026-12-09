@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package my.studiojana.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Call
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import my.studiojana.net.LedgerItem
import my.studiojana.net.ServerApi
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Navigasi global (cth dialog "koin habis" -> halaman Earn). */
object AppNav {
    const val HOME = 5
    const val EARN = 6
    const val ACCOUNT = 7
    const val BUY = 8
    val go = MutableStateFlow<Int?>(null)
}

// ---------------------------------------------------------------------------------------------
// Popup log masuk / daftar
// ---------------------------------------------------------------------------------------------

@Composable
fun LoginDialog() {
    val need by ServerApi.needLogin.collectAsStateWithLifecycle()
    if (!need) return
    val scope = rememberCoroutineScope()
    var tab by remember { mutableStateOf(0) } // 0 log masuk, 1 daftar
    var phone by remember { mutableStateOf("") }
    var user by remember { mutableStateOf("") }
    var pw by remember { mutableStateOf("") }
    var pw2 by remember { mutableStateOf("") }
    var err by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val float = rememberInfiniteTransition(label = "logo")
    val dy by float.animateFloat(-6f, 6f, infiniteRepeatable(tween(1400, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "dy")
    val pop = remember { Animatable(0.85f) }
    LaunchedEffect(Unit) { pop.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy)) }

    fun submit() {
        err = ""
        when {
            user.trim().length < 3 -> { err = if (tab == 0) "Masukkan nama pengguna atau no telefon" else "Nama pengguna sekurang-kurangnya 3 aksara"; return }
            tab == 1 && phone.filter { it.isDigit() }.length < 9 -> { err = "Masukkan no telefon yang sah"; return }
            pw.length < 6 -> { err = "Kata laluan sekurang-kurangnya 6 aksara"; return }
            tab == 1 && pw != pw2 -> { err = "Kata laluan tidak sama"; return }
        }
        busy = true
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    when (tab) {
                        0 -> ServerApi.login(user, pw)
                        else -> ServerApi.signup(user, phone, pw)
                    }
                }
            } catch (e: Exception) {
                err = e.message ?: "Gagal"
            }
            busy = false
        }
    }

    Dialog(
        onDismissRequest = { ServerApi.needLogin.value = false },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            Modifier.padding(20.dp).fillMaxWidth().scale(pop.value)
                .clip(RoundedCornerShape(28.dp)).background(Brand.Surface)
                .border(1.5.dp, Brand.glowBorder, RoundedCornerShape(28.dp))
                .verticalScroll(rememberScrollState()).padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            androidx.compose.foundation.Image(
                painter = androidx.compose.ui.res.painterResource(my.studiojana.R.drawable.ic_launcher_foreground),
                contentDescription = "Studio Jana",
                modifier = Modifier.offset(y = dy.dp).size(84.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(androidx.compose.ui.res.colorResource(my.studiojana.R.color.ic_bg))
            )
            Text("Studio Jana", fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Text(
                "Log masuk atau daftar akaun untuk jana video & gambar AI, kumpul koin percuma dan tebus kupon.",
                textAlign = TextAlign.Center, style = MaterialTheme.typography.bodySmall, color = Brand.TextDim
            )
            // tab
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(50)).background(Brand.Surface2).padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                listOf("Log masuk", "Daftar").forEachIndexed { i, t ->
                    Box(
                        Modifier.weight(1f).clip(RoundedCornerShape(50))
                            .background(if (tab == i) Brand.gradient else Brand.tile(Color.Transparent, Color.Transparent))
                            .clickable { tab = i; err = "" }.padding(vertical = 10.dp),
                        contentAlignment = Alignment.Center
                    ) { Text(t, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = if (tab == i) Color.White else Brand.TextDim) }
                }
            }
            AnimatedContent(tab, transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(150)) }, label = "tab") { t ->
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    run {
                        OutlinedTextField(
                            user, { user = it.lowercase().filter { c -> c.isLetterOrDigit() || c == '_' || c == '.' }.take(20); err = "" },
                            Modifier.fillMaxWidth(),
                            label = { Text(if (t == 0) "Nama pengguna atau no telefon" else "Nama pengguna") }, singleLine = true
                        )
                        if (t == 1) {
                            OutlinedTextField(
                                phone, { phone = it.filter { c -> c.isDigit() || c == '+' }.take(15); err = "" },
                                Modifier.fillMaxWidth(), label = { Text("No telefon (cth 0123456789)") }, singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone)
                            )
                        }
                        OutlinedTextField(
                            pw, { pw = it; err = "" }, Modifier.fillMaxWidth(), label = { Text("Kata laluan") }, singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password)
                        )
                        if (t == 1) {
                            OutlinedTextField(
                                pw2, { pw2 = it; err = "" }, Modifier.fillMaxWidth(), label = { Text("Ulang kata laluan") }, singleLine = true,
                                visualTransformation = PasswordVisualTransformation(),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password)
                            )
                            Text("Satu telefon untuk satu akaun.", style = MaterialTheme.typography.bodySmall, color = Brand.TextDim)
                        }
                    }
                }
            }
            if (err.isNotBlank()) Text(err, color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center)
            GradientButton(
                if (tab == 0) "Log masuk" else "Daftar akaun",
                enabled = !busy, onClick = { submit() }, modifier = Modifier.fillMaxWidth()
            )
            if (busy) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
            TextButton(onClick = { ServerApi.needLogin.value = false }) { Text("Nanti dulu", color = Brand.TextDim) }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Butang hubungi admin (logo WhatsApp & Telegram)
// ---------------------------------------------------------------------------------------------

private val WaGreen = Color(0xFF25D366)
private val TgBlue = Color(0xFF229ED9)

@Composable
fun WhatsAppLogo(size: Int) {
    Box(Modifier.size(size.dp).clip(CircleShape).background(WaGreen), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size((size * 0.66f).dp)) {
            val r = this.size.minDimension / 2f
            val c = Offset(this.size.width / 2f, this.size.height / 2f)
            val sw = r * 0.16f
            drawCircle(Color.White, radius = r - sw, center = c, style = Stroke(sw))
            // ekor gelembung
            val p = Path().apply {
                moveTo(c.x - r * 0.62f, c.y + r * 0.55f)
                lineTo(c.x - r * 0.95f, c.y + r * 0.98f)
                lineTo(c.x - r * 0.25f, c.y + r * 0.82f)
                close()
            }
            drawPath(p, Color.White)
        }
        Icon(Icons.Default.Call, null, tint = Color.White, modifier = Modifier.size((size * 0.32f).dp))
    }
}

@Composable
fun TelegramLogo(size: Int) {
    Box(Modifier.size(size.dp).clip(CircleShape).background(TgBlue), contentAlignment = Alignment.Center) {
        Icon(
            Icons.AutoMirrored.Filled.Send, null, tint = Color.White,
            modifier = Modifier.size((size * 0.5f).dp).rotate(-28f).padding(start = 2.dp)
        )
    }
}

@Composable
fun ContactButtons(ctx: Context, telegram: String, whatsapp: String) {
    val pulse = rememberInfiniteTransition(label = "pulse")
    val sc by pulse.animateFloat(1f, 1.08f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "sc")
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
        if (whatsapp.isNotBlank()) {
            Column(
                Modifier.clip(RoundedCornerShape(16.dp)).clickable { openContact(ctx, whatsapp, true) }.padding(8.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(Modifier.scale(sc)) { WhatsAppLogo(54) }
                Spacer(Modifier.height(4.dp))
                Text("WhatsApp", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }
        }
        if (telegram.isNotBlank()) {
            Column(
                Modifier.clip(RoundedCornerShape(16.dp)).clickable { openContact(ctx, telegram, false) }.padding(8.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(Modifier.scale(sc)) { TelegramLogo(54) }
                Spacer(Modifier.height(4.dp))
                Text("Telegram", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }
        }
        if (telegram.isBlank() && whatsapp.isBlank()) {
            Text("(Admin belum tetapkan hubungan)", style = MaterialTheme.typography.bodySmall)
        }
    }
}

fun openContact(ctx: Context, v: String, wa: Boolean) {
    val url = when {
        v.startsWith("http") -> v
        wa -> "https://wa.me/" + v.filter { it.isDigit() } + "?text=" + Uri.encode("Salam admin, saya nak tambah koin Studio Jana")
        else -> "https://t.me/" + v.removePrefix("@")
    }
    openUrl(ctx, url)
}

fun openUrl(ctx: Context, url: String) {
    runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

private val chipDate = SimpleDateFormat("d MMM", Locale("ms", "MY"))
private val fullDate = SimpleDateFormat("d MMM yyyy", Locale("ms", "MY"))
private val timeFmt = SimpleDateFormat("d MMM, h:mm a", Locale("ms", "MY"))

/** Cip koin di bar atas. Belum log masuk = butang "Log masuk". */
@Composable
fun AccountChip(onOpen: () -> Unit = { AppNav.go.value = AppNav.ACCOUNT }) {
    val a by ServerApi.account.collectAsStateWithLifecycle()
    val signed by ServerApi.activated.collectAsStateWithLifecycle()
    val acc = a
    val label = when {
        !signed -> "👤 Log masuk"
        acc == null -> "🪙 …"
        !acc.active && acc.reason == "expired" -> "⌛ Tamat"
        acc.kind == "unlimited" -> "♾" + (if (acc.expiresAt > 0) " · ${chipDate.format(Date(acc.expiresAt))}" else "")
        else -> "🪙 ${acc.coins}"
    }
    Box(
        Modifier.clip(RoundedCornerShape(50)).background(Brand.Surface2)
            .border(1.dp, Brand.Outline, RoundedCornerShape(50))
            .clickable { if (!signed) ServerApi.needLogin.value = true else onOpen() }
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) { Text(label, fontWeight = FontWeight.SemiBold, fontSize = 14.sp) }
}

// ---------------------------------------------------------------------------------------------
// Dialog koin habis / pakej tamat
// ---------------------------------------------------------------------------------------------

@Composable
fun BlockedDialog() {
    val ctx = LocalContext.current
    val b by ServerApi.blocked.collectAsStateWithLifecycle()
    val bl = b ?: return
    val pop = remember { Animatable(0.7f) }
    LaunchedEffect(bl) { pop.snapTo(0.7f); pop.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy)) }
    val wobble = rememberInfiniteTransition(label = "coin")
    val rot by wobble.animateFloat(-12f, 12f, infiniteRepeatable(tween(600), RepeatMode.Reverse), label = "rot")
    Dialog(onDismissRequest = { ServerApi.blocked.value = null }) {
        Column(
            Modifier.scale(pop.value).clip(RoundedCornerShape(28.dp)).background(Brand.Surface)
                .border(1.5.dp, Brand.glowBorder, RoundedCornerShape(28.dp)).padding(22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(if (bl.reason == "expired") "⌛" else "🪙", fontSize = 56.sp, modifier = Modifier.rotate(rot))
            Text(
                if (bl.reason == "expired") "Pakej tamat" else if (bl.reason == "daily_limit") "Had harian dicapai" else "Koin tidak cukup",
                fontSize = 20.sp, fontWeight = FontWeight.Bold
            )
            Text(bl.message, textAlign = TextAlign.Center, color = Brand.TextDim)
            Text("Contact admin untuk tambah koin / langgan:", style = MaterialTheme.typography.bodySmall)
            ContactButtons(ctx, bl.telegram, bl.whatsapp)
            GradientButton("💳 Beli koin / langgan", enabled = true, onClick = {
                ServerApi.blocked.value = null
                AppNav.go.value = AppNav.BUY
            }, modifier = Modifier.fillMaxWidth())
            if (bl.reason != "expired") {
                OutlinedButton(onClick = {
                    ServerApi.blocked.value = null
                    AppNav.go.value = AppNav.EARN
                }, modifier = Modifier.fillMaxWidth()) { Text("🎡 Dapatkan koin percuma") }
            }
            TextButton(onClick = {
                ServerApi.blocked.value = null
                if (ServerApi.activated.value) AppNav.go.value = AppNav.ACCOUNT else ServerApi.needLogin.value = true
            }) { Text("🎟️ Ada kupon? Aktifkan di sini") }
            TextButton(onClick = { ServerApi.blocked.value = null }) { Text("Tutup") }
        }
    }
}

/** Akaun lama tanpa no telefon: minta tambah. */
@Composable
private fun PhoneCard() {
    val scope = rememberCoroutineScope()
    var phone by remember { mutableStateOf("") }
    var err by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Brand.Surface)
            .border(1.dp, Brand.Orange, RoundedCornerShape(20.dp)).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text("📞 Tambah no telefon", fontWeight = FontWeight.Bold)
        Text("No telefon diperlukan supaya admin boleh bantu akaun anda.", fontSize = 12.sp, color = Brand.TextDim)
        OutlinedTextField(
            phone, { phone = it.filter { c -> c.isDigit() || c == '+' }.take(15); err = "" }, Modifier.fillMaxWidth(),
            label = { Text("No telefon (cth 0123456789)") }, singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone)
        )
        if (err.isNotBlank()) Text(err, color = MaterialTheme.colorScheme.error, fontSize = 13.sp)
        GradientButton("Simpan", enabled = !busy && phone.length >= 9, onClick = {
            busy = true
            scope.launch {
                try { withContext(Dispatchers.IO) { ServerApi.setPhone(phone) } } catch (e: Exception) { err = e.message ?: "Gagal" }
                busy = false
            }
        }, modifier = Modifier.fillMaxWidth())
    }
}

/** Kad "Aktifkan langganan dengan kupon" dalam Akaun Saya. */
@Composable
fun CouponCard(onDone: () -> Unit = {}) {
    val scope = rememberCoroutineScope()
    var code by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf("") }
    var ok by remember { mutableStateOf("") }
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp))
            .background(Brand.tile(Color(0xFF1E1B4B), Color(0xFF312E81)))
            .border(1.dp, Brand.glowBorder, RoundedCornerShape(20.dp)).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text("🎟️ Aktifkan langganan dengan kupon", fontWeight = FontWeight.Bold)
        Text(
            "Masukkan kod kupon daripada admin untuk tambah koin atau aktifkan pakej Unlimited pada akaun ini.",
            fontSize = 12.sp, color = Brand.TextDim
        )
        OutlinedTextField(
            code, { code = it.uppercase().trim(); err = "" }, Modifier.fillMaxWidth(),
            label = { Text("Kod kupon (cth SJ-ABCD-1234)") }, singleLine = true
        )
        if (err.isNotBlank()) Text(err, color = MaterialTheme.colorScheme.error, fontSize = 13.sp)
        GradientButton(if (busy) "Sedang aktifkan…" else "Aktifkan kupon", enabled = !busy && code.isNotBlank(), onClick = {
            busy = true
            scope.launch {
                try {
                    ok = withContext(Dispatchers.IO) { ServerApi.redeem(code) }
                    code = ""
                    onDone()
                } catch (e: Exception) {
                    err = e.message ?: "Gagal"
                }
                busy = false
            }
        }, modifier = Modifier.fillMaxWidth())
    }
    if (ok.isNotBlank()) {
        val pop = remember { Animatable(0.5f) }
        LaunchedEffect(ok) { pop.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy)) }
        Dialog(onDismissRequest = { ok = "" }) {
            Column(
                Modifier.scale(pop.value).clip(RoundedCornerShape(28.dp)).background(Brand.Surface)
                    .border(1.5.dp, Brand.glowBorder, RoundedCornerShape(28.dp)).padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("🎉", fontSize = 60.sp)
                Text("Kupon berjaya!", fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Text(ok, textAlign = TextAlign.Center, color = Brand.TextDim)
                GradientButton("OK", enabled = true, onClick = { ok = "" }, modifier = Modifier.fillMaxWidth())
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Mesej siaran admin
// ---------------------------------------------------------------------------------------------

@Composable
fun BroadcastDialog() {
    val ctx = LocalContext.current
    val cfg by ServerApi.config.collectAsStateWithLifecycle()
    val prefs = remember { ctx.getSharedPreferences("ui", Context.MODE_PRIVATE) }
    var seen by remember { mutableStateOf(prefs.getString("bc_seen", "") ?: "") }
    LaunchedEffect(Unit) { runCatching { withContext(Dispatchers.IO) { ServerApi.loadConfig() } } }
    val bc = cfg.broadcast ?: return
    if (bc.id == seen) return
    fun close() {
        prefs.edit().putString("bc_seen", bc.id).apply()
        seen = bc.id
    }
    val pop = remember { Animatable(0.6f) }
    LaunchedEffect(bc.id) { pop.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy)) }
    val bell = rememberInfiniteTransition(label = "bell")
    val r by bell.animateFloat(-15f, 15f, infiniteRepeatable(tween(350), RepeatMode.Reverse), label = "r")
    Dialog(onDismissRequest = {}, properties = DialogProperties(dismissOnClickOutside = false)) {
        Column(
            Modifier.scale(pop.value).clip(RoundedCornerShape(28.dp)).background(Brand.Surface)
                .border(1.5.dp, Brand.glowBorder, RoundedCornerShape(28.dp)).padding(22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("📢", fontSize = 48.sp, modifier = Modifier.rotate(r))
            if (bc.title.isNotBlank()) Text(bc.title, fontSize = 20.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            if (bc.text.isNotBlank()) Text(bc.text, textAlign = TextAlign.Center)
            if (bc.btnLabel.isNotBlank() && bc.btnLink.isNotBlank()) {
                GradientButton(bc.btnLabel, enabled = true, onClick = {
                    close()
                    val l = bc.btnLink
                    when {
                        l.startsWith("http") -> openUrl(ctx, l)
                        l.any { it.isDigit() } && l.filter { it.isDigit() }.length >= 8 && !l.contains("@") -> openContact(ctx, l, true)
                        else -> openContact(ctx, l, false)
                    }
                }, modifier = Modifier.fillMaxWidth())
            }
            OutlinedButton(onClick = { close() }, modifier = Modifier.fillMaxWidth()) { Text("OK") }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Papan pemuka akaun
// ---------------------------------------------------------------------------------------------

@Composable
fun AccountScreen() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val signed by ServerApi.activated.collectAsStateWithLifecycle()
    val a by ServerApi.account.collectAsStateWithLifecycle()
    val cfg by ServerApi.config.collectAsStateWithLifecycle()
    var hist by remember { mutableStateOf<List<LedgerItem>?>(null) }
    var reload by remember { mutableStateOf(0) }
    LaunchedEffect(signed, reload) {
        if (!signed) return@LaunchedEffect
        runCatching { withContext(Dispatchers.IO) { ServerApi.me() } }
        hist = runCatching { withContext(Dispatchers.IO) { ServerApi.history() } }.getOrDefault(emptyList())
    }
    if (!signed) {
        Column(Modifier.fillMaxSize().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Text("👤", fontSize = 56.sp)
            Text("Belum log masuk", fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(12.dp))
            GradientButton("Log masuk / Daftar", enabled = true, onClick = { ServerApi.needLogin.value = true })
        }
        return
    }
    val acc = a
    val coins by animateIntAsState(acc?.coins ?: 0, tween(900), label = "coins")
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(Brand.heroGradient)
                    .border(1.5.dp, Brand.glowBorder, RoundedCornerShape(26.dp)).padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    "👤 " + (acc?.username?.ifBlank { null } ?: acc?.code ?: "") +
                        (acc?.phone?.takeIf { it.isNotBlank() }?.let { "  ·  📞 +$it" } ?: ""),
                    color = Color.White, fontWeight = FontWeight.SemiBold
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(if (acc?.kind == "unlimited") "♾" else "🪙", fontSize = 34.sp)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        if (acc?.kind == "unlimited") "Unlimited" else "$coins koin",
                        color = Color.White, fontSize = 32.sp, fontWeight = FontWeight.Bold
                    )
                }
                Text(
                    "Tarikh tamat: " + (acc?.expiresAt?.takeIf { it > 0 }?.let { fullDate.format(Date(it)) } ?: "Tiada"),
                    color = Color.White.copy(alpha = 0.85f), fontSize = 13.sp
                )
                if (acc?.kind == "unlimited" && acc.coins > 0) {
                    Text("Baki koin simpanan: ${acc.coins}", color = Color.White.copy(alpha = 0.85f), fontSize = 13.sp)
                }
                if (acc != null && acc.dailyLimit > 0) {
                    Text("Had sehari: ${acc.usedToday}/${acc.dailyLimit}", color = Color.White.copy(alpha = 0.85f), fontSize = 13.sp)
                }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatBox("Jumlah belanja", "${acc?.spentTotal ?: 0} koin", Modifier.weight(1f))
                StatBox("Koin dikumpul", "${acc?.earnedTotal ?: 0} koin", Modifier.weight(1f))
                StatBox("Jumlah jana", "${acc?.totalUsed ?: 0}", Modifier.weight(1f))
            }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                GradientButton("💳 Beli pakej / topup koin", enabled = true, onClick = { AppNav.go.value = AppNav.BUY }, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { AppNav.go.value = AppNav.EARN }, modifier = Modifier.weight(1f).height(48.dp)) { Text("🎡 Earn koin") }
                    OutlinedButton(onClick = { reload++ }, modifier = Modifier.weight(1f).height(48.dp)) { Text("↻ Muat semula") }
                }
            }
        }
        if (acc != null && acc.phone.isBlank()) item { PhoneCard() }
        item { CouponCard { reload++ } }
        item {
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Brand.Surface).padding(14.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text("Contact admin", fontWeight = FontWeight.Bold)
                ContactButtons(ctx, cfg.telegram.ifBlank { acc?.telegram.orEmpty() }, cfg.whatsapp.ifBlank { acc?.whatsapp.orEmpty() })
            }
        }
        item { Text("Sejarah koin", fontWeight = FontWeight.Bold, fontSize = 17.sp) }
        val h = hist
        if (h == null) item { CircularProgressIndicator(Modifier.size(24.dp)) }
        else if (h.isEmpty()) item { Text("Belum ada sejarah.", color = Brand.TextDim) }
        else items(h) { HistoryRow(it) }
        item {
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = {
                scope.launch { ServerApi.signOut(); AppNav.go.value = AppNav.HOME }
            }, modifier = Modifier.fillMaxWidth()) { Text("Log keluar") }
        }
    }
}

@Composable
private fun StatBox(label: String, value: String, modifier: Modifier) {
    Column(
        modifier.clip(RoundedCornerShape(18.dp)).background(Brand.Surface)
            .border(1.dp, Brand.Outline, RoundedCornerShape(18.dp)).padding(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(value, fontWeight = FontWeight.Bold, fontSize = 16.sp, textAlign = TextAlign.Center)
        Text(label, fontSize = 11.sp, color = Brand.TextDim, textAlign = TextAlign.Center)
    }
}

@Composable
private fun HistoryRow(it: LedgerItem) {
    val icon = when (it.kind) {
        "spend" -> if (it.note.contains("Gambar")) "🖼️" else "🎬"
        "refund" -> "↩️"
        "earn" -> "🎡"
        "bonus" -> "🎁"
        "coupon" -> "🎟️"
        "purchase" -> "💳"
        else -> "👑"
    }
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Brand.Surface).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(icon, fontSize = 22.sp)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(it.note.ifBlank { it.kind }, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            Text(timeFmt.format(Date(it.at)), fontSize = 11.sp, color = Brand.TextDim)
        }
        Text(
            when {
                it.delta > 0 -> "+${it.delta}"
                it.delta < 0 -> "${it.delta}"
                else -> "0"
            },
            fontWeight = FontWeight.Bold,
            color = when {
                it.delta > 0 -> Color(0xFF34D399)
                it.delta < 0 -> Color(0xFFFF6B81)
                else -> Brand.TextDim
            }
        )
    }
}
