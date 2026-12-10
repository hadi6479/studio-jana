package my.studiojana.ui

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import my.studiojana.net.ServerApi
import my.studiojana.net.SpinResult
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/** Susunan roda ikut arah jam dari atas: 0, 1, 5, 1. */
private val SEGMENTS = listOf(0, 1, 5, 1)
private val SEG_COLORS = listOf(
    listOf(Color(0xFF3B3366), Color(0xFF2A2350)),
    listOf(Color(0xFF7C3AED), Color(0xFF5B21B6)),
    listOf(Color(0xFFF59E0B), Color(0xFFEA580C)),
    listOf(Color(0xFFDB2777), Color(0xFF9D174D)),
)

/** App kedai (dibuka di app luar) — lain-lain dibuka dalam pelayar dalam app. */
private fun isShopApp(url: String): Boolean {
    val h = runCatching { Uri.parse(url).host.orEmpty().lowercase() }.getOrDefault("")
    return listOf("shopee", "shp.ee", "tiktok", "lazada", "lzd.co").any { h.contains(it) }
}

/** Langkah selepas pusingan. */
private sealed class Step {
    data object Idle : Step()
    data class Result(val spin: SpinResult) : Step()
    data class Web(val spin: SpinResult) : Step()
    data class Away(val spin: SpinResult, val leftAt: Long) : Step()
    data class Done(val credited: Int, val message: String) : Step()
}

@Composable
fun EarnScreen() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val signed by ServerApi.activated.collectAsStateWithLifecycle()
    val earn by ServerApi.earn.collectAsStateWithLifecycle()
    val acc by ServerApi.account.collectAsStateWithLifecycle()
    val rotation = remember { Animatable(0f) }
    var spinning by remember { mutableStateOf(false) }
    var step by remember { mutableStateOf<Step>(Step.Idle) }
    var error by remember { mutableStateOf("") }
    var leftAppAt by remember { mutableStateOf(0L) }

    LaunchedEffect(signed) { if (signed) runCatching { withContext(Dispatchers.IO) { ServerApi.me() } } }

    fun claim(spin: SpinResult, verified: Boolean) {
        scope.launch {
            step = try {
                val r = withContext(Dispatchers.IO) { ServerApi.claim(spin.id, verified) }
                Step.Done(r.credited, r.message)
            } catch (e: Exception) {
                Step.Done(0, e.message ?: "Gagal menuntut koin")
            }
        }
    }

    fun openSpinLink(spin: SpinResult) {
        if (spin.link.isBlank()) { claim(spin, true); return }
        if (isShopApp(spin.link)) {
            leftAppAt = 0L
            step = Step.Away(spin, System.currentTimeMillis())
            runCatching {
                ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(spin.link)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }.onFailure { step = Step.Web(spin) }
        } else {
            step = Step.Web(spin)
        }
    }

    // Pautan app luar: kira masa di luar app; mesti >= masa tunggu
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner, step) {
        val obs = LifecycleEventObserver { _, e ->
            val s = step
            if (s !is Step.Away) return@LifecycleEventObserver
            if (e == Lifecycle.Event.ON_STOP) leftAppAt = System.currentTimeMillis()
            if (e == Lifecycle.Event.ON_RESUME && leftAppAt > 0) {
                val away = System.currentTimeMillis() - s.leftAt
                claim(s.spin, away >= s.spin.wait * 1000L)
            }
        }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }

    fun spin() {
        if (!signed) { ServerApi.needLogin.value = true; return }
        if (spinning) return
        error = ""
        spinning = true
        scope.launch {
            val res = try {
                withContext(Dispatchers.IO) { ServerApi.spin() }
            } catch (e: Exception) {
                error = e.message ?: "Gagal"
                spinning = false
                return@launch
            }
            // segmen sasaran untuk hadiah ini
            val candidates = SEGMENTS.indices.filter { SEGMENTS[it] == res.prize }
            val seg = candidates[Random.nextInt(candidates.size)]
            val cur = rotation.value
            val base = cur - (cur % 360f)
            val jitter = Random.nextInt(-30, 31).toFloat()
            val target = base + 360f * 6 + ((360f - seg * 90f) % 360f) + jitter
            rotation.animateTo(target, tween(4200, easing = CubicBezierEasing(0.15f, 0.85f, 0.25f, 1f)))
            spinning = false
            step = Step.Result(res)
        }
    }

    val e = earn
    val coins by animateIntAsState(acc?.coins ?: 0, tween(900), label = "coins")
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // baki
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Brand.heroGradient)
                .border(1.5.dp, Brand.glowBorder, RoundedCornerShape(22.dp)).padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text("Koin anda", color = Color.White.copy(alpha = 0.8f), fontSize = 13.sp)
                Text(if (signed) "🪙 $coins" else "—", color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.Bold)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text("Pusingan hari ini", color = Color.White.copy(alpha = 0.8f), fontSize = 13.sp)
                Text(
                    if (e != null) "${e.spinsLeft} lagi" else "—",
                    color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold
                )
            }
        }

        // streak 5 hari
        StreakRow(e?.streakToday ?: 1, e?.spinsToday ?: 0)

        // roda
        Box(Modifier.fillMaxWidth(0.92f).aspectRatio(1f), contentAlignment = Alignment.Center) {
            Wheel(rotation.value, Modifier.fillMaxSize())
            // pin di atas
            Canvas(Modifier.align(Alignment.TopCenter).offset(y = (-6).dp).size(34.dp, 40.dp)) {
                val p = Path().apply {
                    moveTo(size.width / 2f, size.height)
                    lineTo(0f, 0f)
                    lineTo(size.width, 0f)
                    close()
                }
                drawPath(p, Color.White)
                drawPath(p, Color(0xFFE040FB), style = Stroke(4f))
            }
            // butang tengah
            val pulse = rememberInfiniteTransition(label = "hub")
            val sc by pulse.animateFloat(1f, 1.1f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "sc")
            Box(
                Modifier.size(84.dp).scale(if (spinning) 1f else sc).clip(CircleShape).background(Brand.gradient)
                    .border(4.dp, Color.White, CircleShape)
                    .clickable(
                        interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                        indication = null
                    ) { spin() },
                contentAlignment = Alignment.Center
            ) { Text(if (spinning) "…" else "PUSING", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp) }
        }

        if (error.isNotBlank()) Text(error, color = Brand.Error, textAlign = TextAlign.Center)
        GradientButton(
            when {
                !signed -> "Log masuk untuk pusing"
                spinning -> "Sedang berpusing…"
                e != null && e.spinsLeft <= 0 -> "Datang lagi esok 🌙"
                else -> "🎡 Pusing roda"
            },
            enabled = !spinning && (!signed || (e?.spinsLeft ?: 1) > 0),
            onClick = { spin() },
            modifier = Modifier.fillMaxWidth()
        )
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Brand.Surface).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text("Cara dapat koin", fontWeight = FontWeight.Bold)
            Text("• Pusing roda setiap hari — menang 0 atau 1 koin.", fontSize = 13.sp, color = Brand.TextDim)
            Text("• Pusing 5 hari berturut-turut: hari ke-5 ada peluang menang 5 koin!", fontSize = 13.sp, color = Brand.TextDim)
            Text(
                "• Selepas pusing, anda dibawa ke pautan. Tunggu sehingga halaman/app habis dimuatkan " +
                    "(${e?.wait ?: 15} saat) baru tekan Back — kalau tidak, koin tidak dikira.",
                fontSize = 13.sp, color = Brand.TextDim
            )
        }
    }

    // ---- dialog langkah ----
    when (val s = step) {
        is Step.Result -> ResultDialog(s.spin) { openSpinLink(s.spin) }
        is Step.Web -> LinkViewer(s.spin.link, s.spin.wait,
            onDone = { ok -> claim(s.spin, ok) })
        is Step.Away -> AlertDialog(
            onDismissRequest = {},
            title = { Text("Menunggu…") },
            text = { Text("Tunggu app habis dimuatkan sekurang-kurangnya ${s.spin.wait} saat, kemudian tekan Back untuk kembali.") },
            confirmButton = {
                TextButton(onClick = {
                    runCatching {
                        ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(s.spin.link)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }
                }) { Text("Buka semula") }
            }
        )
        is Step.Done -> DoneDialog(s.credited, s.message) { step = Step.Idle }
        Step.Idle -> {}
    }
}

@Composable
private fun StreakRow(dayInCycle: Int, spinsToday: Int) {
    val d = ((dayInCycle - 1) % 5 + 5) % 5 + 1 // 1..5
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Brand.Surface).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            if (d == 5) "🔥 Hari ke-5! Peluang menang 5 koin pada pusingan pertama hari ini"
            else "🔥 Pusing setiap hari — hari ke-5 berpeluang menang 5 koin",
            fontSize = 13.sp, fontWeight = FontWeight.SemiBold
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (i in 1..5) {
                val done = i < d || (i == d && spinsToday > 0)
                val today = i == d
                Box(
                    Modifier.weight(1f).height(44.dp).clip(RoundedCornerShape(12.dp))
                        .background(
                            when {
                                done -> Brand.gradient
                                today -> Brand.tile(Brand.Surface2, Brand.Outline)
                                else -> Brand.tile(Brand.Surface2, Brand.Surface2)
                            }
                        )
                        .border(if (today) 1.5.dp else 0.dp, if (today) Color.White else Color.Transparent, RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(if (i == 5) "🎁" else if (done) "✓" else "H$i", color = Color.White, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun Wheel(rotation: Float, modifier: Modifier) {
    Canvas(modifier) {
        val r = size.minDimension / 2f
        val c = Offset(size.width / 2f, size.height / 2f)
        // cincin luar
        drawCircle(Brush.sweepGradient(listOf(Color(0xFF7C4DFF), Color(0xFFE040FB), Color(0xFF22D3EE), Color(0xFF7C4DFF)), c), r, c)
        val inner = r * 0.92f
        rotate(rotation, c) {
            SEGMENTS.forEachIndexed { i, v ->
                val start = -90f + i * 90f - 45f
                drawArc(
                    Brush.radialGradient(SEG_COLORS[i], c, inner),
                    start, 90f, true,
                    topLeft = Offset(c.x - inner, c.y - inner), size = Size(inner * 2, inner * 2)
                )
                // garis pemisah
                val a = Math.toRadians(start.toDouble())
                drawLine(Color.White.copy(alpha = 0.6f), c, Offset(c.x + inner * cos(a).toFloat(), c.y + inner * sin(a).toFloat()), 4f)
                // label
                val mid = Math.toRadians((start + 45f).toDouble())
                val tx = c.x + inner * 0.62f * cos(mid).toFloat()
                val ty = c.y + inner * 0.62f * sin(mid).toFloat()
                val paint = android.graphics.Paint().apply {
                    color = android.graphics.Color.WHITE
                    textSize = r * 0.24f
                    textAlign = android.graphics.Paint.Align.CENTER
                    isFakeBoldText = true
                    setShadowLayer(8f, 0f, 2f, android.graphics.Color.argb(120, 0, 0, 0))
                }
                drawContext.canvas.nativeCanvas.apply {
                    save()
                    rotate(start + 45f + 90f, tx, ty)
                    drawText(v.toString(), tx, ty + paint.textSize * 0.35f, paint)
                    paint.textSize = r * 0.09f
                    drawText(if (v == 5) "JACKPOT" else "koin", tx, ty + r * 0.16f, paint)
                    restore()
                }
            }
            // lampu kecil di tepi
            for (k in 0 until 16) {
                val a = Math.toRadians(k * 22.5)
                drawCircle(
                    if (k % 2 == 0) Color.White else Color(0xFFFFD54F), r * 0.025f,
                    Offset(c.x + r * 0.96f * cos(a).toFloat(), c.y + r * 0.96f * sin(a).toFloat())
                )
            }
        }
    }
}

@Composable
private fun ResultDialog(spin: SpinResult, onGo: () -> Unit) {
    var left by remember { mutableIntStateOf(3) }
    val pop = remember { Animatable(0.4f) }
    LaunchedEffect(spin.id) {
        pop.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow))
    }
    LaunchedEffect(spin.id) {
        while (left > 0) { delay(1000); left-- }
        onGo()
    }
    Dialog(onDismissRequest = {}, properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false)) {
        Column(
            Modifier.scale(pop.value).clip(RoundedCornerShape(28.dp)).background(Brand.Surface)
                .border(1.5.dp, Brand.glowBorder, RoundedCornerShape(28.dp)).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                if (spin.prize > 0) Confetti(Modifier.size(180.dp))
                Text(if (spin.prize >= 5) "🤑" else if (spin.prize > 0) "🎉" else "😅", fontSize = 64.sp)
            }
            Text(
                if (spin.prize > 0) "Tahniah! +${spin.prize} koin" else "Tiada koin kali ini",
                fontSize = 22.sp, fontWeight = FontWeight.Bold
            )
            Text(
                if (spin.link.isBlank()) "Koin sedang dimasukkan…"
                else (if (spin.prize > 0) "Untuk tuntut koin, " else "") +
                    "tunggu pautan habis dimuatkan (${spin.wait} saat) baru tekan Back.",
                textAlign = TextAlign.Center, color = Brand.TextDim
            )
            if (spin.link.isNotBlank()) Text("Membuka pautan dalam $left…", fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun Confetti(modifier: Modifier) {
    val t = rememberInfiniteTransition(label = "confetti")
    val p by t.animateFloat(0f, 1f, infiniteRepeatable(tween(1400)), label = "p")
    val bits = remember { List(26) { Triple(Random.nextFloat() * 360f, 0.5f + Random.nextFloat() * 0.5f, Random.nextInt(5)) } }
    val colors = listOf(Color(0xFFFFD54F), Color(0xFFE040FB), Color(0xFF22D3EE), Color(0xFF34D399), Color.White)
    Canvas(modifier) {
        val c = Offset(size.width / 2f, size.height / 2f)
        bits.forEach { (ang, speed, col) ->
            val a = Math.toRadians(ang.toDouble())
            val d = size.minDimension / 2f * ((p * speed) % 1f)
            drawCircle(colors[col], 5f, Offset(c.x + d * cos(a).toFloat(), c.y + d * sin(a).toFloat()))
        }
    }
}

@Composable
private fun DoneDialog(credited: Int, message: String, onClose: () -> Unit) {
    val pop = remember { Animatable(0.5f) }
    LaunchedEffect(Unit) { pop.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy)) }
    Dialog(onDismissRequest = onClose) {
        Column(
            Modifier.scale(pop.value).clip(RoundedCornerShape(28.dp)).background(Brand.Surface)
                .border(1.5.dp, Brand.glowBorder, RoundedCornerShape(28.dp)).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(if (credited > 0) "🪙" else if (message.isNotBlank()) "⚠️" else "👍", fontSize = 56.sp)
            Text(
                when {
                    credited > 0 -> "+$credited koin masuk ke akaun!"
                    message.isNotBlank() -> "Koin tidak dikira"
                    else -> "Terima kasih!"
                },
                fontSize = 20.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center
            )
            if (message.isNotBlank()) Text(message, textAlign = TextAlign.Center, color = Brand.TextDim)
            GradientButton("OK", enabled = true, onClick = onClose, modifier = Modifier.fillMaxWidth())
        }
    }
}

/**
 * Pelayar dalam app: butang Back dikunci sehingga halaman habis dimuatkan dan masa tunggu tamat.
 * Keluar awal = koin tidak dikira.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun LinkViewer(url: String, wait: Int, onDone: (Boolean) -> Unit) {
    val ctx = LocalContext.current
    var progress by remember { mutableFloatStateOf(0f) }
    var loaded by remember { mutableStateOf(false) }
    var left by remember { mutableIntStateOf(wait) }
    var askLeave by remember { mutableStateOf(false) }
    LaunchedEffect(loaded) {
        if (!loaded) return@LaunchedEffect
        while (left > 0) { delay(1000); left-- }
    }
    val ready = loaded && left <= 0
    Dialog(
        onDismissRequest = { if (ready) onDone(true) else askLeave = true },
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false)
    ) {
        BackHandler { if (ready) onDone(true) else askLeave = true }
        Column(Modifier.fillMaxSize().background(Brand.Bg).safeDrawingPadding()) {
            Row(
                Modifier.fillMaxWidth().background(Brand.Surface).padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        when {
                            !loaded -> "⏳ Sedang memuatkan…"
                            left > 0 -> "⏳ Tunggu $left saat…"
                            else -> "✅ Selesai! Tekan Back / Tuntut"
                        },
                        fontWeight = FontWeight.Bold
                    )
                    Text(Uri.parse(url).host.orEmpty(), fontSize = 11.sp, color = Brand.TextDim)
                }
                if (ready) GradientButton("Tuntut", enabled = true, onClick = { onDone(true) }, modifier = Modifier.width(110.dp))
            }
            LinearProgressIndicator(
                progress = { if (!loaded) progress else 1f - left.toFloat() / wait.coerceAtLeast(1) },
                modifier = Modifier.fillMaxWidth()
            )
            AndroidView(
                factory = { c ->
                    WebView(c).apply {
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        webViewClient = object : WebViewClient() {
                            override fun onPageStarted(view: WebView?, u: String?, favicon: Bitmap?) {}
                            override fun onPageFinished(view: WebView?, u: String?) {
                                if (view?.progress == 100) loaded = true
                            }
                            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                                val u = request?.url ?: return false
                                if (u.scheme == "http" || u.scheme == "https") return false
                                // skema app (intent://, shopee:// …) -> buka app luar
                                runCatching {
                                    val i = if (u.scheme == "intent") Intent.parseUri(u.toString(), Intent.URI_INTENT_SCHEME)
                                    else Intent(Intent.ACTION_VIEW, u)
                                    ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                                }
                                return true
                            }
                        }
                        webChromeClient = object : android.webkit.WebChromeClient() {
                            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                progress = newProgress / 100f
                                if (newProgress == 100) loaded = true
                            }
                        }
                        loadUrl(url)
                    }
                },
                modifier = Modifier.fillMaxWidth().weight(1f)
            )
        }
    }
    if (askLeave) {
        AlertDialog(
            onDismissRequest = { askLeave = false },
            title = { Text("Keluar sekarang?") },
            text = { Text("Halaman belum habis dimuatkan / masa tunggu belum tamat. Kalau keluar sekarang, koin tidak dikira.") },
            confirmButton = { TextButton(onClick = { askLeave = false; onDone(false) }) { Text("Keluar", color = Brand.Error) } },
            dismissButton = { TextButton(onClick = { askLeave = false }) { Text("Teruskan tunggu") } }
        )
    }
}

