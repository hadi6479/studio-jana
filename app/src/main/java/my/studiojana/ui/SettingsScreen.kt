package my.studiojana.ui

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.Image
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Button
import androidx.compose.material3.Switch
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import my.studiojana.data.Prefs
import my.studiojana.net.KzApi

@Composable
fun SettingsScreen() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var kzKey by remember { mutableStateOf(Prefs.kzApiKey) }
    var nxKey by remember { mutableStateOf(Prefs.nxApiKey) }
    var nxChecking by remember { mutableStateOf(false) }
    var email by remember { mutableStateOf(Prefs.kzEmail) }
    var pw by remember { mutableStateOf(Prefs.kzPassword) }
    var gemKey by remember { mutableStateOf(Prefs.geminiKey) }
    var promptModel by remember { mutableStateOf(Prefs.promptModel) }
    var imageModel by remember { mutableStateOf(Prefs.imageModel) }
    var template by remember { mutableStateOf(Prefs.videoTemplate) }
    var wmCrop by remember { mutableStateOf(Prefs.watermarkCrop) }
    var wmMode by remember { mutableStateOf(Prefs.wmMode) }
    var stickerText by remember { mutableStateOf(Prefs.stickerText) }
    var stickerPos by remember { mutableStateOf(Prefs.stickerPos) }
    var up1080 by remember { mutableStateOf(Prefs.upscale1080) }
    var stShape by remember { mutableStateOf(Prefs.stickerShape) }
    var stSize by remember { mutableStateOf(Prefs.stickerSize) }
    var offX by remember { mutableStateOf(Prefs.stickerOffX) }
    var offY by remember { mutableStateOf(Prefs.stickerOffY) }
    var testing by remember { mutableStateOf(false) }

    fun save() {
        val hadNx = Prefs.nxApiKey.isNotBlank()
        Prefs.nxApiKey = nxKey
        // Key Nexabot baru diisi: jadikan Nexabot penyedia utama video & gambar
        if (!hadNx && nxKey.isNotBlank()) {
            Prefs.videoProvider = "nexabot"
            Prefs.imageProvider = "nexabot"
        }
        Prefs.kzApiKey = kzKey
        if (email.trim() != Prefs.kzEmail || pw.trim() != Prefs.kzPassword) Prefs.kzToken = ""
        Prefs.kzEmail = email
        Prefs.kzPassword = pw
        Prefs.geminiKey = gemKey
        Prefs.promptModel = promptModel.ifBlank { Prefs.DEFAULT_PROMPT_MODEL }
        Prefs.videoTemplate = template
        Prefs.watermarkCrop = wmCrop
        Prefs.wmMode = wmMode
        Prefs.stickerText = stickerText.ifBlank { "PROMO" }
        Prefs.stickerPos = stickerPos
        Prefs.upscale1080 = up1080
        Prefs.stickerShape = stShape
        Prefs.stickerSize = stSize
        Prefs.stickerOffX = offX
        Prefs.stickerOffY = offY
        Prefs.imageModel = imageModel.ifBlank { "gemini-2.5-flash-image" }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        SectionTitle("Nexabot (video Omni 1.2 / Veo 3.1 & gambar Nano Banana Pro)")
        Text(
            "Ambil API key di nexabot.id/api-keys. Omni 0.3 kredit/video · Veo 0.05 · gambar 0.5 (1 kredit = Rp1,000).",
            style = MaterialTheme.typography.bodySmall
        )
        OutlinedTextField(
            nxKey, { nxKey = it }, Modifier.fillMaxWidth(),
            label = { Text("API key Nexabot (nxb_…)") }, singleLine = true,
            visualTransformation = PasswordVisualTransformation()
        )
        OutlinedButton(enabled = !nxChecking && nxKey.isNotBlank(), onClick = {
            save()
            nxChecking = true
            scope.launch {
                val msg = try {
                    val c = withContext(Dispatchers.IO) { my.studiojana.net.NexaApi.credit() }
                    "Nexabot berfungsi ✅ Baki: $c kredit"
                } catch (e: Exception) {
                    e.message ?: "Gagal"
                }
                nxChecking = false
                Toast.makeText(ctx, msg, Toast.LENGTH_LONG).show()
            }
        }) {
            if (nxChecking) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
            else Text("Semak baki kredit")
        }

        HorizontalDivider()
        SectionTitle("KZMart (video Omni 1.2)")
        Text(
            "Cukup isi API key dari Developer Package KZMart.",
            style = MaterialTheme.typography.bodySmall
        )
        OutlinedTextField(kzKey, { kzKey = it }, Modifier.fillMaxWidth(), label = { Text("API key (kzm_live_…)") }, singleLine = true)
        OutlinedTextField(email, { email = it }, Modifier.fillMaxWidth(), label = { Text("Email KZMart (tidak wajib)") }, singleLine = true)
        OutlinedTextField(
            pw, { pw = it }, Modifier.fillMaxWidth(),
            label = { Text("Kata laluan (tidak wajib)") }, singleLine = true,
            visualTransformation = PasswordVisualTransformation()
        )

        HorizontalDivider()
        SectionTitle("Gemini (Auto Prompt & gambar)")
        Text(
            "Ambil key percuma di aistudio.google.com. Auto Prompt guna free tier. Jana gambar perlukan billing aktif.",
            style = MaterialTheme.typography.bodySmall
        )
        OutlinedTextField(
            gemKey, { gemKey = it }, Modifier.fillMaxWidth(),
            label = { Text("Gemini API key") }, singleLine = true,
            visualTransformation = PasswordVisualTransformation()
        )
        OutlinedTextField(promptModel, { promptModel = it }, Modifier.fillMaxWidth(), label = { Text("Model Auto Prompt") }, singleLine = true)

        HorizontalDivider()
        SectionTitle("Proses video selepas siap")
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Besarkan ke 1080p (720p jadi 1080p)", Modifier.weight(1f))
            Switch(checked = up1080, onCheckedChange = { up1080 = it })
        }
        ChoiceRow(
            "Watermark",
            listOf(
                "sticker" to "Sticker sendiri",
                "crop" to "Potong logo",
                "both" to "Potong + sticker",
                "none" to "Tiada"
            ),
            wmMode
        ) { wmMode = it }
        if (wmMode == "crop" || wmMode == "both") {
            ChoiceRow(
                "Potongan bucu kanan bawah",
                listOf("6" to "6%", "8" to "8%", "10" to "10%", "12" to "12%", "15" to "15%"),
                wmCrop.toString()
            ) { wmCrop = it.toInt() }
        }
        if (wmMode == "sticker" || wmMode == "both") {
            ChoiceRow(
                "Bentuk sticker",
                listOf("round" to "Bulat bergerigi", "box" to "Kotak"),
                stShape
            ) { stShape = it }
            OutlinedTextField(
                stickerText, { stickerText = it.take(20) }, Modifier.fillMaxWidth(),
                label = { Text("Tulisan sticker") }, singleLine = true
            )
            ChoiceRow(
                "Saiz",
                listOf(10, 12, 14, 16, 18, 22).map { "$it" to "$it%" },
                stSize.toString()
            ) { stSize = it.toInt() }
            ChoiceRow(
                "Kedudukan",
                listOf("br" to "Kanan bawah", "bl" to "Kiri bawah", "tr" to "Kanan atas", "tl" to "Kiri atas"),
                stickerPos
            ) { stickerPos = it; offX = 0; offY = 0 }

            Text("Laras kedudukan (1% setiap tekan)", style = MaterialTheme.typography.labelLarge)
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(onClick = { offY -= 1 }) { Text("⬆") }
                Spacer(Modifier.width(6.dp))
                OutlinedButton(onClick = { offY += 1 }) { Text("⬇") }
                Spacer(Modifier.width(6.dp))
                OutlinedButton(onClick = { offX -= 1 }) { Text("⬅") }
                Spacer(Modifier.width(6.dp))
                OutlinedButton(onClick = { offX += 1 }) { Text("➡") }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "X: ${if (offX > 0) "+" else ""}$offX%  ·  Y: ${if (offY > 0) "+" else ""}$offY%",
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.weight(1f)
                )
                androidx.compose.material3.TextButton(onClick = { offX = 0; offY = 0 }) { Text("Set semula") }
            }

            // Pratonton dalam bingkai 9:16
            Text("Pratonton (bingkai 9:16):", style = MaterialTheme.typography.labelLarge)
            val preview = remember(stickerText, stShape, stSize) {
                my.studiojana.work.VideoPost.stickerBitmap(stickerText, 1080, stShape, stSize).asImageBitmap()
            }
            androidx.compose.foundation.layout.BoxWithConstraints(
                Modifier
                    .width(180.dp)
                    .aspectRatio(9f / 16f)
                    .clip(androidx.compose.foundation.shape.RoundedCornerShape(12.dp))
                    .background(androidx.compose.ui.graphics.Color(0xFF3A3F55))
            ) {
                val (bx, by) = my.studiojana.work.VideoPost.baseCenter(stickerPos)
                val fx = (bx + offX / 100f).coerceIn(0f, 1f)
                val fy = (by + offY / 100f).coerceIn(0f, 1f)
                val scale = maxWidth.value / 1080f
                val pw = (preview.width * scale).dp
                val ph = (preview.height * scale).dp
                Image(
                    bitmap = preview,
                    contentDescription = null,
                    modifier = Modifier
                        .size(pw, ph)
                        .offset(
                            x = (maxWidth.value * fx - pw.value / 2f).dp,
                            y = (maxHeight.value * fy - ph.value / 2f).dp
                        )
                )
            }
        }
        Text(
            "Tekan Simpan. Tetapan ini digunakan untuk video yang siap selepas ini.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        HorizontalDivider()
        SectionTitle("Templat Auto Prompt video")
        Text(
            "Teks asas ini diletak di depan setiap prompt video. Auto Prompt tambah dialog promosi " +
                "15 saat dalam Bahasa Melayu selepasnya.",
            style = MaterialTheme.typography.bodySmall
        )
        OutlinedTextField(
            template, { template = it }, Modifier.fillMaxWidth(),
            label = { Text("Templat asas") }, minLines = 4
        )
        androidx.compose.material3.TextButton(onClick = { template = Prefs.DEFAULT_VIDEO_TEMPLATE }) {
            Text("Set semula templat asal")
        }
        OutlinedTextField(imageModel, { imageModel = it }, Modifier.fillMaxWidth(), label = { Text("Model gambar") }, singleLine = true)

        Row(verticalAlignment = Alignment.CenterVertically) {
            Button(onClick = {
                save()
                Toast.makeText(ctx, "Tetapan disimpan", Toast.LENGTH_SHORT).show()
            }) { Text("Simpan") }
            Spacer(Modifier.width(12.dp))
            OutlinedButton(enabled = !testing, onClick = {
                save()
                testing = true
                scope.launch {
                    val msg = try {
                        val n = withContext(Dispatchers.IO) { KzApi.test() }
                        "API key KZMart berfungsi ✅ ($n job dalam akaun)"
                    } catch (e: Exception) {
                        e.message ?: "Gagal"
                    }
                    testing = false
                    Toast.makeText(ctx, msg, Toast.LENGTH_LONG).show()
                }
            }) {
                if (testing) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                else Text("Uji KZMart")
            }
        }
        Text(
            "Semua key disimpan dalam telefon ini sahaja.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
