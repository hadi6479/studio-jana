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
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import java.util.Locale

@Composable
fun VideoScreen(vm: VideoVM = viewModel()) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        SectionTitle("1. Gambar rujukan")
        ChoiceRow(
            "Mod",
            listOf("sfv" to "Frame pertama (1 gambar)", "i2v" to "Ingredients (multi-gambar)"),
            vm.mode
        ) { vm.mode = it }
        RefImagesRow(vm, max = if (vm.mode == "sfv") 1 else 4)
        if (vm.mode == "sfv" && vm.inputs.size > 1) {
            Text(
                "Mod frame pertama hanya guna gambar pertama.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error
            )
        }

        SectionTitle("2. Prompt")
        PromptBox(vm)

        SectionTitle("3. Tetapan")
        ChoiceRow("Nisbah", listOf("9:16" to "9:16 (TikTok/Reels)", "16:9" to "16:9"), vm.ratio) { vm.ratio = it }
        ChoiceRow("Resolusi", listOf("720" to "720p", "1080" to "1080p"), vm.resolution) { vm.resolution = it }
        ChoiceRow("Bilangan video", (1..4).map { "$it" to "$it" }, vm.count.toString()) { vm.count = it.toInt() }
        Text(
            "Anggaran kos KZMart: RM" + String.format(Locale.US, "%.2f", vm.count * 0.10),
            style = MaterialTheme.typography.bodySmall
        )

        Button(onClick = { vm.generate() }, modifier = Modifier.fillMaxWidth().height(52.dp)) {
            Text("Jana ${vm.count} video")
        }
        Text(
            "Video dijana di latar belakang dan disimpan terus dalam Galeri app. Boleh tutup app.",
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
