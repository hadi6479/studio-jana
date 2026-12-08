package my.studiojana.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import my.studiojana.data.Saved
import java.util.Locale

@Composable
fun VideoScreen(vm: VideoVM = viewModel()) {
    // Auto simpan draf prompt setiap kali berubah
    LaunchedEffect(vm.prompt) { Saved.draftVideoPrompt = vm.prompt }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        SectionTitle("1. Kategori (wajib)")
        CategoryPicker(vm.category) { vm.selectCategory(it) }

        SectionTitle("2. Gambar rujukan")
        ChoiceRow(
            "Mod",
            listOf(
                "sfv" to "Setiap gambar = 1 video (maks 20)",
                "i2v" to "Gabung gambar dalam 1 video (maks 3)"
            ),
            vm.mode
        ) { vm.mode = it }
        RefImagesRow(vm, max = vm.maxImages)
        if (vm.mode == "i2v" && vm.inputs.size > 3) {
            Text(
                "Mod gabung hanya guna 3 gambar pertama.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error
            )
        }

        SectionTitle("3. Prompt")
        val savedPrompts by Saved.prompts.collectAsStateWithLifecycle()
        ChoiceRow(
            "Cara prompt",
            listOf(
                "single" to "Satu prompt untuk semua",
                "random" to "Random dari prompt tersimpan (${savedPrompts.size})"
            ),
            vm.promptMode
        ) { vm.promptMode = it }
        if (vm.promptMode == "random") {
            Text(
                "Setiap video akan guna prompt berbeza yang dipilih secara rawak dari ${savedPrompts.size} " +
                    "prompt tersimpan, jadi hasilnya berlainan. Tulis prompt baharu di bawah dan tekan " +
                    "\"Simpan prompt\" untuk tambah ke senarai.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (savedPrompts.size in 1 until vm.total) {
                Text(
                    "Nota: ${vm.total} video tapi cuma ${savedPrompts.size} prompt — ada prompt yang akan berulang.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
        }
        PromptBox(vm)
        SavedPromptsBar(vm.prompt) { vm.prompt = it }

        SectionTitle("4. Tetapan")
        ChoiceRow("Nisbah", listOf("9:16" to "9:16 (TikTok/Reels)", "16:9" to "16:9"), vm.ratio) { vm.ratio = it }
        ChoiceRow("Resolusi", listOf("720" to "720p", "1080" to "1080p"), vm.resolution) { vm.resolution = it }
        ChoiceRow(
            if (vm.mode == "sfv") "Video setiap gambar" else "Bilangan video",
            (1..4).map { "$it" to "$it" },
            vm.count.toString()
        ) { vm.count = it.toInt() }
        Text(
            "Jumlah: ${vm.total} video · anggaran kos KZMart RM" +
                String.format(Locale.US, "%.2f", vm.total * 0.10),
            style = MaterialTheme.typography.bodySmall
        )

        val missing = vm.missing
        Button(
            onClick = { vm.generate() },
            enabled = missing == null,
            modifier = Modifier.fillMaxWidth().height(52.dp)
        ) {
            Text(
                if (vm.category.isBlank()) "Pilih kategori dulu"
                else "Jana ${vm.total} video · ${vm.category}" + if (vm.promptMode == "random") " · rawak" else ""
            )
        }
        if (missing != null) {
            Text(missing, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }
        Text(
            "Video dijana di latar belakang satu persatu dan disimpan terus dalam Galeri. Boleh tutup app.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
    MessageToast(vm)
}

@Composable
fun ImageScreen(vm: ImageVM = viewModel()) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        SectionTitle("1. Gambar rujukan")
        RefImagesRow(vm, max = 3)

        SectionTitle("2. Prompt")
        PromptBox(vm)

        SectionTitle("3. Tetapan")
        ChoiceRow(
            "Nisbah",
            listOf("1:1" to "1:1", "9:16" to "9:16", "16:9" to "16:9", "3:4" to "3:4", "4:3" to "4:3"),
            vm.ratio
        ) { vm.ratio = it }

        Button(onClick = { vm.generate() }, modifier = Modifier.fillMaxWidth().height(52.dp)) {
            Text("Jana ${vm.count} gambar")
        }
        Text(
            "Jana gambar guna Gemini (Nano Banana) — perlukan Gemini API key berbayar.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
    MessageToast(vm)
}
