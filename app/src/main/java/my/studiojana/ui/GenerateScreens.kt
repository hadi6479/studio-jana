package my.studiojana.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import my.studiojana.data.Prefs
import my.studiojana.data.Saved
import my.studiojana.data.SharedInbox
import java.util.Locale

private fun rm(v: Double) = "RM" + String.format(Locale.US, "%.2f", v)

@Composable
fun VideoScreen(vm: VideoVM = viewModel()) {
    // Auto simpan draf prompt setiap kali berubah
    LaunchedEffect(vm.prompt) { Saved.draftVideoPrompt = vm.prompt }
    val savedPrompts by Saved.prompts.collectAsStateWithLifecycle()
    val shared by SharedInbox.uris.collectAsStateWithLifecycle()
    LaunchedEffect(shared) {
        if (shared.isNotEmpty()) {
            vm.addImages(shared, vm.maxImages)
            vm.message = "${minOf(shared.size, vm.maxImages)} gambar diterima. Pilih kategori & prompt, kemudian Jana."
            SharedInbox.clear()
        }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        HeroBanner("🎬", "Jana Video AI", "Omni 1.2 · gambar jadi video · berjalan di latar belakang")

        StepCard(1, "Kategori (wajib)") {
            CategoryPicker(vm.category) { vm.selectCategory(it) }
        }

        StepCard(2, "Gambar rujukan") {
            ChoiceRow(
                "Mod",
                listOf(
                    "sfv" to "Setiap gambar = 1 video (maks 20)",
                    "i2v" to "Gabung dalam 1 video (maks 3)"
                ),
                vm.mode
            ) { vm.mode = it }
            RefImagesRow(vm, max = vm.maxImages)
            FlowHint()
            if (vm.mode == "i2v" && vm.inputs.size > 3) {
                Text(
                    "Mod gabung hanya guna 3 gambar pertama.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
        }

        StepCard(3, "Prompt") {
            ChoiceRow(
                "Cara prompt",
                listOf(
                    "single" to "Satu prompt untuk semua",
                    "random" to "Rawak dari tersimpan (${savedPrompts.size})"
                ),
                vm.promptMode
            ) { vm.promptMode = it }
            if (vm.promptMode == "random") {
                Text(
                    "Setiap video guna prompt berbeza yang dipilih rawak dari ${savedPrompts.size} prompt " +
                        "tersimpan. Tekan Auto Prompt beberapa kali dan \"Simpan prompt\" untuk tambah koleksi.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (savedPrompts.size in 1 until vm.total) {
                    Text(
                        "Nota: ${vm.total} video tapi cuma ${savedPrompts.size} prompt — ada yang akan berulang.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
            ChoiceRow(
                "Gaya Auto Prompt",
                listOf(
                    "hard" to "🔥 Hard sell",
                    "problem" to "🎯 Hook + masalah/penyelesaian",
                    "santai" to "😊 Santai",
                    "cerita" to "📖 Cerita produk"
                ),
                vm.promptStyle
            ) {
                vm.promptStyle = it
                Prefs.promptStyle = it
            }
            PromptBox(vm)
            SavedPromptsBar(vm.prompt) { vm.prompt = it }
        }

        StepCard(4, "Tetapan") {
            ChoiceRow("Nisbah", listOf("9:16" to "9:16 TikTok/Reels", "16:9" to "16:9"), vm.ratio) { vm.ratio = it }
            ChoiceRow("Resolusi", listOf("720" to "720p", "1080" to "1080p"), vm.resolution) { vm.resolution = it }
            ChoiceRow(
                if (vm.mode == "sfv") "Video setiap gambar" else "Bilangan video",
                (1..4).map { "$it" to "$it" },
                vm.count.toString()
            ) { vm.count = it.toInt() }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                InfoPill("${vm.total} video")
                InfoPill("≈ ${rm(vm.total * 0.10)}")
            }
        }

        val missing = vm.missing
        GradientButton(
            text = when {
                vm.category.isBlank() -> "Pilih kategori dulu"
                else -> "✨ Jana ${vm.total} video · ${vm.category}" + if (vm.promptMode == "random") " · rawak" else ""
            },
            enabled = missing == null,
            onClick = { vm.generate() }
        )
        if (missing != null) {
            Text(
                missing,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 8.dp)
            )
        }
        Text(
            "Video dijana satu persatu di latar belakang dan disimpan terus dalam Galeri. Boleh tutup app.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(8.dp))
    }
    MessageToast(vm)
}

@Composable
fun ImageScreen(vm: ImageVM = viewModel()) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        HeroBanner("🖼️", "Jana Gambar AI", "Nano Banana · 1 hingga 4 gambar sekali jana")

        StepCard(0, "Percuma: jana dalam Google Flow") {
            Text(
                "Jana gambar dalam Flow guna akaun kau (percuma), kemudian tekan Share pada gambar " +
                    "dan pilih \"Jana video (Studio Jana)\". Gambar terus masuk ke skrin Video.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            OpenFlowButton()
        }

        StepCard(1, "Gambar rujukan") {
            RefImagesRow(vm, max = 3)
        }

        StepCard(2, "Prompt") {
            PromptBox(vm)
        }

        StepCard(3, "Tetapan") {
            ChoiceRow(
                "Bilangan gambar",
                (1..4).map { "$it" to "$it gambar" },
                vm.count.toString()
            ) { vm.count = it.toInt() }
            ChoiceRow(
                "Nisbah",
                listOf("1:1" to "1:1", "9:16" to "9:16", "16:9" to "16:9", "3:4" to "3:4", "4:3" to "4:3"),
                vm.ratio
            ) { vm.ratio = it }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                InfoPill("${vm.count} gambar")
                InfoPill("≈ ${rm(vm.count * 0.17)} (Gemini)")
            }
        }

        val ready = vm.inputs.isNotEmpty() && vm.prompt.trim().length >= 3
        GradientButton(
            text = if (ready) "✨ Jana ${vm.count} gambar" else "Tambah gambar & prompt dulu",
            enabled = ready,
            onClick = { vm.generate() }
        )
        Text(
            "Jana gambar guna Gemini (Nano Banana) — perlukan Gemini API key dengan billing aktif.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(8.dp))
    }
    MessageToast(vm)
}

private const val FLOW_URL = "https://labs.google/fx/tools/flow"

@Composable
fun OpenFlowButton() {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    androidx.compose.material3.OutlinedButton(
        onClick = {
            try {
                ctx.startActivity(
                    android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(FLOW_URL))
                )
            } catch (e: Exception) {
                android.widget.Toast.makeText(ctx, "Tiada browser untuk buka Flow", android.widget.Toast.LENGTH_SHORT).show()
            }
        },
        modifier = Modifier.padding(top = 2.dp)
    ) { Text("🌐 Buka Google Flow") }
}

@Composable
private fun FlowHint() {
    Text(
        "Tip: jana gambar percuma dalam Flow, kemudian Share → \"Jana video (Studio Jana)\".",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    OpenFlowButton()
}
