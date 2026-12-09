@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package my.studiojana.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import my.studiojana.net.ServerApi
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Halaman aktivasi: user masukkan kod dari admin. Logo ditekan 7 kali = login admin. */
@Composable
fun ActivationScreen() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var code by remember { mutableStateOf("") }
    var err by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var contact by remember { mutableStateOf("" to "") }
    var taps by remember { mutableStateOf(0) }
    var lastTap by remember { mutableStateOf(0L) }
    var showLogin by remember { mutableStateOf(false) }
    val admin by ServerApi.adminUnlocked.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        contact = runCatching { withContext(Dispatchers.IO) { ServerApi.contact() } }.getOrDefault("" to "")
    }

    Surface(Modifier.fillMaxSize()) {
        Column(
            Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Spacer(Modifier.height(32.dp))
            // Logo sama seperti ikon launcher (tekan 7 kali = login admin)
            androidx.compose.foundation.Image(
                painter = androidx.compose.ui.res.painterResource(my.studiojana.R.drawable.ic_launcher_foreground),
                contentDescription = "Studio Jana",
                modifier = Modifier
                    .size(108.dp)
                    .clip(androidx.compose.foundation.shape.RoundedCornerShape(28.dp))
                    .background(androidx.compose.ui.res.colorResource(my.studiojana.R.color.ic_bg))
                    .pointerInput(Unit) {
                    detectTapGestures(onTap = {
                        val now = System.currentTimeMillis()
                        taps = if (now - lastTap < 3000) taps + 1 else 1
                        lastTap = now
                        if (taps >= 7) { taps = 0; showLogin = true }
                    })
                }
            )
            Text("Studio Jana", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Text(
                "Masukkan kod aktivasi daripada admin untuk mula guna app.",
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            OutlinedTextField(
                code, { code = it.uppercase(); err = "" }, Modifier.fillMaxWidth(),
                label = { Text("Kod aktivasi (cth SJ-ABCD-1234)") }, singleLine = true
            )
            if (err.isNotBlank()) Text(err, color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center)
            Button(
                enabled = !busy && code.isNotBlank(),
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    busy = true
                    scope.launch {
                        try {
                            withContext(Dispatchers.IO) { ServerApi.activate(code) }
                        } catch (e: Exception) {
                            err = e.message ?: "Gagal"
                        }
                        busy = false
                    }
                }
            ) { if (busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp) else Text("Aktifkan") }
            Text("Belum ada kod? Langgan dengan admin:", style = MaterialTheme.typography.bodySmall)
            ContactButtons(ctx, contact.first, contact.second)
            if (admin) AdminPanel()
        }
    }
    if (showLogin) AdminLoginDialog(onDismiss = { showLogin = false })
}

@Composable
fun ContactButtons(ctx: Context, telegram: String, whatsapp: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (telegram.isNotBlank()) {
            Button(
                onClick = { openContact(ctx, telegram, false) },
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF229ED9))
            ) { Text("Telegram", color = Color.White) }
        }
        if (whatsapp.isNotBlank()) {
            Button(
                onClick = { openContact(ctx, whatsapp, true) },
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF25D366))
            ) { Text("WhatsApp", color = Color.White) }
        }
        if (telegram.isBlank() && whatsapp.isBlank()) {
            Text("(Admin belum tetapkan hubungan)", style = MaterialTheme.typography.bodySmall)
        }
    }
}

private fun openContact(ctx: Context, v: String, wa: Boolean) {
    val url = when {
        v.startsWith("http") -> v
        wa -> "https://wa.me/" + v.filter { it.isDigit() } + "?text=" + Uri.encode("Salam admin, saya nak langgan Studio Jana")
        else -> "https://t.me/" + v.removePrefix("@")
    }
    runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

private val chipDate = SimpleDateFormat("d MMM", Locale("ms", "MY"))

/** Cip status langganan di bar atas. */
@Composable
fun AccountChip() {
    val a by ServerApi.account.collectAsStateWithLifecycle()
    val acc = a ?: return
    val label = when {
        !acc.active && acc.reason == "expired" -> "⌛ Tamat"
        !acc.active && acc.reason == "no_coins" -> "🪙 0"
        acc.kind == "unlimited" -> "♾" + (if (acc.expiresAt > 0) " · ${chipDate.format(Date(acc.expiresAt))}" else "")
        else -> "🪙 ${acc.coins}"
    }
    AssistChip(onClick = { ServerApi.refreshQuietly() }, label = { Text(label) })
}

/** Popup bila pakej tamat / koin habis / had harian — dengan butang hubungi admin. */
@Composable
fun BlockedDialog() {
    val ctx = LocalContext.current
    val b by ServerApi.blocked.collectAsStateWithLifecycle()
    val bl = b ?: return
    AlertDialog(
        onDismissRequest = { ServerApi.blocked.value = null },
        title = { Text("Langganan diperlukan") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(bl.message)
                Text("Sila langgan / tambah koin dengan admin:", style = MaterialTheme.typography.bodySmall)
                ContactButtons(ctx, bl.telegram, bl.whatsapp)
            }
        },
        confirmButton = { TextButton(onClick = { ServerApi.blocked.value = null }) { Text("Tutup") } },
        dismissButton = {
            OutlinedButton(onClick = {
                ServerApi.blocked.value = null
                ServerApi.signOut()
            }) { Text("Masukkan kod baru") }
        }
    )
}
