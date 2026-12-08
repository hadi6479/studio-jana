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
import androidx.compose.material3.Button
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
    var email by remember { mutableStateOf(Prefs.kzEmail) }
    var pw by remember { mutableStateOf(Prefs.kzPassword) }
    var gemKey by remember { mutableStateOf(Prefs.geminiKey) }
    var promptModel by remember { mutableStateOf(Prefs.promptModel) }
    var imageModel by remember { mutableStateOf(Prefs.imageModel) }
    var template by remember { mutableStateOf(Prefs.videoTemplate) }
    var wmCrop by remember { mutableStateOf(Prefs.watermarkCrop) }
    var testing by remember { mutableStateOf(false) }

    fun save() {
        Prefs.kzApiKey = kzKey
        if (email.trim() != Prefs.kzEmail || pw.trim() != Prefs.kzPassword) Prefs.kzToken = ""
        Prefs.kzEmail = email
        Prefs.kzPassword = pw
        Prefs.geminiKey = gemKey
        Prefs.promptModel = promptModel.ifBlank { Prefs.DEFAULT_PROMPT_MODEL }
        Prefs.videoTemplate = template
        Prefs.watermarkCrop = wmCrop
        Prefs.imageModel = imageModel.ifBlank { "gemini-2.5-flash-image" }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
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
        SectionTitle("Buang watermark video")
        Text(
            "Selepas video dimuat turun, app potong sedikit bucu kanan bawah (tempat logo) dan besarkan " +
                "semula ke saiz asal. Kalau logo masih nampak, naikkan peratus.",
            style = MaterialTheme.typography.bodySmall
        )
        ChoiceRow(
            "Potongan",
            listOf("0" to "Tutup", "6" to "6%", "8" to "8%", "10" to "10%", "12" to "12%", "15" to "15%"),
            wmCrop.toString()
        ) { wmCrop = it.toInt() }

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
                else Text("Uji API key")
            }
        }
        Text(
            "Semua key disimpan dalam telefon ini sahaja.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
