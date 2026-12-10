package my.studiojana.ui

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Create
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import java.io.File

@Composable
fun SectionTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
}

@Composable
fun RefImagesRow(vm: BaseGenVM, max: Int) {
    if (vm.inputs.size > 1) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "${vm.inputs.size}/$max gambar",
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = { vm.clearInputs() }) { Text("Buang semua") }
        }
    }
    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(maxItems = maxOf(2, max))
    ) { uris -> vm.addImages(uris, max) }

    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        vm.inputs.forEach { path ->
            Box(Modifier.size(96.dp)) {
                AsyncImage(
                    model = File(path),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(96.dp).clip(RoundedCornerShape(14.dp))
                )
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .padding(4.dp)
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.6f))
                        .clickable { vm.removeInput(path) },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.Close, "Buang", tint = Color.White, modifier = Modifier.size(16.dp))
                }
            }
        }
        if (vm.inputs.size < max) {
            OutlinedCard(
                border = androidx.compose.foundation.BorderStroke(1.5.dp, Brand.Violet.copy(alpha = 0.7f)),
                modifier = Modifier.size(96.dp).clickable {
                    picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                },
                shape = RoundedCornerShape(14.dp)
            ) {
                Box(Modifier.size(96.dp), contentAlignment = Alignment.Center) {
                    if (vm.importing) {
                        CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                    } else {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(Icons.Default.Add, null)
                            Text("Tambah", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun PromptBox(vm: BaseGenVM, extra: (@Composable () -> Unit)? = null) {
    OutlinedTextField(
        value = vm.prompt,
        onValueChange = { vm.prompt = it },
        modifier = Modifier.fillMaxWidth().heightIn(min = 130.dp),
        placeholder = { Text("Tulis prompt sendiri, atau tekan Auto Prompt. Boleh tulis nota ringkas dulu (cth: harga RM29, beli 2 percuma 1)") },
    )
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        verticalAlignment = Alignment.CenterVertically
    ) {
        OutlinedButton(onClick = { vm.autoPrompt() }, enabled = !vm.autoBusy) {
            if (vm.autoBusy) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
            } else {
                Icon(Icons.Default.Create, null, Modifier.size(18.dp))
            }
            Spacer(Modifier.width(8.dp))
            Text("Auto Prompt (AI)")
        }
        if (extra != null) {
            Spacer(Modifier.width(8.dp))
            extra()
        }
        Spacer(Modifier.width(8.dp))
        TextButton(onClick = { vm.prompt = "" }) { Text("Kosongkan") }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChoiceRow(label: String, options: List<Pair<String, String>>, selected: String, onSelect: (String) -> Unit) {
    Column {
        Text(label, style = MaterialTheme.typography.labelLarge)
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            options.forEach { (value, text) ->
                FilterChip(
                    selected = selected == value,
                    onClick = { onSelect(value) },
                    label = { Text(text) },
                    leadingIcon = if (selected == value) {
                        { Icon(Icons.Default.Check, null, Modifier.size(16.dp)) }
                    } else null,
                    shape = RoundedCornerShape(14.dp)
                )
            }
        }
    }
}

@Composable
fun MessageToast(vm: BaseGenVM) {
    val ctx = LocalContext.current
    val msg = vm.message
    LaunchedEffect(msg) {
        if (msg != null) {
            Toast.makeText(ctx, msg, Toast.LENGTH_LONG).show()
            vm.message = null
        }
    }
}
