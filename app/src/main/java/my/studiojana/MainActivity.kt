package my.studiojana

import android.Manifest
import android.os.Build
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.core.content.IntentCompat
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import my.studiojana.data.Library
import my.studiojana.data.SharedInbox
import my.studiojana.ui.AppTheme
import my.studiojana.ui.GalleryScreen
import my.studiojana.ui.HotScreen
import my.studiojana.ui.ImageScreen
import my.studiojana.ui.SettingsScreen
import my.studiojana.ui.VideoScreen

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) handleShare(intent)
        setContent { AppTheme { MainScreen() } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleShare(intent)
    }

    /** Ambil gambar yang dikongsi dari app lain. */
    private fun handleShare(intent: Intent?) {
        if (intent == null) return
        val uris: List<Uri> = when (intent.action) {
            Intent.ACTION_SEND ->
                listOfNotNull(IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java))
            Intent.ACTION_SEND_MULTIPLE ->
                IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
            else -> emptyList()
        }
        SharedInbox.put(uris)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen() {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val items by Library.items.collectAsStateWithLifecycle()
    val active = items.count { it.isActive }
    val shared by SharedInbox.uris.collectAsStateWithLifecycle()
    // Gambar dikongsi dari app lain -> terus ke skrin Video
    LaunchedEffect(shared) { if (shared.isNotEmpty()) tab = 0 }

    val notifPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33) notifPerm.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    // Sesi admin tamat bila keluar dari Tetapan
    LaunchedEffect(tab) { if (tab != 3) my.studiojana.net.ServerApi.adminLock() }
    PermissionGate()
    val activated by my.studiojana.net.ServerApi.activated.collectAsStateWithLifecycle()
    LaunchedEffect(activated) { if (activated) my.studiojana.net.ServerApi.refreshQuietly() }
    if (!activated) {
        my.studiojana.ui.ActivationScreen()
        return
    }
    my.studiojana.ui.BlockedDialog()

    val titles = listOf("Jana Video", "Jana Gambar", "Galeri", "Tetapan", "Produk Hot")
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(titles[tab]) },
                actions = {
                    my.studiojana.ui.AccountChip()
                    IconButton(onClick = { tab = 3 }) { Icon(Icons.Default.Settings, "Tetapan") }
                }
            )
        },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = tab == 0, onClick = { tab = 0 },
                    icon = { Icon(Icons.Default.PlayArrow, null) }, label = { Text("Video") }
                )
                NavigationBarItem(
                    selected = tab == 1, onClick = { tab = 1 },
                    icon = { Icon(Icons.Default.Star, null) }, label = { Text("Gambar") }
                )
                NavigationBarItem(
                    selected = tab == 2, onClick = { tab = 2 },
                    icon = {
                        BadgedBox(badge = { if (active > 0) Badge { Text("$active") } }) {
                            Icon(Icons.Default.List, null)
                        }
                    },
                    label = { Text("Galeri") }
                )
                NavigationBarItem(
                    selected = tab == 4, onClick = { tab = 4 },
                    icon = { Icon(Icons.Default.ShoppingCart, null) }, label = { Text("Hot") }
                )
            }
        }
    ) { pad ->
        Box(Modifier.padding(pad)) {
            when (tab) {
                0 -> VideoScreen()
                1 -> ImageScreen()
                2 -> GalleryScreen(items)
                4 -> HotScreen()
                else -> SettingsScreen()
            }
        }
    }
}


/**
 * Popup wajib semasa masuk app: Accessibility (Produk Hot & Draf TikTok) dan notifikasi
 * mesti dihidupkan. Tidak boleh ditutup selagi belum diaktifkan.
 */
@Composable
fun PermissionGate() {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    fun notifOk() = Build.VERSION.SDK_INT < 33 ||
        androidx.core.content.ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) ==
        android.content.pm.PackageManager.PERMISSION_GRANTED
    var acc by remember { mutableStateOf(my.studiojana.ui.isServiceEnabled(ctx)) }
    var notif by remember { mutableStateOf(notifOk()) }
    val owner = androidx.compose.ui.platform.LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(owner) {
        val obs = androidx.lifecycle.LifecycleEventObserver { _, e ->
            if (e == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                acc = my.studiojana.ui.isServiceEnabled(ctx)
                notif = notifOk()
            }
        }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { notif = notifOk() }
    if (acc && notif) return

    androidx.compose.material3.AlertDialog(
        onDismissRequest = {},
        properties = androidx.compose.ui.window.DialogProperties(
            dismissOnBackPress = false, dismissOnClickOutside = false
        ),
        title = { Text("Aktifkan kebenaran dulu") },
        text = {
            androidx.compose.foundation.layout.Column(
                verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)
            ) {
                Text("Studio Jana perlukan kebenaran ini sebelum boleh digunakan:")
                Text((if (notif) "✅" else "⬜") + " Notifikasi — status video siap")
                Text((if (acc) "✅" else "⬜") + " Accessibility \"Studio Jana · Produk Hot\" — Produk Hot & Draf TikTok auto")
                if (!acc) {
                    Text(
                        "Cara: Buka Tetapan Accessibility › Downloaded apps › Studio Jana · Produk Hot › hidupkan.\n" +
                            "Kalau suis kelabu: Tetapan App › ⋮ › Allow restricted settings, kemudian cuba lagi.",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        },
        confirmButton = {
            androidx.compose.material3.Button(onClick = {
                if (!notif && Build.VERSION.SDK_INT >= 33) {
                    notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else {
                    ctx.startActivity(
                        Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                }
            }) { Text(if (!notif) "Benarkan notifikasi" else "Buka Tetapan Accessibility") }
        },
        dismissButton = {
            if (!acc) {
                androidx.compose.material3.TextButton(onClick = {
                    ctx.startActivity(
                        Intent(
                            android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.parse("package:" + ctx.packageName)
                        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                }) { Text("Tetapan App") }
            }
        }
    )
}
