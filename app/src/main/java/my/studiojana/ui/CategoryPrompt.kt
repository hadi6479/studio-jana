package my.studiojana.ui

import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import my.studiojana.data.Saved

/** Pilih kategori (wajib sebelum generate). Boleh tambah atau padam kategori. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CategoryPicker(selected: String, onSelect: (String) -> Unit) {
    val ctx = LocalContext.current
    val cats by Saved.categories.collectAsStateWithLifecycle()
    var showAdd by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var manage by remember { mutableStateOf(false) }

    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        cats.forEach { c ->
            FilterChip(selected = selected == c, onClick = { onSelect(c) }, label = { Text(c) })
        }
        AssistChip(
            onClick = { showAdd = true },
            label = { Text("Tambah kategori") },
            leadingIcon = { Icon(Icons.Default.Add, null) }
        )
        if (cats.isNotEmpty()) {
            AssistChip(
                onClick = { manage = true },
                label = { Text("Urus / padam") },
                leadingIcon = { Icon(Icons.Default.Delete, null) }
            )
        }
    }
    if (cats.isEmpty()) {
        Text(
            "Belum ada kategori. Tekan \"Tambah kategori\" dulu.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error
        )
    } else if (selected.isBlank()) {
        Text(
            "Pilih satu kategori sebelum generate.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error
        )
    } else {
        TextButton(onClick = { confirmDelete = true }) {
            Text("Padam kategori \"$selected\"", style = MaterialTheme.typography.bodySmall)
        }
    }

    if (manage) {
        AlertDialog(
            onDismissRequest = { manage = false },
            title = { Text("Urus kategori") },
            text = {
                LazyColumn(Modifier.heightIn(max = 420.dp)) {
                    items(cats) { c ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(c, Modifier.weight(1f).padding(vertical = 10.dp))
                            IconButton(onClick = {
                                Saved.removeCategory(c)
                                if (selected == c) onSelect("")
                            }) { Icon(Icons.Default.Delete, "Padam $c", tint = MaterialTheme.colorScheme.error) }
                        }
                        HorizontalDivider()
                    }
                }
            },
            confirmButton = { TextButton(onClick = { manage = false }) { Text("Siap") } }
        )
    }

    if (showAdd) {
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAdd = false },
            title = { Text("Kategori baharu") },
            text = {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    singleLine = true,
                    placeholder = { Text("Contoh: Kasut, Skincare, Baju") }
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    if (Saved.addCategory(name)) {
                        onSelect(name.trim())
                        showAdd = false
                    } else {
                        Toast.makeText(ctx, "Nama kosong atau kategori sudah wujud", Toast.LENGTH_SHORT).show()
                    }
                }) { Text("Tambah") }
            },
            dismissButton = { TextButton(onClick = { showAdd = false }) { Text("Batal") } }
        )
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Padam kategori \"$selected\"?") },
            text = { Text("Video yang sudah dijana dalam kategori ini tidak akan dipadam.") },
            confirmButton = {
                TextButton(onClick = {
                    Saved.removeCategory(selected)
                    onSelect("")
                    confirmDelete = false
                }) { Text("Padam", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Batal") } }
        )
    }
}

/** Butang simpan prompt + senarai prompt tersimpan. */
@Composable
fun SavedPromptsBar(current: String, onPick: (String) -> Unit) {
    val ctx = LocalContext.current
    val prompts by Saved.prompts.collectAsStateWithLifecycle()
    var show by remember { mutableStateOf(false) }

    Row(verticalAlignment = Alignment.CenterVertically) {
        TextButton(onClick = {
            if (current.trim().length < 3) {
                Toast.makeText(ctx, "Prompt terlalu pendek", Toast.LENGTH_SHORT).show()
            } else {
                Saved.savePrompt(current)
                Toast.makeText(ctx, "Prompt disimpan", Toast.LENGTH_SHORT).show()
            }
        }) { Text("Simpan prompt") }
        TextButton(onClick = { show = true }, enabled = prompts.isNotEmpty()) {
            Text("Prompt tersimpan (${prompts.size})")
        }
    }

    if (show) {
        AlertDialog(
            onDismissRequest = { show = false },
            title = { Text("Prompt tersimpan") },
            text = {
                LazyColumn(Modifier.heightIn(max = 420.dp)) {
                    items(prompts) { p ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                p,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable {
                                        onPick(p)
                                        show = false
                                    }
                                    .padding(vertical = 10.dp)
                            )
                            IconButton(onClick = { Saved.removePrompt(p) }) {
                                Icon(Icons.Default.Delete, "Padam prompt")
                            }
                        }
                        HorizontalDivider()
                    }
                }
            },
            confirmButton = { TextButton(onClick = { show = false }) { Text("Tutup") } }
        )
    }
}
