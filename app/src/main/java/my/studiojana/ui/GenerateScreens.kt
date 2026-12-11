package my.studiojana.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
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
private fun cr(v: Double) = String.format(Locale.US, "%.2f", v)

@Composable
fun VideoScreen(vm: VideoVM = viewModel()) {
    // Auto simpan draf prompt setiap kali berubah
    LaunchedEffect(vm.prompt) { Saved.draftVideoPrompt = vm.prompt }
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
        HeroBanner(
            "🎬", "Jana Video AI",
            (if (vm.isVeo) "Veo 3.1" else "Omni 1.2") + " · gambar jadi video · berjalan di latar belakang"
        )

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
                    "random" to "🎲 Prompt rawak setiap gambar (AI)"
                ),
                vm.promptMode
            ) { vm.promptMode = it }
            if (vm.promptMode == "random") {
                RandomPromptsSection(vm)
            } else {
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
                var showOld by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(false) }
                val catMap by Saved.catPrompts.collectAsStateWithLifecycle()
                val nOld = catMap[vm.category]?.size ?: 0
                PromptBox(vm) {
                    androidx.compose.material3.OutlinedButton(onClick = {
                        if (vm.category.isBlank()) vm.message = "Pilih kategori dulu" else showOld = true
                    }) { Text("📂 Guna prompt lama ($nOld)") }
                }
                SavedPromptsBar(vm.prompt, onSave = { vm.saveToCategory(vm.prompt) }) { vm.prompt = it }
                if (showOld) {
                    SavedPromptsDialog(
                        category = vm.category,
                        multi = false,
                        onPickOne = { vm.prompt = it },
                        onDismiss = { showOld = false }
                    )
                }
            }
        }

        StepCard(4, "Tetapan") {
            run {
                ChoiceRow(
                    "Model",
                    listOf("omni" to "Omni 1.2 (default)", "veo" to "Veo 3.1"),
                    vm.nxModel
                ) { vm.selectModel(it) }
                if (vm.isVeo) {
                    Text(
                        "Veo 3.1: video 8 saat dengan audio, maks 3 gambar rujukan, resolusi ditetapkan server.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            ChoiceRow("Nisbah", listOf("9:16" to "9:16 TikTok/Reels", "16:9" to "16:9"), vm.ratio) { vm.ratio = it }
            if (!vm.isVeo) {
                ChoiceRow("Resolusi", listOf("720" to "720p", "1080" to "1080p"), vm.resolution) { vm.resolution = it }
            }
            ChoiceRow(
                if (vm.mode == "sfv") "Video setiap gambar" else "Bilangan video",
                (1..4).map { "$it" to "$it" },
                vm.count.toString()
            ) { vm.count = it.toInt() }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                InfoPill("${vm.total} video")
                val acc by my.studiojana.net.ServerApi.account.collectAsStateWithLifecycle()
                val per = acc?.let { if (vm.isVeo) it.costVeo else it.costOmni } ?: 1
                InfoPill(if (acc?.kind == "unlimited") "Unlimited" else "${vm.total * per} koin")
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
        HeroBanner(
            "🖼️", "Jana Gambar AI",
            (if (vm.provider == "nexabot") "Nano Banana Pro" else "Nano Banana (Gemini)") +
                " · 1 hingga 4 gambar sekali jana"
        )

        StepCard(0, "Percuma: jana dalam Google Flow") {
            Text(
                "Jana gambar dalam Flow guna akaun anda (percuma), kemudian tekan Share pada gambar " +
                    "dan pilih \"Jana video (Studio Jana)\". Gambar terus masuk ke skrin Video.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            OpenFlowButton()
        }

        StepCard(1, if (vm.provider == "nexabot") "Gambar rujukan (pilihan)" else "Gambar rujukan") {
            if (vm.provider == "nexabot") {
                Text(
                    "Tanpa gambar: jana dari prompt (Nano Banana Pro). Dengan gambar: AI ubah / guna gambar " +
                        "anda sebagai rujukan (image to image, Nano Banana Pro 2.1).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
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
                if (vm.provider == "nexabot") {
                    my.studiojana.net.NexaApi.IMAGE_ASPECTS.map { it to it }
                } else {
                    listOf("1:1" to "1:1", "9:16" to "9:16", "16:9" to "16:9", "3:4" to "3:4", "4:3" to "4:3")
                },
                vm.ratio
            ) { vm.ratio = it }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                InfoPill("${vm.count} gambar")
                val acc by my.studiojana.net.ServerApi.account.collectAsStateWithLifecycle()
                val per = if (vm.provider == "nexabot" && vm.inputs.isNotEmpty()) (acc?.costImageRef ?: 2) else (acc?.costImage ?: 1)
                InfoPill(if (acc?.kind == "unlimited") "Unlimited" else "${vm.count * per} koin")
            }
        }

        val needImg = vm.provider != "nexabot"
        val ready = (!needImg || vm.inputs.isNotEmpty()) && vm.prompt.trim().length >= 3
        GradientButton(
            text = if (ready) "✨ Jana ${vm.count} gambar" else if (needImg) "Tambah gambar & prompt dulu" else "Tulis prompt dulu",
            enabled = ready,
            onClick = { vm.generate() }
        )
        Text(
            if (vm.provider == "nexabot" && vm.inputs.isNotEmpty()) "Image to image guna Nano Banana Pro 2.1." else "Jana gambar guna Nano Banana Pro.",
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

/** Mod rawak: AI tulis prompt berbeza untuk setiap gambar / setiap video. */
@Composable
private fun RandomPromptsSection(vm: VideoVM) {
    Text(
        "AI akan tulis ${vm.total} prompt berbeza — satu untuk setiap video, ikut gambar masing-masing " +
            "(gaya & pembukaan dirawak). Tulis nota di bawah kalau ada harga/promo untuk diselitkan.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    androidx.compose.material3.OutlinedTextField(
        value = if (vm.prompt.contains("she say:")) "" else vm.prompt,
        onValueChange = { vm.prompt = it },
        modifier = Modifier.fillMaxWidth(),
        label = { Text("Nota (pilihan): cth harga RM29, beli 2 percuma 1") },
        maxLines = 3
    )
    var showOld by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(false) }
    var swapFor by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableIntStateOf(-1) }
    val catMap by Saved.catPrompts.collectAsStateWithLifecycle()
    val nOld = catMap[vm.category]?.size ?: 0
    androidx.compose.material3.Button(
        onClick = { vm.makeRandomPrompts() },
        enabled = !vm.randomBusy && vm.inputs.isNotEmpty()
    ) {
        if (vm.randomBusy) {
            androidx.compose.material3.CircularProgressIndicator(
                Modifier.size(18.dp), strokeWidth = 2.dp,
                color = MaterialTheme.colorScheme.onPrimary
            )
            Spacer(Modifier.width(8.dp))
            Text("Menjana ${vm.randomProgress}…")
        } else {
            Text(if (vm.randomPrompts.isEmpty()) "🎲 Jana ${vm.total} prompt rawak" else "🎲 Jana semula ${vm.total} prompt")
        }
    }
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        androidx.compose.material3.OutlinedButton(
            onClick = { if (vm.category.isBlank()) vm.message = "Pilih kategori dulu" else showOld = true },
            enabled = !vm.randomBusy && vm.inputs.isNotEmpty()
        ) { Text("📂 Guna prompt lama ($nOld)") }
        if (vm.randomPrompts.isNotEmpty()) {
            androidx.compose.material3.OutlinedButton(
                onClick = { vm.saveAllRandom() },
                enabled = !vm.randomBusy
            ) { Text("💾 Simpan semua") }
        }
    }
    if (showOld) {
        SavedPromptsDialog(
            category = vm.category,
            multi = true,
            total = vm.total,
            onRandomAll = { vm.useSavedPrompts() },
            onManual = { vm.useSavedPrompts(it) },
            onDismiss = { showOld = false }
        )
    }
    if (swapFor >= 0) {
        val i = swapFor
        SavedPromptsDialog(
            category = vm.category,
            multi = false,
            onPickOne = { vm.setOneFromSaved(i, it) },
            onDismiss = { swapFor = -1 }
        )
    }
    if (vm.randomPrompts.isNotEmpty() && !vm.randomReady && !vm.randomBusy) {
        Text(
            "Gambar, mod atau bilangan sudah berubah — tekan Jana semula.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error
        )
    }
    val ctxRandom = androidx.compose.ui.platform.LocalContext.current
    val perImage = if (vm.mode == "sfv") vm.count.coerceAtLeast(1) else Int.MAX_VALUE
    vm.randomPrompts.forEachIndexed { i, p ->
        val imgIdx = if (vm.mode == "sfv") i / perImage else 0
        Row(verticalAlignment = androidx.compose.ui.Alignment.Top) {
            vm.inputs.getOrNull(imgIdx)?.let { path ->
                coil.compose.AsyncImage(
                    model = java.io.File(path),
                    contentDescription = null,
                    contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                    modifier = Modifier.size(56.dp)
                        .clip(androidx.compose.foundation.shape.RoundedCornerShape(10.dp))
                )
            }
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                val busyOne = i in vm.regenBusy
                androidx.compose.material3.OutlinedTextField(
                    value = p,
                    onValueChange = { vm.editRandomPrompt(i, it) },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Video ${i + 1}") },
                    textStyle = MaterialTheme.typography.bodySmall,
                    maxLines = 4,
                    enabled = !busyOne
                )
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
                ) {
                    androidx.compose.material3.TextButton(
                        onClick = { vm.regenerateOne(i) },
                        enabled = !busyOne && !vm.randomBusy
                    ) {
                        if (busyOne) {
                            androidx.compose.material3.CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(6.dp))
                            Text("Menjana…", style = MaterialTheme.typography.labelMedium)
                        } else Text("🔄 Jana semula", style = MaterialTheme.typography.labelMedium)
                    }
                    androidx.compose.material3.TextButton(onClick = {
                        val cm = ctxRandom.getSystemService(android.content.ClipboardManager::class.java)
                        cm.setPrimaryClip(android.content.ClipData.newPlainText("Prompt video ${i + 1}", p))
                        android.widget.Toast.makeText(ctxRandom, "Prompt video ${i + 1} disalin", android.widget.Toast.LENGTH_SHORT).show()
                    }) { Text("📋 Salin", style = MaterialTheme.typography.labelMedium) }
                    androidx.compose.material3.TextButton(onClick = { vm.saveToCategory(p) }) {
                        Text("💾 Simpan", style = MaterialTheme.typography.labelMedium)
                    }
                    androidx.compose.material3.TextButton(
                        onClick = { if (vm.category.isBlank()) vm.message = "Pilih kategori dulu" else swapFor = i },
                        enabled = !busyOne && !vm.randomBusy
                    ) { Text("📂 Tukar", style = MaterialTheme.typography.labelMedium) }
                }
            }
        }
    }
}
