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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.draw.clip
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Home
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.ui.unit.sp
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
        // kembali dari halaman bayaran (studiojana://pay)
        if (intent.action == Intent.ACTION_VIEW && intent.data?.scheme == "studiojana") {
            my.studiojana.ui.AppNav.go.value = my.studiojana.ui.AppNav.BUY
            my.studiojana.ui.PayBus.returned.value++
            return
        }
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
    // 5 = Utama, 0 = Video, 1 = Gambar, 2 = Galeri, 3 = Tetapan, 4 = Hot
    var tab by rememberSaveable { mutableIntStateOf(5) }
    val items by Library.items.collectAsStateWithLifecycle()
    val active = items.count { it.isActive }
    val shared by SharedInbox.uris.collectAsStateWithLifecycle()
    // Gambar dikongsi dari app lain -> terus ke skrin Video
    LaunchedEffect(shared) { if (shared.isNotEmpty()) tab = 0 }

    // Sesi admin tamat bila keluar dari Tetapan
    LaunchedEffect(tab) { if (tab != 3) my.studiojana.net.ServerApi.adminLock() }
    // Tiada log masuk wajib: terus ke menu utama. Popup log masuk keluar bila perlu.
    val activated by my.studiojana.net.ServerApi.activated.collectAsStateWithLifecycle()
    LaunchedEffect(activated) { if (activated) my.studiojana.net.ServerApi.refreshQuietly() }
    val goto by my.studiojana.ui.AppNav.go.collectAsStateWithLifecycle()
    LaunchedEffect(goto) {
        goto?.let { tab = it; my.studiojana.ui.AppNav.go.value = null }
    }
    my.studiojana.ui.LoginDialog()
    my.studiojana.ui.BlockedDialog()
    my.studiojana.ui.BroadcastDialog()

    // Butang Back: kembali ke Utama dulu
    androidx.activity.compose.BackHandler(enabled = tab != 5) { tab = 5 }

    val titles = listOf("Jana Video AI", "Jana Gambar AI", "Galeri", "Tetapan", "Produk Hot", "", "🎡 Earn Koin", "Akaun Saya", "💳 Beli Pakej")
    Box(Modifier.fillMaxSize().background(my.studiojana.ui.Brand.background)) {
        Scaffold(
            containerColor = androidx.compose.ui.graphics.Color.Transparent,
            topBar = {
                if (tab != 5) {
                    TopAppBar(
                        colors = TopAppBarDefaults.topAppBarColors(containerColor = androidx.compose.ui.graphics.Color.Transparent),
                        navigationIcon = {
                            IconButton(onClick = { tab = 5 }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Kembali") }
                        },
                        title = { Text(titles[tab], fontWeight = androidx.compose.ui.text.font.FontWeight.Bold) },
                        actions = {
                            my.studiojana.ui.AccountChip()
                            if (tab != 3) IconButton(onClick = { tab = 3 }) { Icon(Icons.Default.Settings, "Tetapan") }
                        }
                    )
                }
            },
            bottomBar = {
                NavigationBar(
                    containerColor = my.studiojana.ui.Brand.Surface,
                    modifier = Modifier.border(
                        1.dp, my.studiojana.ui.Brand.glowBorder,
                        androidx.compose.foundation.shape.RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
                    ).clip(androidx.compose.foundation.shape.RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                ) {
                    val itemColors = NavigationBarItemDefaults.colors(
                        selectedIconColor = androidx.compose.ui.graphics.Color.White,
                        selectedTextColor = androidx.compose.ui.graphics.Color.White,
                        indicatorColor = my.studiojana.ui.Brand.Violet,
                        unselectedIconColor = my.studiojana.ui.Brand.TextDim,
                        unselectedTextColor = my.studiojana.ui.Brand.TextDim,
                    )
                    NavigationBarItem(
                        selected = tab == 5, onClick = { tab = 5 }, colors = itemColors,
                        icon = { Icon(Icons.Default.Home, null) }, label = { Text("Utama") }
                    )
                    NavigationBarItem(
                        selected = tab == 0, onClick = { tab = 0 }, colors = itemColors,
                        icon = { Icon(Icons.Default.PlayArrow, null) }, label = { Text("Video") }
                    )
                    NavigationBarItem(
                        selected = tab == 1, onClick = { tab = 1 }, colors = itemColors,
                        icon = { Icon(Icons.Default.Star, null) }, label = { Text("Gambar") }
                    )
                    NavigationBarItem(
                        selected = tab == 2, onClick = { tab = 2 }, colors = itemColors,
                        icon = {
                            BadgedBox(badge = { if (active > 0) Badge { Text("$active") } }) {
                                Icon(Icons.Default.List, null)
                            }
                        },
                        label = { Text("Galeri") }
                    )
                    NavigationBarItem(
                        selected = tab == 4, onClick = { tab = 4 }, colors = itemColors,
                        icon = { Text("🔥", fontSize = 20.sp) }, label = { Text("Hot") }
                    )
                }
            }
        ) { pad ->
            Box(Modifier.padding(pad)) {
                when (tab) {
                    5 -> my.studiojana.ui.HomeScreen(
                        items,
                        onVideo = { tab = 0 }, onImage = { tab = 1 }, onGallery = { tab = 2 },
                        onHot = { tab = 4 }, onSettings = { tab = 3 }, onEarn = { tab = 6 }
                    )
                    0 -> VideoScreen()
                    1 -> ImageScreen()
                    2 -> GalleryScreen(items)
                    4 -> HotScreen()
                    6 -> my.studiojana.ui.EarnScreen()
                    7 -> my.studiojana.ui.AccountScreen()
                    8 -> my.studiojana.ui.BuyScreen()
                    else -> SettingsScreen()
                }
            }
        }
    }
}


/**
 * Kebenaran app (dalam Tetapan user): notifikasi & Accessibility (Produk Hot / Draf TikTok).
 * Tidak lagi dipaksa semasa buka app.
 */
@Composable
fun PermissionsSection() {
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
    androidx.compose.foundation.layout.Column(
        verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)
    ) {
        Text("Kebenaran app", style = MaterialTheme.typography.titleMedium)
        androidx.compose.foundation.layout.Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Text((if (notif) "✅" else "⬜") + " Notifikasi — status video siap", modifier = Modifier.weight(1f))
            if (!notif && Build.VERSION.SDK_INT >= 33) {
                androidx.compose.material3.TextButton(onClick = { notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) }) { Text("Benarkan") }
            }
        }
        androidx.compose.foundation.layout.Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Text((if (acc) "✅" else "⬜") + " Accessibility — Produk Hot & Draf TikTok", modifier = Modifier.weight(1f))
            if (!acc) {
                androidx.compose.material3.TextButton(onClick = {
                    ctx.startActivity(
                        Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                }) { Text("Buka") }
            }
        }
        if (!acc) {
            Text(
                "Tetapan Accessibility › Downloaded apps › Studio Jana · Produk Hot › hidupkan. " +
                    "Kalau suis kelabu: Tetapan App › ⋮ › Allow restricted settings.",
                style = MaterialTheme.typography.bodySmall
            )
            androidx.compose.material3.TextButton(onClick = {
                ctx.startActivity(
                    Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + ctx.packageName))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }) { Text("Tetapan App") }
        }
    }
}
