package my.studiojana.ui

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import my.studiojana.data.Admin

/**
 * Login admin (dibuka dari butang tersembunyi dalam Tetapan).
 * Kali pertama: cipta kata laluan. Lupa kata laluan: reset — padam semua API key.
 */
@Composable
fun AdminLoginDialog(onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val setup = !Admin.isSetUp
    var pw by remember { mutableStateOf("") }
    var pw2 by remember { mutableStateOf("") }
    var err by remember { mutableStateOf("") }
    var confirmReset by remember { mutableStateOf(false) }

    if (confirmReset) {
        AlertDialog(
            onDismissRequest = { confirmReset = false },
            title = { Text("Reset login admin?") },
            text = {
                Text(
                    "Kata laluan admin DAN semua API key (Nexabot, KZMart, Gemini) akan dipadam dari telefon ini. " +
                        "Selepas itu cipta kata laluan baru dan isi semula key."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    Admin.resetAll()
                    confirmReset = false
                    pw = ""; pw2 = ""; err = ""
                    Toast.makeText(ctx, "Login admin & semua key telah dipadam", Toast.LENGTH_LONG).show()
                    onDismiss()
                }) { Text("Reset", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmReset = false }) { Text("Batal") } }
        )
        return
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (setup) "Cipta kata laluan admin" else "Login admin") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (setup) {
                    Text(
                        "Hanya admin boleh ubah API key & tetapan sensitif. Simpan kata laluan ini baik-baik.",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                OutlinedTextField(
                    pw, { pw = it; err = "" }, Modifier.fillMaxWidth(),
                    label = { Text("Kata laluan") }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password)
                )
                if (setup) {
                    OutlinedTextField(
                        pw2, { pw2 = it; err = "" }, Modifier.fillMaxWidth(),
                        label = { Text("Ulang kata laluan") }, singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password)
                    )
                }
                if (err.isNotBlank()) Text(err, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                if (!setup) {
                    TextButton(onClick = { confirmReset = true }) { Text("Lupa kata laluan? Reset login") }
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                if (setup) {
                    when {
                        pw.length < 6 -> err = "Sekurang-kurangnya 6 aksara"
                        pw != pw2 -> err = "Kata laluan tidak sama"
                        else -> {
                            Admin.setPassword(pw)
                            onDismiss()
                        }
                    }
                } else {
                    val wait = Admin.lockSeconds()
                    if (wait > 0) {
                        err = "Terlalu banyak cubaan. Cuba lagi dalam $wait saat."
                    } else if (Admin.login(pw)) {
                        onDismiss()
                    } else {
                        val w2 = Admin.lockSeconds()
                        err = if (w2 > 0) "Salah. Dikunci $w2 saat." else "Kata laluan salah"
                        pw = ""
                    }
                }
            }) { Text(if (setup) "Cipta" else "Masuk") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Batal") } }
    )
}

/** Kepala bahagian admin: tukar kata laluan & kunci. */
@Composable
fun AdminHeader(onLock: () -> Unit, onChanged: () -> Unit) {
    val ctx = LocalContext.current
    var change by remember { mutableStateOf(false) }
    var old by remember { mutableStateOf("") }
    var new1 by remember { mutableStateOf("") }
    var err by remember { mutableStateOf("") }
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("🔐 Mod admin", style = MaterialTheme.typography.titleMedium)
            Text(
                "API key disulitkan dalam Android Keystore telefon ini — tiada key dalam APK. " +
                    "Tekan Kunci bila selesai.",
                style = MaterialTheme.typography.bodySmall
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onLock) { Text("🔒 Kunci") }
                OutlinedButton(onClick = { change = !change }) { Text("Tukar kata laluan") }
            }
            if (change) {
                OutlinedTextField(
                    old, { old = it; err = "" }, Modifier.fillMaxWidth(), label = { Text("Kata laluan semasa") },
                    singleLine = true, visualTransformation = PasswordVisualTransformation()
                )
                OutlinedTextField(
                    new1, { new1 = it; err = "" }, Modifier.fillMaxWidth(), label = { Text("Kata laluan baru (min 6)") },
                    singleLine = true, visualTransformation = PasswordVisualTransformation()
                )
                if (err.isNotBlank()) Text(err, color = MaterialTheme.colorScheme.error)
                Button(onClick = {
                    when {
                        new1.length < 6 -> err = "Sekurang-kurangnya 6 aksara"
                        !Admin.login(old) -> err = "Kata laluan semasa salah"
                        else -> {
                            Admin.setPassword(new1)
                            change = false; old = ""; new1 = ""
                            onChanged()
                            Toast.makeText(ctx, "Kata laluan admin ditukar", Toast.LENGTH_SHORT).show()
                        }
                    }
                }) { Text("Simpan kata laluan") }
            }
        }
    }
}
