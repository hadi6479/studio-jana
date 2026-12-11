@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package my.studiojana.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Switch
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import my.studiojana.net.ServerApi
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Login admin — kata laluan disemak oleh server (tidak disimpan dalam telefon). */
@Composable
fun AdminLoginDialog(onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    var pw by remember { mutableStateOf("") }
    var err by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Login admin") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    pw, { pw = it; err = "" }, Modifier.fillMaxWidth(),
                    label = { Text("Kata laluan admin") }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password)
                )
                if (err.isNotBlank()) Text(err, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                Text(
                    "Lupa kata laluan? Reset melalui GitHub: Actions › Deploy Server › Run workflow › tick \"Reset kata laluan admin\". " +
                        "Kata laluan kembali kepada secret ADMIN_PASSWORD.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            Button(enabled = !busy && pw.isNotBlank(), onClick = {
                busy = true
                scope.launch {
                    try {
                        withContext(Dispatchers.IO) { ServerApi.adminLogin(pw) }
                        onDismiss()
                    } catch (e: Exception) {
                        err = e.message ?: "Gagal"
                    }
                    busy = false
                }
            }) { if (busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp) else Text("Masuk") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Batal") } }
    )
}

private val dateFmt = SimpleDateFormat("d MMM yyyy", Locale("ms", "MY"))

/** Panel admin: langganan & kod, tetapan server (API key, kos, hubungan), kata laluan. */
@Composable
fun AdminPanel() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var section by remember { mutableStateOf("stats") }

    fun run(block: suspend () -> Unit) {
        scope.launch {
            try {
                block()
            } catch (e: Exception) {
                Toast.makeText(ctx, e.message ?: "Gagal", Toast.LENGTH_LONG).show()
            }
        }
    }

    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("🔐 Panel admin", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                Button(onClick = { ServerApi.adminLock() }) { Text("🔒 Kunci") }
            }
            Row(
                Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FilterChip(section == "stats", { section = "stats" }, { Text("📊 Statistik") })
                FilterChip(section == "codes", { section = "codes" }, { Text("👥 User & kod") })
                FilterChip(section == "orders", { section = "orders" }, { Text("🧾 Pesanan") })
                FilterChip(section == "pay", { section = "pay" }, { Text("💳 Pakej & bayaran") })
                FilterChip(section == "earn", { section = "earn" }, { Text("🎡 Earn") })
                FilterChip(section == "hot", { section = "hot" }, { Text("🔥 Produk hot") })
                FilterChip(section == "bc", { section = "bc" }, { Text("📢 Siaran") })
                FilterChip(section == "server", { section = "server" }, { Text("API & kos") })
                FilterChip(section == "pw", { section = "pw" }, { Text("Kata laluan") })
            }
            HorizontalDivider()
            when (section) {
                "stats" -> StatsSection(::run)
                "codes" -> CodesSection(::run)
                "earn" -> EarnSection(::run)
                "hot" -> HotAdminSection(::run)
                "orders" -> OrdersSection(::run)
                "pay" -> PaySection(::run)
                "bc" -> BroadcastSection(::run)
                "server" -> ServerSection(::run)
                else -> PasswordSection(::run)
            }
        }
    }
}

@Composable
private fun CodesSection(run: (suspend () -> Unit) -> Unit) {
    val ctx = LocalContext.current
    var kind by remember { mutableStateOf("coins") }
    var coins by remember { mutableStateOf("30") }
    var days by remember { mutableStateOf("30") }
    var daily by remember { mutableStateOf("0") }
    var note by remember { mutableStateOf("") }
    var count by remember { mutableStateOf("1") }
    var made by remember { mutableStateOf(listOf<String>()) }
    var codes by remember { mutableStateOf(listOf<JSONObject>()) }
    var reload by remember { mutableStateOf(0) }
    var edit by remember { mutableStateOf<Pair<String, String>?>(null) } // (kod, tindakan)
    var q by remember { mutableStateOf("") }

    LaunchedEffect(reload) {
        run {
            val o = withContext(Dispatchers.IO) {
                ServerApi.adminGet("/codes" + if (q.isNotBlank()) "?q=" + android.net.Uri.encode(q.trim()) else "")
            }
            val a = o.optJSONArray("codes")
            codes = if (a == null) emptyList() else List(a.length()) { a.getJSONObject(it) }
        }
    }

    fun copy(text: String) {
        ctx.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("kod", text))
        Toast.makeText(ctx, "Disalin", Toast.LENGTH_SHORT).show()
    }

    // ---- carian user ----
    OutlinedTextField(
        q, { q = it }, Modifier.fillMaxWidth(),
        label = { Text("🔍 Cari nama pengguna / no telefon / kod") }, singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Search),
        keyboardActions = androidx.compose.foundation.text.KeyboardActions(onSearch = { reload++ }),
        trailingIcon = {
            if (q.isNotBlank()) TextButton(onClick = { q = ""; reload++ }) { Text("✕") }
        }
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = { reload++ }, modifier = Modifier.weight(1f)) { Text("🔍 Cari") }
        OutlinedButton(onClick = { q = ""; reload++ }, modifier = Modifier.weight(1f)) { Text("Semua user") }
    }
    HorizontalDivider()

    Text("Cipta kupon baru", style = MaterialTheme.typography.titleSmall)
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        FilterChip(kind == "coins", { kind = "coins" }, { Text("🪙 Koin") })
        FilterChip(kind == "unlimited", { kind = "unlimited" }, { Text("♾ Unlimited") })
    }
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        if (kind == "coins") NumField("Koin", coins, Modifier.weight(1f)) { coins = it }
        NumField(if (kind == "coins") "Tempoh hari (0=tiada)" else "Tempoh hari", days, Modifier.weight(1f)) { days = it }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        NumField("Had sehari (0=tiada)", daily, Modifier.weight(1f)) { daily = it }
        NumField("Bilangan kod", count, Modifier.weight(1f)) { count = it }
    }
    OutlinedTextField(note, { note = it }, Modifier.fillMaxWidth(), label = { Text("Nota (nama user / telefon)") }, singleLine = true)
    Button(onClick = {
        run {
            val o = withContext(Dispatchers.IO) {
                ServerApi.adminPost(
                    "/codes", JSONObject().put("kind", kind).put("coins", coins.toIntOrNull() ?: 0)
                        .put("days", days.toIntOrNull() ?: 0).put("daily_limit", daily.toIntOrNull() ?: 0)
                        .put("note", note).put("count", count.toIntOrNull() ?: 1)
                )
            }
            val a = o.optJSONArray("codes")
            made = if (a == null) emptyList() else List(a.length()) { a.getString(it) }
            reload++
        }
    }) { Text("Cipta kupon") }
    if (made.isNotEmpty()) {
        Card {
            Column(Modifier.padding(10.dp)) {
                Text("Kod baru:", style = MaterialTheme.typography.labelLarge)
                made.forEach { Text(it, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold) }
                Row {
                    TextButton(onClick = { copy(made.joinToString("\n")) }) { Text("Salin") }
                    TextButton(onClick = {
                        val msg = "Kod kupon Studio Jana anda:\n" + made.joinToString("\n") +
                            "\n\nBuka app Studio Jana › log masuk › tekan cip koin di atas (Akaun Saya) › Aktifkan kupon."
                        ctx.startActivity(
                            Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, msg), "Hantar kod")
                        )
                    }) { Text("Hantar") }
                }
            }
        }
    }

    HorizontalDivider()
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Semua user & kod (${codes.size})", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
        TextButton(onClick = { reload++ }) { Text("Muat semula") }
    }

    codes.forEach { c ->
        val code = c.optString("code")
        val unlimited = c.optString("kind") == "unlimited"
        val exp = c.optLong("expires_at")
        val status = when {
            c.optString("status") == "disabled" -> "⛔ dinyahaktif"
            c.optString("status") == "redeemed" -> "🎟️ ditebus"
            !c.optBoolean("active") && c.optString("reason") == "expired" -> "⌛ tamat"
            !c.optBoolean("active") && c.optString("reason") == "no_coins" -> "🪙 habis"
            c.optLong("activated_at") == 0L -> "🆕 belum diguna"
            else -> "✅ aktif"
        }
        Card {
            Column(Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val uname = c.optString("username")
                    Text(
                        if (uname.isNotBlank()) "👤 $uname" else code,
                        fontFamily = if (uname.isNotBlank()) null else FontFamily.Monospace,
                        fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f)
                    )
                    Text(status, style = MaterialTheme.typography.labelSmall)
                }
                val ph = c.optString("phone")
                if (ph.isNotBlank()) {
                    Text(
                        "📞 +$ph  (tekan untuk WhatsApp)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.clickable { openContact(ctx, ph, true) }
                    )
                }
                if (c.optString("note").isNotBlank()) Text(c.optString("note"), style = MaterialTheme.typography.bodySmall)
                Text(
                    (if (unlimited) "♾ Unlimited" else "🪙 ${c.optInt("coins")} koin") +
                        (if (exp > 0) " · tamat ${dateFmt.format(Date(exp))}"
                        else if (c.optInt("days") > 0) " · ${c.optInt("days")} hari selepas aktif" else "") +
                        (if (c.optInt("daily_limit") > 0) " · had ${c.optInt("daily_limit")}/hari" else "") +
                        " · guna ${c.optInt("total_used")} · belanja ${c.optInt("spent_total")} · earn ${c.optInt("earned_total")}" +
                        " · ${if (c.optString("device").isNotBlank()) "📱 terikat" else "📱 bebas"}" +
                        (c.optLong("last_seen").takeIf { it > 0 }?.let { " · aktif ${dateFmt.format(Date(it))}" } ?: ""),
                    style = MaterialTheme.typography.bodySmall
                )
                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    TextButton(onClick = { copy(code) }) { Text("Salin") }
                    if (!unlimited) TextButton(onClick = { edit = code to "add_coins" }) { Text("+Koin") }
                    TextButton(onClick = { edit = code to "add_days" }) { Text("+Hari") }
                    TextButton(onClick = { edit = code to "daily_limit" }) { Text("Had") }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    TextButton(onClick = {
                        run { withContext(Dispatchers.IO) { ServerApi.adminPost("/codes/$code", JSONObject().put("action", "reset_device")) }; reload++ }
                    }) { Text("Reset telefon") }
                    val disabled = c.optString("status") == "disabled"
                    TextButton(onClick = {
                        run {
                            withContext(Dispatchers.IO) {
                                ServerApi.adminPost("/codes/$code", JSONObject().put("action", if (disabled) "enable" else "disable"))
                            }
                            reload++
                        }
                    }) { Text(if (disabled) "Aktifkan" else "Nyahaktif") }
                    TextButton(onClick = { edit = code to "delete" }) { Text("Padam", color = MaterialTheme.colorScheme.error) }
                }
            }
        }
    }

    edit?.let { (code, action) ->
        var v by remember(code, action) { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { edit = null },
            title = {
                Text(
                    when (action) {
                        "add_coins" -> "Tambah koin — $code"
                        "add_days" -> "Tambah hari — $code"
                        "daily_limit" -> "Had sehari — $code"
                        else -> "Padam $code?"
                    }
                )
            },
            text = {
                if (action == "delete") Text("User dengan kod ini tidak boleh guna app lagi.")
                else NumField(
                    when (action) {
                        "add_coins" -> "Bilangan koin (negatif untuk tolak)"
                        "add_days" -> "Bilangan hari"
                        else -> "Had sehari (0 = tiada had)"
                    }, v, Modifier.fillMaxWidth(), allowMinus = true
                ) { v = it }
            },
            confirmButton = {
                TextButton(onClick = {
                    val cd = code
                    val act = action
                    val value = v.toIntOrNull() ?: 0
                    edit = null
                    run {
                        withContext(Dispatchers.IO) {
                            if (act == "delete") ServerApi.adminDelete("/codes/$cd")
                            else ServerApi.adminPost("/codes/$cd", JSONObject().put("action", act).put("value", value))
                        }
                        reload++
                    }
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { edit = null }) { Text("Batal") } }
        )
    }
}

@Composable
private fun ServerSection(run: (suspend () -> Unit) -> Unit) {
    val ctx = LocalContext.current
    var cur by remember { mutableStateOf<JSONObject?>(null) }
    var reload by remember { mutableStateOf(0) }
    var nx by remember { mutableStateOf("") }
    var gem by remember { mutableStateOf("") }
    var tg by remember { mutableStateOf("") }
    var wa by remember { mutableStateOf("") }
    var cOmni by remember { mutableStateOf("") }
    var cVeo by remember { mutableStateOf("") }
    var cImg by remember { mutableStateOf("") }
    var cImgRef by remember { mutableStateOf("") }
    var model by remember { mutableStateOf("") }

    LaunchedEffect(reload) {
        run {
            val o = withContext(Dispatchers.IO) { ServerApi.adminGet("/settings") }
            cur = o
            tg = o.optString("telegram"); wa = o.optString("whatsapp")
            cOmni = o.optInt("cost_omni").toString(); cVeo = o.optInt("cost_veo").toString()
            cImg = o.optInt("cost_image").toString(); cImgRef = o.optInt("cost_image_ref", 2).toString(); model = o.optString("prompt_model")
        }
    }
    val o = cur
    Text(
        "API key disimpan di server sahaja — tidak pernah dihantar ke telefon user. Biar kosong untuk kekalkan.",
        style = MaterialTheme.typography.bodySmall
    )
    OutlinedTextField(
        nx, { nx = it }, Modifier.fillMaxWidth(), label = { Text("API key AI video & gambar (nxb_…)") }, singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
        supportingText = { Text(o?.optString("nx_key")?.takeIf { it.isNotBlank() }?.let { "🔒 Tersimpan ($it)" } ?: "Belum diisi") }
    )
    OutlinedTextField(
        gem, { gem = it }, Modifier.fillMaxWidth(), label = { Text("Gemini API key (Auto Prompt & caption)") }, singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
        supportingText = { Text(o?.optString("gemini_key")?.takeIf { it.isNotBlank() }?.let { "🔒 Tersimpan ($it)" } ?: "Belum diisi") }
    )
    OutlinedTextField(model, { model = it }, Modifier.fillMaxWidth(), label = { Text("Model Gemini (Auto Prompt)") }, singleLine = true)
    Text("Kos setiap jana (koin)", style = MaterialTheme.typography.titleSmall)
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        NumField("Video Omni", cOmni, Modifier.weight(1f)) { cOmni = it }
        NumField("Video Veo", cVeo, Modifier.weight(1f)) { cVeo = it }
        NumField("Gambar", cImg, Modifier.weight(1f)) { cImg = it }
    }
    NumField("Gambar dari gambar (image to image)", cImgRef, Modifier.fillMaxWidth()) { cImgRef = it }
    Text("Hubungi admin (dipapar bila pakej tamat / koin habis)", style = MaterialTheme.typography.titleSmall)
    OutlinedTextField(tg, { tg = it }, Modifier.fillMaxWidth(), label = { Text("Telegram (cth https://t.me/namaanda)") }, singleLine = true)
    OutlinedTextField(wa, { wa = it }, Modifier.fillMaxWidth(), label = { Text("WhatsApp (cth 60123456789)") }, singleLine = true)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = {
            run {
                withContext(Dispatchers.IO) {
                    ServerApi.adminPost(
                        "/settings", JSONObject().put("nx_key", nx).put("gemini_key", gem).put("telegram", tg)
                            .put("whatsapp", wa).put("cost_omni", cOmni).put("cost_veo", cVeo)
                            .put("cost_image", cImg).put("cost_image_ref", cImgRef).put("prompt_model", model)
                    )
                }
                nx = ""; gem = ""
                reload++
                Toast.makeText(ctx, "Tetapan server disimpan", Toast.LENGTH_SHORT).show()
            }
        }) { Text("Simpan") }
        OutlinedButton(onClick = {
            run {
                val c = withContext(Dispatchers.IO) { ServerApi.adminGet("/credit") }
                Toast.makeText(ctx, "Baki kredit AI: ${c.optDouble("credit")} kredit", Toast.LENGTH_LONG).show()
            }
        }) { Text("Baki kredit AI") }
    }
}

@Composable
private fun PasswordSection(run: (suspend () -> Unit) -> Unit) {
    val ctx = LocalContext.current
    var n1 by remember { mutableStateOf("") }
    var n2 by remember { mutableStateOf("") }
    OutlinedTextField(
        n1, { n1 = it }, Modifier.fillMaxWidth(), label = { Text("Kata laluan baru (min 6)") },
        singleLine = true, visualTransformation = PasswordVisualTransformation()
    )
    OutlinedTextField(
        n2, { n2 = it }, Modifier.fillMaxWidth(), label = { Text("Ulang kata laluan baru") },
        singleLine = true, visualTransformation = PasswordVisualTransformation()
    )
    Button(onClick = {
        when {
            n1.length < 6 -> Toast.makeText(ctx, "Sekurang-kurangnya 6 aksara", Toast.LENGTH_SHORT).show()
            n1 != n2 -> Toast.makeText(ctx, "Kata laluan tidak sama", Toast.LENGTH_SHORT).show()
            else -> run {
                withContext(Dispatchers.IO) { ServerApi.adminPost("/password", JSONObject().put("new", n1)) }
                ServerApi.adminPw = n1
                n1 = ""; n2 = ""
                Toast.makeText(ctx, "Kata laluan admin ditukar", Toast.LENGTH_SHORT).show()
            }
        }
    }) { Text("Tukar kata laluan") }
    Text(
        "Reset login (lupa kata laluan): GitHub › Actions › Deploy Server › Run workflow › tick \"Reset kata laluan admin\". " +
            "Kata laluan kembali kepada secret ADMIN_PASSWORD dalam GitHub.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

@Composable
private fun StatsSection(run: (suspend () -> Unit) -> Unit) {
    var st by remember { mutableStateOf<JSONObject?>(null) }
    var reload by remember { mutableStateOf(0) }
    LaunchedEffect(reload) { run { st = withContext(Dispatchers.IO) { ServerApi.adminGet("/stats") } } }
    val o = st
    if (o == null) { CircularProgressIndicator(Modifier.size(24.dp)); return }
    @Composable
    fun box(label: String, v: String, m: Modifier) {
        Card(m) {
            Column(Modifier.fillMaxWidth().padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(v, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(label, style = MaterialTheme.typography.labelSmall)
            }
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        box("User aktif (24 jam)", o.optInt("active_24h").toString(), Modifier.weight(1f))
        box("User aktif (7 hari)", o.optInt("active_7d").toString(), Modifier.weight(1f))
    }
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        box("Jumlah user", o.optInt("users_total").toString(), Modifier.weight(1f))
        box("Daftar sendiri", o.optInt("signups").toString(), Modifier.weight(1f))
    }
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        box("Koin dibelanja", o.optInt("coins_spent").toString(), Modifier.weight(1f))
        box("Koin dari roda", o.optInt("coins_earned").toString(), Modifier.weight(1f))
    }
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        box("Jualan 30 hari", "RM" + String.format(Locale.US, "%.2f", o.optInt("sales_30d") / 100.0), Modifier.weight(1f))
        box("Pesanan perlu semak", o.optInt("orders_review").toString(), Modifier.weight(1f))
    }
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        box("Pusingan hari ini", o.optInt("spins_today").toString(), Modifier.weight(1f))
        box("Jana (24 jam)", o.optInt("jobs_24h").toString(), Modifier.weight(1f))
    }
    TextButton(onClick = { reload++ }) { Text("Muat semula") }
}

@Composable
private fun EarnSection(run: (suspend () -> Unit) -> Unit) {
    val ctx = LocalContext.current
    var reload by remember { mutableStateOf(0) }
    var limit by remember { mutableStateOf("") }
    var wait by remember { mutableStateOf("") }
    var pOne by remember { mutableStateOf("") }
    var pFive by remember { mutableStateOf("") }
    var bonus by remember { mutableStateOf("") }
    var links by remember { mutableStateOf("") }
    LaunchedEffect(reload) {
        run {
            val o = withContext(Dispatchers.IO) { ServerApi.adminGet("/settings") }
            limit = o.optInt("spin_limit").toString(); wait = o.optInt("earn_wait").toString()
            pOne = o.optInt("p_one").toString(); pFive = o.optInt("p_five").toString()
            bonus = o.optInt("signup_coins").toString(); links = o.optString("earn_links")
        }
    }
    Text("Roda: 0 · 1 · 1 · 5 koin. 5 koin hanya boleh pada hari ke-5 berturut-turut (pusingan pertama).", style = MaterialTheme.typography.bodySmall)
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        NumField("Pusingan sehari", limit, Modifier.weight(1f)) { limit = it }
        NumField("Tunggu di pautan (saat)", wait, Modifier.weight(1f)) { wait = it }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        NumField("% dapat 1 koin", pOne, Modifier.weight(1f)) { pOne = it }
        NumField("% dapat 5 koin (hari ke-5)", pFive, Modifier.weight(1f)) { pFive = it }
    }
    NumField("Koin percuma akaun baru", bonus, Modifier.fillMaxWidth()) { bonus = it }
    OutlinedTextField(
        links, { links = it }, Modifier.fillMaxWidth(),
        label = { Text("Pautan (satu setiap baris, ikut urutan)") },
        minLines = 4,
        supportingText = { Text("Shopee / TikTok dibuka dalam app masing-masing; laman web lain dibuka dalam app. Setiap user takkan dapat pautan sama dua kali dalam sehari.") }
    )
    Button(onClick = {
        run {
            withContext(Dispatchers.IO) {
                ServerApi.adminPost(
                    "/settings", JSONObject().put("spin_limit", limit).put("earn_wait", wait).put("p_one", pOne)
                        .put("p_five", pFive).put("signup_coins", bonus).put("earn_links", links)
                )
            }
            reload++
            Toast.makeText(ctx, "Tetapan Earn disimpan", Toast.LENGTH_SHORT).show()
        }
    }) { Text("Simpan") }
}

@Composable
private fun BroadcastSection(run: (suspend () -> Unit) -> Unit) {
    val ctx = LocalContext.current
    var on by remember { mutableStateOf(false) }
    var title by remember { mutableStateOf("") }
    var text by remember { mutableStateOf("") }
    var label by remember { mutableStateOf("") }
    var link by remember { mutableStateOf("") }
    LaunchedEffect(Unit) {
        run {
            val o = withContext(Dispatchers.IO) { ServerApi.adminGet("/settings") }
            on = o.optBoolean("bc_on"); title = o.optString("bc_title"); text = o.optString("bc_text")
            label = o.optString("bc_btn_label"); link = o.optString("bc_btn_link")
        }
    }
    Text("Popup mesej kepada semua user. User tekan OK untuk tutup. Setiap kali dihantar, popup keluar semula pada semua user.", style = MaterialTheme.typography.bodySmall)
    OutlinedTextField(title, { title = it }, Modifier.fillMaxWidth(), label = { Text("Tajuk") }, singleLine = true)
    OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth(), label = { Text("Mesej") }, minLines = 3)
    OutlinedTextField(label, { label = it }, Modifier.fillMaxWidth(), label = { Text("Teks butang (cth Contact Admin) — pilihan") }, singleLine = true)
    OutlinedTextField(
        link, { link = it }, Modifier.fillMaxWidth(), label = { Text("Pautan butang — pilihan") }, singleLine = true,
        supportingText = { Text("cth https://wa.me/60123456789 atau https://t.me/nama atau pautan laman web") }
    )
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Popup aktif", Modifier.weight(1f))
        Switch(checked = on, onCheckedChange = { on = it })
    }
    Button(onClick = {
        run {
            withContext(Dispatchers.IO) {
                ServerApi.adminPost(
                    "/broadcast", JSONObject().put("on", on).put("title", title).put("text", text)
                        .put("btn_label", label).put("btn_link", link)
                )
            }
            Toast.makeText(ctx, if (on) "Mesej dihantar kepada semua user" else "Popup dimatikan", Toast.LENGTH_SHORT).show()
        }
    }) { Text(if (on) "📢 Hantar kepada semua" else "Simpan") }
}

@Composable
private fun HotAdminSection(run: (suspend () -> Unit) -> Unit) {
    val ctx = LocalContext.current
    var cur by remember { mutableStateOf<JSONObject?>(null) }
    var on by remember { mutableStateOf(false) }
    var key by remember { mutableStateOf("") }
    var country by remember { mutableStateOf("MY") }
    var cache by remember { mutableStateOf("6") }
    var daily by remember { mutableStateOf("30") }
    var kws by remember { mutableStateOf("") }
    var provider by remember { mutableStateOf("scrapier") }
    var nxKey by remember { mutableStateOf("") }
    var rankOn by remember { mutableStateOf(false) }
    var cats by remember { mutableStateOf("") }
    var reload by remember { mutableStateOf(0) }
    LaunchedEffect(reload) {
        run {
            val o = withContext(Dispatchers.IO) { ServerApi.adminGet("/settings") }
            cur = o
            on = o.optBoolean("hot_on"); country = o.optString("hot_country", "MY")
            cache = o.optInt("hot_cache_hours", 6).toString(); daily = o.optInt("hot_daily", 30).toString()
            kws = o.optString("hot_keywords")
            provider = o.optString("hot_provider", "scrapier").ifBlank { "scrapier" }
            rankOn = o.optBoolean("rank_on"); cats = o.optString("rank_categories")
        }
    }
    Text("Carian pantas produk hot TikTok Shop melalui Scrapier (scrapier.io). Setiap carian baharu guna kredit Scrapier; hasil disimpan (cache) supaya user lain tak guna kredit lagi.", style = MaterialTheme.typography.bodySmall)
    // ---- Nexscope ----
    Text("Nexscope (FastMoss) — ranking kategori + carian", style = MaterialTheme.typography.titleSmall)
    OutlinedTextField(
        nxKey, { nxKey = it.trim() }, Modifier.fillMaxWidth(), label = { Text("API key Nexscope") }, singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
        supportingText = { Text(cur?.optString("nxs_key")?.takeIf { it.isNotBlank() }?.let { "🔒 Tersimpan ($it) — biar kosong untuk kekalkan" } ?: "Belum diisi (nexscope.ai › API Access)") }
    )
    Row(verticalAlignment = Alignment.CenterVertically) { Text("Aktifkan 🏆 Ranking kategori", Modifier.weight(1f)); Switch(rankOn, { rankOn = it }) }
    OutlinedTextField(
        cats, { cats = it }, Modifier.fillMaxWidth(), minLines = 4,
        label = { Text("Kategori ranking") },
        supportingText = {
            Text(
                "Satu setiap baris: Nama|Kategori TikTok (English)|kata kunci BM. Sub-kategori: Furniture > Beds|Beds|katil,rangka katil. " +
                    "Kata kunci BM dipakai bila Nexscope tak kenal kategori."
            )
        }
    )
    HorizontalDivider()
    Text("Carian kata kunci (🔎 Carian)", style = MaterialTheme.typography.titleSmall)
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        FilterChip(provider == "nexscope", { provider = "nexscope" }, { Text("Guna Nexscope") })
        FilterChip(provider == "scrapier", { provider = "scrapier" }, { Text("Guna Scrapier") })
    }
    Row(verticalAlignment = Alignment.CenterVertically) { Text("Aktifkan carian kata kunci", Modifier.weight(1f)); Switch(on, { on = it }) }
    OutlinedTextField(
        key, { key = it.trim() }, Modifier.fillMaxWidth(), label = { Text("API key Scrapier (sk_live_…)") }, singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
        supportingText = { Text(cur?.optString("scr_key")?.takeIf { it.isNotBlank() }?.let { "🔒 Tersimpan ($it) — biar kosong untuk kekalkan" } ?: "Belum diisi") }
    )
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf("MY", "SG", "ID", "TH", "PH", "VN").forEach { c -> FilterChip(country == c, { country = c }, { Text(c) }) }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        NumField("Cache (jam)", cache, Modifier.weight(1f)) { cache = it }
        NumField("Had carian baharu / user / hari", daily, Modifier.weight(1f)) { daily = it }
    }
    OutlinedTextField(
        kws, { kws = it }, Modifier.fillMaxWidth(), minLines = 4,
        label = { Text("Kata kunci cadangan (satu setiap baris)") },
        supportingText = { Text("Dipapar sebagai butang pantas di tab Hot.") }
    )
    Button(onClick = {
        run {
            withContext(Dispatchers.IO) {
                ServerApi.adminPost(
                    "/settings", JSONObject().put("hot_on", if (on) "1" else "0").put("scr_key", key).put("hot_country", country)
                        .put("hot_cache_hours", cache).put("hot_daily", daily).put("hot_keywords", kws)
                        .put("nxs_key", nxKey).put("hot_provider", provider).put("rank_on", if (rankOn) "1" else "0")
                        .put("rank_categories", cats)
                )
            }
            key = ""
            nxKey = ""
            reload++
            Toast.makeText(ctx, "Tetapan produk hot disimpan", Toast.LENGTH_SHORT).show()
        }
    }) { Text("Simpan") }
}

@Composable
private fun OrdersSection(run: (suspend () -> Unit) -> Unit) {
    var filter by remember { mutableStateOf("review") }
    var orders by remember { mutableStateOf<List<my.studiojana.net.Order>?>(null) }
    var reload by remember { mutableStateOf(0) }
    var proof by remember { mutableStateOf<Pair<String, android.graphics.Bitmap?>?>(null) }
    var reject by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(filter, reload) {
        run {
            val o = withContext(Dispatchers.IO) { ServerApi.adminGet("/orders" + if (filter.isNotBlank()) "?status=$filter" else "") }
            val a = o.optJSONArray("orders")
            orders = if (a == null) emptyList() else List(a.length()) { my.studiojana.net.Order.from(a.getJSONObject(it)) }
        }
    }
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf("review" to "🔎 Perlu semak", "pending" to "⏳ Belum bayar", "paid" to "✅ Berjaya", "rejected" to "❌ Ditolak", "" to "Semua")
            .forEach { (k, l) -> FilterChip(filter == k, { filter = k }, { Text(l) }) }
    }
    TextButton(onClick = { reload++ }) { Text("Muat semula") }
    val list = orders
    if (list == null) { CircularProgressIndicator(Modifier.size(24.dp)); return }
    if (list.isEmpty()) Text("Tiada pesanan.", style = MaterialTheme.typography.bodySmall)
    list.forEach { o ->
        Card {
            Column(Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row {
                    Text(o.pkg.name, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    Text("RM" + String.format(Locale.US, "%.2f", o.amount / 100.0), fontWeight = FontWeight.Bold)
                }
                Text(
                    "👤 ${o.username.ifBlank { "-" }}" + (if (o.phone.isNotBlank()) " · 📞 +${o.phone}" else "") +
                        " · " + (if (o.method == "toyyib") "ToyyibPay" else "QR manual") + " · " + o.status,
                    style = MaterialTheme.typography.bodySmall
                )
                if (o.ref.isNotBlank()) Text("Rujukan: ${o.ref}", style = MaterialTheme.typography.bodySmall)
                Text(dateFmt.format(Date(o.createdAt)) + " · ${o.id}", style = MaterialTheme.typography.labelSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    if (o.method == "tng") TextButton(onClick = {
                        run {
                            val bytes = withContext(Dispatchers.IO) { ServerApi.adminBytes("/orders/${o.id}/proof") }
                            proof = o.id to android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                        }
                    }) { Text("🧾 Resit") }
                    if (o.status == "pending" || o.status == "review") {
                        TextButton(onClick = {
                            run { withContext(Dispatchers.IO) { ServerApi.adminPost("/orders/${o.id}", JSONObject().put("action", "approve")) }; reload++ }
                        }) { Text("✅ Lulus") }
                        TextButton(onClick = { reject = o.id }) { Text("❌ Tolak", color = MaterialTheme.colorScheme.error) }
                    }
                    if (o.method == "toyyib" && o.status == "pending") TextButton(onClick = {
                        run { withContext(Dispatchers.IO) { ServerApi.adminPost("/orders/${o.id}", JSONObject().put("action", "check")) }; reload++ }
                    }) { Text("↻ Semak") }
                }
            }
        }
    }
    proof?.let { (_, bmp) ->
        AlertDialog(
            onDismissRequest = { proof = null },
            title = { Text("Resit") },
            text = {
                if (bmp == null) Text("Tiada gambar resit (hanya no rujukan).")
                else androidx.compose.foundation.Image(bmp.asImageBitmap(), "Resit", Modifier.fillMaxWidth())
            },
            confirmButton = { TextButton(onClick = { proof = null }) { Text("Tutup") } }
        )
    }
    reject?.let { id ->
        var why by remember(id) { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { reject = null },
            title = { Text("Tolak pesanan?") },
            text = { OutlinedTextField(why, { why = it }, Modifier.fillMaxWidth(), label = { Text("Sebab (dipapar kepada user)") }) },
            confirmButton = {
                TextButton(onClick = {
                    val w = why
                    reject = null
                    run { withContext(Dispatchers.IO) { ServerApi.adminPost("/orders/$id", JSONObject().put("action", "reject").put("note", w)) }; reload++ }
                }) { Text("Tolak") }
            },
            dismissButton = { TextButton(onClick = { reject = null }) { Text("Batal") } }
        )
    }
}

@Composable
private fun PaySection(run: (suspend () -> Unit) -> Unit) {
    val ctx = LocalContext.current
    var reload by remember { mutableStateOf(0) }
    var cur by remember { mutableStateOf<JSONObject?>(null) }
    var tyOn by remember { mutableStateOf(false) }
    var key by remember { mutableStateOf("") }
    var cat by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var sandbox by remember { mutableStateOf(false) }
    var qr by remember { mutableStateOf(true) }
    var feeCust by remember { mutableStateOf(false) }
    var tngOn by remember { mutableStateOf(false) }
    var pkgs by remember { mutableStateOf<List<my.studiojana.net.Package>>(emptyList()) }
    var edit by remember { mutableStateOf<my.studiojana.net.Package?>(null) }
    LaunchedEffect(reload) {
        run {
            val o = withContext(Dispatchers.IO) { ServerApi.adminGet("/settings") }
            cur = o
            tyOn = o.optBoolean("ty_on"); cat = o.optString("ty_cat"); email = o.optString("ty_email")
            sandbox = o.optBoolean("ty_sandbox"); qr = o.optBoolean("ty_qr"); feeCust = o.optBoolean("ty_fee_customer")
            tngOn = o.optBoolean("tng_on")
            val a = withContext(Dispatchers.IO) { ServerApi.adminGet("/packages") }.optJSONArray("packages")
            pkgs = if (a == null) emptyList() else List(a.length()) { my.studiojana.net.Package.from(a.getJSONObject(it)) }
        }
    }
    val qrPicker = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) run {
            val data = withContext(Dispatchers.IO) {
                val bytes = ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: ByteArray(0)
                val mime = ctx.contentResolver.getType(uri) ?: "image/png"
                "data:$mime;base64," + android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP)
            }
            withContext(Dispatchers.IO) { ServerApi.adminPost("/tngqr", JSONObject().put("image", data)) }
            Toast.makeText(ctx, "QR disimpan", Toast.LENGTH_SHORT).show()
        }
    }

    // ---- pakej ----
    Text("Pakej jualan", style = MaterialTheme.typography.titleSmall)
    pkgs.forEach { p ->
        Card {
            Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        p.name + (if (p.discount > 0) " 🔥-${p.discount}%" else "") + (if (p.tag.isNotBlank()) " · ${p.tag}" else "") +
                            (if (!p.active) " (disembunyi)" else ""),
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        pkgSummary(p) + " · " + (if (p.discount > 0) "${p.oldPriceText} → ${p.priceText} (-${p.discount}%)" else p.priceText),
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                TextButton(onClick = { edit = p }) { Text("Edit") }
            }
        }
    }
    OutlinedButton(onClick = { edit = my.studiojana.net.Package(0, "", "coins", 100, 30, 0, 1000, "", true, 0) }) { Text("+ Tambah pakej") }

    HorizontalDivider()
    // ---- ToyyibPay ----
    Text("ToyyibPay (bayaran online automatik)", style = MaterialTheme.typography.titleSmall)
    Row(verticalAlignment = Alignment.CenterVertically) { Text("Aktifkan ToyyibPay", Modifier.weight(1f)); Switch(tyOn, { tyOn = it }) }
    OutlinedTextField(
        key, { key = it }, Modifier.fillMaxWidth(), label = { Text("User Secret Key") }, singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
        supportingText = { Text(cur?.optString("ty_key")?.takeIf { it.isNotBlank() }?.let { "🔒 Tersimpan ($it) — biar kosong untuk kekalkan" } ?: "Belum diisi") }
    )
    OutlinedTextField(cat, { cat = it.trim() }, Modifier.fillMaxWidth(), label = { Text("Category Code") }, singleLine = true)
    OutlinedTextField(email, { email = it.trim() }, Modifier.fillMaxWidth(), label = { Text("Emel resit (pilihan)") }, singleLine = true)
    Row(verticalAlignment = Alignment.CenterVertically) { Text("DuitNow QR (mesti aktif di akaun ToyyibPay)", Modifier.weight(1f)); Switch(qr, { qr = it }) }
    Row(verticalAlignment = Alignment.CenterVertically) { Text("Caj ditanggung pembeli", Modifier.weight(1f)); Switch(feeCust, { feeCust = it }) }
    Row(verticalAlignment = Alignment.CenterVertically) { Text("Mod ujian (sandbox dev.toyyibpay.com)", Modifier.weight(1f)); Switch(sandbox, { sandbox = it }) }
    cur?.optString("callback_url")?.let {
        Text("Callback URL (automatik): $it", style = MaterialTheme.typography.labelSmall)
    }

    HorizontalDivider()
    // ---- QR manual ----
    Text("QR manual (TNG / DuitNow)", style = MaterialTheme.typography.titleSmall)
    Row(verticalAlignment = Alignment.CenterVertically) { Text("Aktifkan bayaran QR manual", Modifier.weight(1f)); Switch(tngOn, { tngOn = it }) }
    OutlinedButton(onClick = {
        qrPicker.launch(androidx.activity.result.PickVisualMediaRequest(androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageOnly))
    }) { Text("📷 Muat naik gambar QR") }
    Text(
        "Dapatkan QR: app TNG eWallet › Profile › Business › Dashboard › Biz QR › simpan gambar. Pesanan QR perlu anda lulus di tab 🧾 Pesanan.",
        style = MaterialTheme.typography.bodySmall
    )
    Button(onClick = {
        run {
            withContext(Dispatchers.IO) {
                ServerApi.adminPost(
                    "/settings", JSONObject().put("ty_on", if (tyOn) "1" else "0").put("ty_key", key).put("ty_cat", cat)
                        .put("ty_email", email).put("ty_sandbox", if (sandbox) "1" else "0").put("ty_qr", if (qr) "1" else "0")
                        .put("ty_fee_customer", if (feeCust) "1" else "0").put("tng_on", if (tngOn) "1" else "0")
                )
            }
            key = ""
            reload++
            Toast.makeText(ctx, "Tetapan bayaran disimpan", Toast.LENGTH_SHORT).show()
        }
    }) { Text("Simpan tetapan bayaran") }

    edit?.let { p0 ->
        var name by remember(p0) { mutableStateOf(p0.name) }
        var kind by remember(p0) { mutableStateOf(p0.kind) }
        var coins by remember(p0) { mutableStateOf(p0.coins.toString()) }
        var days by remember(p0) { mutableStateOf(p0.days.toString()) }
        var daily by remember(p0) { mutableStateOf(p0.dailyLimit.toString()) }
        var price by remember(p0) { mutableStateOf(String.format(Locale.US, "%.2f", p0.price / 100.0)) }
        var tag by remember(p0) { mutableStateOf(p0.tag) }
        var active by remember(p0) { mutableStateOf(p0.active) }
        var sort by remember(p0) { mutableStateOf(p0.sort.toString()) }
        var disc by remember(p0) { mutableStateOf(p0.discount.toString()) }
        AlertDialog(
            onDismissRequest = { edit = null },
            title = { Text(if (p0.id == 0) "Pakej baru" else "Edit pakej") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), label = { Text("Nama (cth 100 Koin)") }, singleLine = true)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(kind == "coins", { kind = "coins" }, { Text("🪙 Koin") })
                        FilterChip(kind == "unlimited", { kind = "unlimited" }, { Text("♾ Unlimited") })
                    }
                    if (kind == "coins") NumField("Bilangan koin", coins, Modifier.fillMaxWidth()) { coins = it }
                    else {
                        NumField("Tempoh hari (0 = selamanya)", days, Modifier.fillMaxWidth()) { days = it }
                        NumField("Had jana sehari (0 = tiada)", daily, Modifier.fillMaxWidth()) { daily = it }
                    }
                    OutlinedTextField(
                        price, { v -> price = v.filter { it.isDigit() || it == '.' } }, Modifier.fillMaxWidth(),
                        label = { Text("Harga (RM)") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                    )
                    NumField("Diskaun promosi % (0 = tiada, maks 90)", disc, Modifier.fillMaxWidth()) { disc = it.take(2) }
                    val pc = price.toDoubleOrNull() ?: 0.0
                    val d = (disc.toIntOrNull() ?: 0).coerceIn(0, 90)
                    if (d > 0 && pc > 0) {
                        Text(
                            "Harga promosi: RM" + String.format(Locale.US, "%.2f", maxOf(1.0, pc * (100 - d) / 100)),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary
                        )
                    }
                    OutlinedTextField(tag, { tag = it.take(20) }, Modifier.fillMaxWidth(), label = { Text("Label (cth Popular / Jimat) — pilihan") }, singleLine = true)
                    NumField("Susunan (kecil dulu)", sort, Modifier.fillMaxWidth()) { sort = it }
                    Row(verticalAlignment = Alignment.CenterVertically) { Text("Papar kepada user", Modifier.weight(1f)); Switch(active, { active = it }) }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val body = JSONObject().put("name", name).put("kind", kind).put("coins", coins.toIntOrNull() ?: 0)
                        .put("days", days.toIntOrNull() ?: 0).put("daily_limit", daily.toIntOrNull() ?: 0).put("price", price)
                        .put("tag", tag).put("active", active).put("sort", sort.toIntOrNull() ?: 0)
                        .put("discount", (disc.toIntOrNull() ?: 0).coerceIn(0, 90))
                    val id = p0.id
                    edit = null
                    run {
                        withContext(Dispatchers.IO) { ServerApi.adminPost("/packages" + if (id > 0) "/$id" else "", body) }
                        reload++
                    }
                }) { Text("Simpan") }
            },
            dismissButton = {
                Row {
                    if (p0.id > 0) TextButton(onClick = {
                        val id = p0.id
                        edit = null
                        run { withContext(Dispatchers.IO) { ServerApi.adminDelete("/packages/$id") }; reload++ }
                    }) { Text("Padam", color = MaterialTheme.colorScheme.error) }
                    TextButton(onClick = { edit = null }) { Text("Batal") }
                }
            }
        )
    }
}

@Composable
private fun NumField(label: String, v: String, modifier: Modifier, allowMinus: Boolean = false, onChange: (String) -> Unit) {
    OutlinedTextField(
        v,
        { s -> onChange(s.filterIndexed { i, ch -> ch.isDigit() || (allowMinus && i == 0 && ch == '-') }) },
        modifier,
        label = { Text(label, style = MaterialTheme.typography.labelSmall) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
    )
}
