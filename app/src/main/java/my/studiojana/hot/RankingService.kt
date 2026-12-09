package my.studiojana.hot

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import com.google.mlkit.vision.common.InputImage
import my.studiojana.data.Library
import my.studiojana.net.GeminiApi
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.coroutines.resume

/**
 * Kawal app TikTok melalui Accessibility untuk kumpul produk hot sale dari halaman
 * "Product ranking" (TikTok Shop Creator Centre > Products), kategori Rumah & dapur sahaja.
 *
 * Halaman ranking TikTok dilukis dengan Lynx (teksnya tidak didedahkan kepada Accessibility),
 * jadi teks dibaca dengan OCR (ML Kit, dalam telefon) dari screenshot.
 *
 * Untuk setiap tab kategori (Furniture, Home Supplies, …):
 *   kad subkategori (cth "Beds") -> senarai Top selling -> 3 produk teratas
 *   (gambar + nama + "x sold past week" + "Earn RMx" dari OCR),
 *   kemudian buka produk -> Share -> Copy link -> pautan ditangkap oleh LinkCatcherActivity.
 *   Berhenti bila sudah 10 produk untuk kategori itu.
 */
class RankingService : AccessibilityService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var job: Job? = null
    private var overlay: View? = null
    private var statusView: TextView? = null
    private var startBtn: Button? = null
    private val ocr by lazy { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }

    private val perSub = 3
    private val perCategory = 10

    // ---------- kitaran hayat ----------

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        scope.launch { HotStore.armed.collectLatest { if (it) showOverlay() else if (job == null) hideOverlay() } }
        scope.launch { HotStore.status.collectLatest { statusView?.text = it } }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    override fun onDestroy() {
        instance = null
        hideOverlay()
        scope.cancel()
        super.onDestroy()
    }

    // ---------- bar terapung ----------

    private fun showOverlay() {
        if (overlay != null) return
        val wm = getSystemService(WindowManager::class.java)
        val dp = resources.displayMetrics.density
        // Bar kecil di atas sekali (kawasan status bar) supaya tidak menutup produk
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding((8 * dp).toInt(), (2 * dp).toInt(), (4 * dp).toInt(), (2 * dp).toInt())
            background = GradientDrawable().apply {
                cornerRadius = 14 * dp
                setColor(Color.argb(230, 20, 20, 28))
            }
        }
        statusView = TextView(this).apply {
            text = HotStore.status.value.ifBlank { "Buka Product ranking, tekan Mula" }
            setTextColor(Color.rgb(255, 214, 120))
            textSize = 11f
            maxLines = 2
            maxWidth = (150 * dp).toInt()
        }
        fun small(label: String, onClick: () -> Unit) = Button(this).apply {
            text = label
            textSize = 11f
            minWidth = 0; minimumWidth = 0
            minHeight = 0; minimumHeight = 0
            setPadding((8 * dp).toInt(), (4 * dp).toInt(), (8 * dp).toInt(), (4 * dp).toInt())
            setOnClickListener { onClick() }
        }
        startBtn = small("Mula") { if (job == null) startCollect() else stopCollect("Dihentikan.") }
        box.addView(statusView)
        box.addView(startBtn)
        box.addView(small("Dump") { scope.launch { dumpScreen() } })
        box.addView(small("X") { stopCollect("Ditutup."); HotStore.armed.value = false; hideOverlay() })

        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = (6 * dp).toInt()
            y = 0
        }
        wm.addView(box, lp)
        overlay = box
    }

    private fun hideOverlay() {
        overlay?.let { runCatching { getSystemService(WindowManager::class.java).removeView(it) } }
        overlay = null
        statusView = null
        startBtn = null
    }

    private fun setStatus(s: String) {
        HotStore.status.value = s
    }

    // ---------- larian utama ----------

    /** Dipanggil dari butang Start dalam Studio Jana: buka TikTok, pergi ke Product ranking, terus kumpul. */
    fun autoRun() {
        HotStore.armed.value = true
        showOverlay()
        startCollect()
    }

    private fun startCollect() {
        if (Build.VERSION.SDK_INT < 30) {
            setStatus("Perlu Android 11 ke atas.")
            return
        }
        if (job != null) return
        startBtn?.text = "Henti"
        HotStore.running.value = true
        HotStore.clearLog()
        job = scope.launch {
            try {
                if (tabsNode() == null && !navigateToRanking()) {
                    setStatus("Tak dapat buka Product ranking. Buka sendiri, kemudian tekan Mula.")
                    return@launch
                }
                collectAll()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                log("RALAT ${e.javaClass.simpleName}: ${e.message}")
                setStatus("Ralat: ${e.message}. Hantar log kepada Claude.")
            } finally {
                job = null
                HotStore.running.value = false
                startBtn?.text = "Mula"
            }
        }
    }

    private fun log(s: String) = HotStore.log(s)

    private fun stopCollect(msg: String) {
        job?.cancel()
        job = null
        HotStore.running.value = false
        startBtn?.text = "Mula"
        setStatus(msg)
    }

    private suspend fun collectAll() {
        // bar tab ke paling kiri
        repeat(6) { tabsNode()?.performAction(AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD); delay(250) }
        delay(500)
        val done = mutableSetOf<String>()
        var total = 0
        var scrolls = 0
        while (scrolls < 8) {
            val bar = waitFor(4000) { tabsNode() } ?: run { log("bar tab tiada"); null } ?: break
            val bb = bounds(bar)
            val shot = screenshot() ?: break
            val lines = ocrLines(shot).filter { it.rect.centerY() in bb.top..bb.bottom }.flatMap { splitTabs(it) }
            log("tab dilihat: " + lines.joinToString(" | ") { it.text })
            shot.recycle()
            val next = lines.firstOrNull {
                HotStore.isHomeTab(it.text) && cleanTab(it.text) !in done &&
                    it.rect.left >= bb.left + 8 && it.rect.right <= bb.right - 8
            }
            if (next == null) {
                if (!bar.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)) break
                scrolls++
                delay(700)
                continue
            }
            val cat = cleanTab(next.text)
            done += cat
            log("KATEGORI $cat")
            setStatus("Kategori: $cat …")
            tap(next.rect.exactCenterX(), next.rect.exactCenterY())
            delay(2200)
            total += collectCategory(cat)
            if (!ensureRanking()) break
        }
        setStatus(
            if (done.isEmpty()) "Tiada tab Rumah & dapur dijumpai. Tekan Dump & hantar kepada Claude."
            else "Siap! $total produk dari ${done.size} kategori. Buka Studio Jana > Hot."
        )
    }

    private fun cleanTab(t: String) = t.trim().trimEnd('.', '…').trim()

    /** Kumpul sehingga 10 produk untuk tab kategori yang sedang dipilih. */
    private suspend fun collectCategory(cat: String): Int {
        val result = mutableListOf<HotProduct>()
        val visited = mutableSetOf<String>()
        val h = screenRect().height()
        val w = screenRect().width()
        // ke atas sekali
        repeat(4) { swipe(w / 2f, h * 0.35f, w / 2f, h * 0.85f); delay(200) }
        delay(600)
        var stale = 0
        while (result.size < perCategory && stale < 5) {
            waitTikTok(4000)
            val bar = waitFor(4000) { tabsNode() } ?: run { log("$cat: bar tab hilang"); null } ?: break
            val shot = screenshot() ?: break
            val lines = ocrLines(shot)
            shot.recycle()
            val card = rankingCards(lines, bounds(bar).bottom).firstOrNull { it.first !in visited }
            if (card == null) {
                stale++
                swipe(w / 2f, h * 0.80f, w / 2f, h * 0.40f)
                delay(900)
                continue
            }
            stale = 0
            val (sub, target) = card
            visited += sub
            setStatus("$cat › $sub …")
            tap(target.exactCenterX(), target.exactCenterY())
            val opened = waitFor(5000) { if (inTikTok() && tabsNode() == null) true else null } == true
            log("$cat › $sub: senarai ${if (opened) "dibuka" else "TAK dibuka"}")
            if (opened) {
                delay(1500)
                // sekarang dalam senarai Top selling subkategori
                val got = collectFromList(cat, sub, minOf(perSub, perCategory - result.size))
                log("$cat › $sub: ${got.size} produk")
                result += got
                HotStore.replaceCategory(cat, result)
                waitTikTok(4000)
                performGlobalAction(GLOBAL_ACTION_BACK)
                delay(1500)
            }
            val navBefore = navCount
            if (!ensureRanking()) break
            // navigasi semula akan kembali ke tab "For you" — pilih semula kategori
            if (navCount != navBefore && !selectTab(cat)) break
        }
        HotStore.replaceCategory(cat, result)
        return result.size
    }

    /**
     * Kad subkategori di halaman ranking: tajuk (cth "Beds") + kedudukan gambar produk pertama.
     * Dikesan dari baris OCR "Earn RM…" — gambar produk berada betul-betul di atasnya.
     */
    private fun rankingCards(lines: List<Line>, top: Int): List<Pair<String, Rect>> {
        val h = screenRect().height()
        val w = screenRect().width()
        val earns = lines.filter { isEarn(it.text) && it.rect.top > top + 40 && it.rect.bottom < h * 0.93 }
        val size = (w * 0.24f).toInt()
        val out = mutableListOf<Pair<String, Rect>>()
        // satu kad = satu baris "Earn" (y hampir sama); ambil yang paling kiri
        earns.groupBy { it.rect.top / 40 }.values.forEach { row ->
            val e = row.minByOrNull { it.rect.left } ?: return@forEach
            val img = Rect(e.rect.left, e.rect.top - size - 12, e.rect.left + size, e.rect.top - 12)
            if (img.top < top + 20) return@forEach
            val label = lines.filter {
                (it.text.contains("top selling", true) || it.text.contains("paling laris", true) ||
                    it.text.contains("terlaris", true)) && it.rect.bottom <= img.top && it.rect.bottom > img.top - 500
            }.maxByOrNull { it.rect.bottom }
            val underLabel = label?.let { lb ->
                lines.filter {
                    it.rect.top >= lb.rect.bottom - 6 && it.rect.bottom <= img.top &&
                        it.rect.left < lb.rect.left + 80 && it.text.trim().length in 2..40 &&
                        !it.text.contains("new product", true)
                }.minByOrNull { it.rect.top }?.text?.trim()
            }
            val title = underLabel ?: lines.filter {
                it.rect.bottom <= img.top && it.rect.bottom > img.top - 260 &&
                    !it.text.contains("top selling", true) && !it.text.contains("new product", true) &&
                    !it.text.contains("paling laris", true) && it.text.trim().length in 2..40
            }.maxByOrNull { it.rect.bottom }?.text?.trim() ?: return@forEach
            if (out.none { it.first == title }) out += title to img
        }
        return out.sortedBy { it.second.top }
    }

    private data class Row(val name: String, val sold: String, val earn: String, val image: Rect)

    /** Senarai "Top selling" satu subkategori: ambil n produk teratas. */
    private suspend fun collectFromList(cat: String, sub: String, n: Int): List<HotProduct> {
        val out = mutableListOf<HotProduct>()
        val seen = mutableSetOf<String>()
        val h = screenRect().height()
        val w = screenRect().width()
        var stale = 0
        while (out.size < n && stale < 3) {
            waitTikTok(4000)
            val shot = screenshot() ?: break
            val rows = listRows(ocrLines(shot)).filter { it.name !in seen }
            log("senarai: ${rows.size} baris dikesan")
            if (rows.isEmpty()) {
                shot.recycle()
                stale++
                swipe(w / 2f, h * 0.80f, w / 2f, h * 0.45f)
                delay(900)
                continue
            }
            stale = 0
            val r = rows.first()
            seen += r.name
            val img = saveCrop(shot, r.image, "${System.currentTimeMillis()}.jpg")
            shot.recycle()
            setStatus("$cat › $sub: ${out.size + 1}/$n")

            // buka produk untuk nama penuh + pautan
            tap(r.image.exactCenterX(), r.image.exactCenterY())
            var name = r.name
            var link = ""
            val share = waitFor(6000) { findShareButton() }
            if (share != null) {
                delay(500)
                readProductName().takeIf { it.isNotBlank() }?.let { name = it }
                link = grabLink(share) ?: ""
                if (link.isBlank()) {
                    // cuba sekali lagi
                    waitTikTok(4000)
                    backToPdp()
                    findShareButton()?.let { link = grabLink(it) ?: "" }
                }
                log("produk '${name.take(30)}' pautan=${if (link.isBlank()) "TIADA" else "ok"}")
                backToList()
            } else {
                log("produk '${r.name.take(30)}': halaman produk tak terbuka")
                if (!inTikTok() || tabsNode() != null) waitTikTok(3000)
            }
            out += HotProduct(
                cat, sub, name, r.sold, HotProduct.parseSold(r.sold), r.earn, link, img ?: "",
                System.currentTimeMillis()
            )
        }
        return out
    }

    /** Baris produk dalam senarai Top selling: nama, "x sold past week", "Earn RMx", gambar di kiri. */
    private fun listRows(lines: List<Line>): List<Row> {
        val h = screenRect().height()
        val w = screenRect().width()
        val dp = resources.displayMetrics.density
        return lines.filter { isSold(it.text) && it.rect.left > w * 0.3 && it.rect.top > h * 0.15 }
            .mapNotNull { s ->
                val above = lines.filter {
                    it.rect.bottom <= s.rect.top + 6 && it.rect.bottom > s.rect.top - 90 * dp &&
                        it.rect.left > w * 0.3 && !isSold(it.text) && it.text.trim().length > 1
                }
                val maxBottom = above.maxOfOrNull { it.rect.bottom } ?: return@mapNotNull null
                // baris nama (lencana "12.12" mungkin dibaca berasingan)
                val nameRow = above.filter { it.rect.bottom > maxBottom - 20 * dp }
                val name = nameRow.maxByOrNull { it.text.length } ?: return@mapNotNull null
                val rowLeft = nameRow.minOf { it.rect.left }
                val earn = lines.filter {
                    isEarn(it.text) && it.rect.top > s.rect.bottom && it.rect.top < s.rect.bottom + 110 * dp &&
                        kotlin.math.abs(it.rect.left - s.rect.left) < 60 * dp
                }.minByOrNull { it.rect.top }
                // gambar: segi empat sama di kiri baris
                val right = rowLeft - (12 * dp).toInt()
                val left = (26 * dp).toInt()
                val top = name.rect.top - (10 * dp).toInt()
                val img = Rect(left, top, right, top + (right - left))
                if (right - left < 40 * dp || img.bottom > h * 0.93 || earn == null) return@mapNotNull null
                Row(cleanName(name.text), s.text.trim(), earn.text.trim(), img)
            }
            .sortedBy { it.image.top }
    }

    private fun cleanName(t: String) = t.replace(Regex("""^\s*\d{1,2}\.\d{1,2}\s*"""), "").trim()

    /** Share -> Copy link -> baca clipboard melalui LinkCatcherActivity. */
    private suspend fun grabLink(share: AccessibilityNodeInfo): String? {
        val cm = getSystemService(ClipboardManager::class.java)
        runCatching { cm.setPrimaryClip(ClipData.newPlainText("sj", "-")) }
        val before = System.currentTimeMillis()
        click(share)
        val copy = waitFor(4000) {
            allNodes().firstOrNull { n ->
                val t = ((n.contentDescription ?: "").toString() + " " + (n.text ?: "")).lowercase()
                t.contains("copy link") || t.contains("salin pautan") || t.contains("salin link")
            }
        } ?: return null
        click(copy)
        delay(800)
        startActivity(
            Intent(this, LinkCatcherActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
        )
        val got = waitFor(4000) { HotStore.lastLink.value?.takeIf { it.second >= before } }
        waitTikTok(4000)
        delay(600)
        return got?.first
    }

    // ---------- simpan video ke draf TikTok ----------

    /**
     * Untuk setiap video: jana caption + hashtag (Gemini) kalau belum ada, kongsi ke TikTok,
     * tekan Video > Next, isi penerangan, tekan "Drafts". TIDAK sekali-kali tekan "Post".
     */
    fun uploadDrafts(ids: List<String>) {
        if (job != null) {
            setStatus("Sedang sibuk — tunggu siap dulu.")
            return
        }
        HotStore.armed.value = true
        showOverlay()
        startBtn?.text = "Henti"
        HotStore.running.value = true
        HotStore.clearLog()
        job = scope.launch {
            var ok = 0
            try {
                ids.forEachIndexed { i, id ->
                    val item = Library.get(id) ?: return@forEachIndexed
                    val f = File(item.filePath ?: return@forEachIndexed)
                    if (!f.exists()) return@forEachIndexed
                    var cap = item.options["caption"].orEmpty()
                    if (cap.isBlank()) {
                        setStatus("Caption ${i + 1}/${ids.size}…")
                        cap = try {
                            withContext(Dispatchers.IO) {
                                GeminiApi.caption(
                                    item.inputs.map { File(it) }.filter { it.exists() },
                                    item.prompt, item.options["category"].orEmpty()
                                )
                            }
                        } catch (e: Exception) {
                            log("caption gagal: ${e.message}")
                            fallbackCaption(item.options["category"].orEmpty())
                        }
                        Library.update(id) { it.copy(options = it.options + ("caption" to cap)) }
                    }
                    setStatus("Draf TikTok ${i + 1}/${ids.size}…")
                    val saved = saveDraft(f, cap)
                    log("draf ${i + 1}: ${if (saved) "OK" else "GAGAL"}")
                    if (saved) {
                        ok++
                        Library.update(id) { it.copy(options = it.options + ("tiktok" to "1")) }
                    }
                    delay(2500)
                }
                setStatus("Siap! $ok/${ids.size} video disimpan ke draf TikTok.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                log("RALAT draf: ${e.message}")
                setStatus("Ralat: ${e.message}")
            } finally {
                job = null
                HotStore.running.value = false
                startBtn?.text = "Mula"
                packageManager.getLaunchIntentForPackage(packageName)
                    ?.let { startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            }
        }
    }

    private fun fallbackCaption(cat: String): String {
        val tag = cat.lowercase().replace(Regex("[^a-z0-9]"), "")
        return (if (cat.isNotBlank()) "$cat — " else "") + "jimat & berkualiti! Tekan beg kuning sekarang 🛒 " +
            (if (tag.isNotBlank()) "#$tag " else "") + "#tiktokshopmalaysia #racuntiktok #fyp #promo"
    }

    /** Nod dari SEMUA tetingkap TikTok (helaian "Share on TikTok" bukan tetingkap aktif). */
    private fun tiktokNodes(): List<AccessibilityNodeInfo> {
        val roots = try {
            windows.mapNotNull { it.root }.filter { it.packageName?.toString() in TIKTOK }
        } catch (e: Exception) {
            emptyList()
        }.ifEmpty { listOfNotNull(rootInActiveWindow?.takeIf { it.packageName?.toString() in TIKTOK }) }
        val out = ArrayList<AccessibilityNodeInfo>(400)
        roots.forEach { root ->
            val stack = ArrayDeque<AccessibilityNodeInfo>()
            stack.add(root)
            while (stack.isNotEmpty() && out.size < 4000) {
                val n = stack.removeLast()
                out += n
                for (i in n.childCount - 1 downTo 0) n.getChild(i)?.let { stack.add(it) }
            }
        }
        return out
    }

    private fun textIs(n: AccessibilityNodeInfo, vararg t: String): Boolean {
        val x = n.text?.toString()?.trim() ?: return false
        return t.any { x.equals(it, ignoreCase = true) }
    }

    private suspend fun saveDraft(f: File, caption: String): Boolean {
        val pkg = TIKTOK.firstOrNull { packageManager.getLaunchIntentForPackage(it) != null } ?: return false
        val uri = androidx.core.content.FileProvider.getUriForFile(this, "$packageName.files", f)
        val send = Intent(Intent.ACTION_SEND)
            .setType("video/mp4")
            .putExtra(Intent.EXTRA_STREAM, uri)
            .setPackage(pkg)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        send.clipData = ClipData.newRawUri("video", uri)
        startActivity(send)

        // 1) helaian "Share on TikTok": pilih Video (kadang terus ke editor)
        val first = waitFor(15000) {
            tiktokNodes().firstOrNull {
                (textIs(it, "Video") && it.viewIdResourceName?.endsWith("qn5") == true) || textIs(it, "Next", "Seterusnya")
            }
        } ?: run { log("draf: helaian/editor TikTok tak muncul"); return false }
        if (textIs(first, "Video")) {
            click(first)
            delay(1500)
        }
        // 2) editor: Next
        val next = waitFor(20000) { tiktokNodes().firstOrNull { textIs(it, "Next", "Seterusnya") } }
            ?: run { log("draf: butang Next tak jumpa"); return false }
        click(next)
        // 3) halaman siaran: isi penerangan
        val edit = waitFor(15000) {
            tiktokNodes().firstOrNull {
                it.isEditable && (it.viewIdResourceName?.endsWith("hi9") == true ||
                    (it.text?.toString() ?: "").contains("description", true) ||
                    (it.text?.toString() ?: "").contains("penerangan", true))
            } ?: tiktokNodes().firstOrNull { it.isEditable }
        } ?: run { log("draf: kotak penerangan tak jumpa"); return false }
        edit.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        delay(300)
        val args = android.os.Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, caption)
        }
        edit.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
        delay(1500)
        // 4) Drafts (BUKAN Post)
        val drafts = waitFor(6000) {
            tiktokNodes().firstOrNull { textIs(it, "Drafts", "Draf", "Simpan ke draf") }
        } ?: run { log("draf: butang Drafts tak jumpa"); return false }
        click(drafts)
        val done = waitFor(20000) {
            if (tiktokNodes().none { textIs(it, "Drafts", "Draf", "Simpan ke draf") }) true else null
        } == true
        if (!done) log("draf: halaman tak tertutup selepas tekan Drafts")
        return done
    }

    // ---------- navigasi automatik ke Product ranking ----------

    private fun inTikTok(): Boolean = rootInActiveWindow?.packageName?.toString() in TIKTOK

    private suspend fun waitTikTok(ms: Long = 4000): Boolean = waitFor(ms) { if (inTikTok()) true else null } == true

    private fun launchTikTok(): Boolean {
        val intent = TIKTOK.firstNotNullOfOrNull { packageManager.getLaunchIntentForPackage(it) } ?: return false
        startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        return true
    }

    private fun bottomProfileTab(): AccessibilityNodeInfo? {
        val h = screenRect().height()
        return allNodes().firstOrNull {
            (it.contentDescription?.toString() == "Profile" || it.contentDescription?.toString() == "Profil") &&
                bounds(it).top > h * 0.8
        }
    }

    /** Cari teks dengan OCR dan tekan. Pulang true kalau jumpa. */
    private suspend fun tapText(tries: Int, minYFrac: Double = 0.0, maxYFrac: Double = 1.0, match: (String) -> Boolean): Boolean {
        val h = screenRect().height()
        repeat(tries) {
            val shot = screenshot()
            if (shot != null) {
                val lines = ocrLines(shot)
                shot.recycle()
                val hit = lines.firstOrNull {
                    match(it.text.lowercase()) && it.rect.centerY() >= h * minYFrac && it.rect.centerY() <= h * maxYFrac
                }
                if (hit != null) {
                    tap(hit.rect.exactCenterX(), hit.rect.exactCenterY())
                    return true
                }
            }
            delay(1200)
        }
        return false
    }

    /** Profile > tab Showcase > TikTok Shop for Creator > Products > Product ranking. */
    private var navCount = 0

    private suspend fun navigateToRanking(): Boolean {
        navCount++
        setStatus("Membuka TikTok…")
        log("NAV: buka TikTok")
        if (!inTikTok()) {
            if (!launchTikTok()) {
                setStatus("App TikTok tidak dijumpai.")
                return false
            }
            if (!waitTikTok(8000)) return false
            delay(2500)
        }
        if (tabsNode() != null) return true
        // kembali ke skrin utama TikTok (ada bar bawah Profile)
        repeat(6) {
            if (bottomProfileTab() != null) return@repeat
            performGlobalAction(GLOBAL_ACTION_BACK)
            delay(1200)
        }
        val prof = waitFor(4000) { bottomProfileTab() } ?: run { log("NAV: tab Profile tak jumpa"); return false }
        click(prof)
        delay(2500)
        setStatus("Profile › Showcase…")
        // tab Showcase (ikon beg) di profil
        allNodes().firstOrNull {
            it.contentDescription?.toString() == "Shopping bag" && it.viewIdResourceName?.endsWith("kmk") == true
        }?.let { click(it); delay(2000) }
        setStatus("TikTok Shop for Creator…")
        if (!tapText(4, 0.1, 0.6) { it.contains("shop for creator") || it.contains("shop untuk kreator") || it.contains("shop for creators") }) {
            log("NAV: 'TikTok Shop for Creator' tak jumpa")
            return false
        }
        delay(4000)
        setStatus("Creator Centre › Products…")
        if (!tapText(5, 0.85, 0.97) { it == "products" || it == "produk" || it == "product" }) {
            log("NAV: tab Products tak jumpa")
            return false
        }
        delay(3500)
        setStatus("Product ranking…")
        if (!tapText(5, 0.1, 0.5) { it.contains("product ranking") || it.contains("kedudukan produk") || it == "product" }) {
            log("NAV: 'Product ranking' tak jumpa")
            return false
        }
        val ok = waitFor(8000) { tabsNode() } != null
        log("NAV: ranking ${if (ok) "OK" else "GAGAL"}")
        return ok
    }

    // ---------- navigasi ----------

    /** Bar tab kategori halaman ranking: HorizontalScrollView selebar skrin di bahagian atas. */
    private fun tabsNode(): AccessibilityNodeInfo? {
        val root = rootInActiveWindow ?: return null
        if (root.packageName?.toString() !in TIKTOK) return null
        val w = screenRect().width()
        val h = screenRect().height()
        return allNodes().firstOrNull {
            val b = bounds(it)
            it.className?.toString()?.endsWith("HorizontalScrollView") == true && it.isScrollable &&
                b.width() >= w * 0.9 && b.top in (h * 0.09).toInt()..(h * 0.22).toInt()
        }
    }

    private fun pdpOrSheetOpen(): Boolean = allNodes().any {
        val t = ((it.contentDescription ?: "").toString() + "|" + (it.text ?: "")).lowercase()
        t.contains("buy now") || t.contains("beli sekarang") || t.contains("send to") ||
            t.contains("copy link") || t.contains("hantar kepada")
    }

    private suspend fun backToList() {
        repeat(5) {
            waitTikTok(4000)
            delay(500)
            if (!pdpOrSheetOpen()) return
            performGlobalAction(GLOBAL_ACTION_BACK)
            delay(1300)
        }
    }

    /** Tutup menu Kongsi kalau masih terbuka (kekal di halaman produk). */
    private suspend fun backToPdp() {
        repeat(2) {
            val sheet = allNodes().any {
                val t = ((it.contentDescription ?: "").toString() + "|" + (it.text ?: "")).lowercase()
                t.contains("send to") || t.contains("copy link") || t.contains("hantar kepada")
            }
            if (!sheet) return
            performGlobalAction(GLOBAL_ACTION_BACK)
            delay(1000)
        }
    }

    /** Pilih tab kategori dengan nama tertentu (skrol bar tab kalau perlu). */
    private suspend fun selectTab(cat: String): Boolean {
        repeat(6) { tabsNode()?.performAction(AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD); delay(200) }
        repeat(8) {
            val bar = tabsNode() ?: return false
            val bb = bounds(bar)
            val shot = screenshot() ?: return false
            val hit = ocrLines(shot).flatMap { splitTabs(it) }.firstOrNull {
                it.rect.centerY() in bb.top..bb.bottom && cleanTab(it.text) == cat &&
                    it.rect.left >= bb.left + 8 && it.rect.right <= bb.right - 8
            }
            shot.recycle()
            if (hit != null) {
                tap(hit.rect.exactCenterX(), hit.rect.exactCenterY())
                delay(2000)
                return true
            }
            if (!bar.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)) return false
            delay(600)
        }
        return false
    }

    /** Pastikan berada di halaman ranking; kalau tersesat, navigasi semula dari Profile. */
    private suspend fun ensureRanking(): Boolean {
        waitTikTok(4000)
        if (waitFor(2500) { tabsNode() } != null) return true
        repeat(3) {
            performGlobalAction(GLOBAL_ACTION_BACK)
            delay(1300)
            waitTikTok(3000)
            if (waitFor(1500) { tabsNode() } != null) return true
        }
        log("Tersesat — navigasi semula ke ranking")
        return navigateToRanking()
    }

    // ---------- teks ----------

    private fun isEarn(t: String): Boolean {
        val l = t.lowercase().replace(" ", "")
        return (l.startsWith("earn") || l.startsWith("dapat") || l.startsWith("peroleh")) && l.contains("rm")
    }

    private fun isSold(t: String): Boolean {
        val l = t.lowercase()
        return l.contains("sold") || l.contains("terjual")
    }

    private fun findShareButton(): AccessibilityNodeInfo? = allNodes().firstOrNull {
        val d = (it.contentDescription ?: "").toString().lowercase().trim()
        (d == "share" || d == "kongsi") && bounds(it).top < screenRect().height() * 0.2
    }

    /** Nama produk di halaman produk (TextView tajuk yang bermula dengan ikon "￼"). */
    private fun readProductName(): String {
        val h = screenRect().height()
        val texts = allNodes().filter {
            it.viewIdResourceName?.endsWith("tv_search_input") != true && bounds(it).top < h * 0.85
        }.mapNotNull { it.text?.toString() }
        val title = texts.firstOrNull { it.contains('￼') && it.replace("￼", "").trim().length > 10 }
            ?: texts.filter {
                it.length in 15..250 && !it.contains("RM") && !isSold(it) && !it.contains("http")
            }.maxByOrNull { it.length }
        return title?.replace("￼", "")?.trim()?.removeSuffix("...")?.trim() ?: ""
    }

    // ---------- OCR & screenshot ----------

    private data class Line(val text: String, val rect: Rect, val words: List<Line> = emptyList())

    /**
     * OCR kadang gabungkan beberapa tab dalam satu baris ("Furniture Home Supplies Sport").
     * Pecahkan ikut jarak antara perkataan: jarak besar = tab lain.
     */
    private fun splitTabs(l: Line): List<Line> {
        if (l.words.size < 2) return listOf(l)
        val ws = l.words.sortedBy { it.rect.left }
        val out = mutableListOf<Line>()
        var cur = mutableListOf(ws.first())
        for (w in ws.drop(1)) {
            val prev = cur.last()
            val gap = w.rect.left - prev.rect.right
            if (gap > prev.rect.height() * 0.9) {
                out += merge(cur); cur = mutableListOf(w)
            } else cur += w
        }
        out += merge(cur)
        return out
    }

    private fun merge(ws: List<Line>): Line {
        val r = Rect(ws.first().rect)
        ws.drop(1).forEach { r.union(it.rect) }
        return Line(ws.joinToString(" ") { it.text }, r)
    }

    private suspend fun ocrLines(bmp: Bitmap): List<Line> = suspendCancellableCoroutine { cont ->
        ocr.process(InputImage.fromBitmap(bmp, 0))
            .addOnSuccessListener { res ->
                val out = mutableListOf<Line>()
                res.textBlocks.forEach { b ->
                    b.lines.forEach { l ->
                        l.boundingBox?.let { box ->
                            val words = l.elements.mapNotNull { e -> e.boundingBox?.let { Line(e.text, it) } }
                            out += Line(l.text, box, words)
                        }
                    }
                }
                // abaikan bar terapung kita & status bar
                val minY = (screenRect().height() * 0.055).toInt()
                if (cont.isActive) cont.resume(out.filter { it.rect.top > minY })
            }
            .addOnFailureListener { if (cont.isActive) cont.resume(emptyList()) }
    }

    private suspend fun screenshot(): Bitmap? {
        if (Build.VERSION.SDK_INT < 30) return null
        delay(350) // had kadar takeScreenshot
        return suspendCancellableCoroutine { cont ->
            takeScreenshot(0, mainExecutor, object : AccessibilityService.TakeScreenshotCallback {
                override fun onSuccess(res: AccessibilityService.ScreenshotResult) {
                    val hw = Bitmap.wrapHardwareBuffer(res.hardwareBuffer, res.colorSpace)
                    val soft = hw?.copy(Bitmap.Config.ARGB_8888, false)
                    hw?.recycle()
                    res.hardwareBuffer.close()
                    if (cont.isActive) cont.resume(soft)
                }

                override fun onFailure(code: Int) { if (cont.isActive) cont.resume(null) }
            })
        }
    }

    private suspend fun saveCrop(bmp: Bitmap, r: Rect, name: String): String? = withContext(Dispatchers.IO) {
        try {
            val c = Rect(r)
            if (!c.intersect(0, 0, bmp.width, bmp.height) || c.width() < 10 || c.height() < 10) return@withContext null
            val crop = Bitmap.createBitmap(bmp, c.left, c.top, c.width(), c.height())
            val f = File(HotStore.imageDir, name)
            FileOutputStream(f).use { crop.compress(Bitmap.CompressFormat.JPEG, 88, it) }
            crop.recycle()
            f.absolutePath
        } catch (e: Exception) {
            null
        }
    }

    // ---------- utiliti nod ----------

    private fun allNodes(): List<AccessibilityNodeInfo> {
        val root = rootInActiveWindow ?: return emptyList()
        val out = ArrayList<AccessibilityNodeInfo>(400)
        val stack = ArrayDeque<AccessibilityNodeInfo>()
        stack.add(root)
        while (stack.isNotEmpty() && out.size < 3000) {
            val n = stack.removeLast()
            out += n
            for (i in n.childCount - 1 downTo 0) n.getChild(i)?.let { stack.add(it) }
        }
        return out
    }

    private fun bounds(n: AccessibilityNodeInfo) = Rect().also { n.getBoundsInScreen(it) }

    private fun screenRect(): Rect {
        val m = resources.displayMetrics
        return Rect(0, 0, m.widthPixels, m.heightPixels)
    }

    private suspend fun click(n: AccessibilityNodeInfo) {
        var c: AccessibilityNodeInfo? = n
        repeat(5) {
            val cur = c ?: return@repeat
            if (cur.isClickable && cur.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return
            c = cur.parent
        }
        val b = bounds(n)
        tap(b.exactCenterX(), b.exactCenterY())
    }

    private suspend fun <T> waitFor(ms: Long, f: () -> T?): T? {
        val end = System.currentTimeMillis() + ms
        while (System.currentTimeMillis() < end) {
            f()?.let { return it }
            delay(300)
        }
        return null
    }

    // ---------- gerak isyarat ----------

    private suspend fun gesture(path: Path, dur: Long): Boolean = suspendCancellableCoroutine { cont ->
        val g = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, dur)).build()
        val ok = dispatchGesture(g, object : AccessibilityService.GestureResultCallback() {
            override fun onCompleted(d: GestureDescription?) { if (cont.isActive) cont.resume(true) }
            override fun onCancelled(d: GestureDescription?) { if (cont.isActive) cont.resume(false) }
        }, null)
        if (!ok && cont.isActive) cont.resume(false)
    }

    private suspend fun tap(x: Float, y: Float): Boolean =
        gesture(Path().apply { moveTo(x, y) }, 60)

    private suspend fun swipe(x1: Float, y1: Float, x2: Float, y2: Float): Boolean =
        gesture(Path().apply { moveTo(x1, y1); lineTo(x2, y2) }, 450)

    // ---------- dump (untuk baiki masalah) ----------

    private suspend fun dumpScreen() {
        val root = rootInActiveWindow
        val sb = StringBuilder()
        sb.append("pkg=").append(root?.packageName).append(" screen=").append(screenRect()).append('\n')
        fun walk(n: AccessibilityNodeInfo, depth: Int) {
            if (sb.length > 300_000) return
            val b = bounds(n)
            sb.append("  ".repeat(depth))
                .append(n.className?.toString()?.substringAfterLast('.') ?: "?")
                .append(" [").append(b.left).append(',').append(b.top).append(',')
                .append(b.right).append(',').append(b.bottom).append(']')
            n.viewIdResourceName?.let { sb.append(" id=").append(it.substringAfter(":id/")) }
            n.text?.let { sb.append(" t=\"").append(it.toString().replace('\n', ' ').take(120)).append('"') }
            n.contentDescription?.let { sb.append(" d=\"").append(it.toString().replace('\n', ' ').take(120)).append('"') }
            if (n.isClickable) sb.append(" CLICK")
            if (n.isScrollable) sb.append(" SCROLL")
            sb.append('\n')
            for (i in 0 until n.childCount) n.getChild(i)?.let { walk(it, depth + 1) }
        }
        root?.let { walk(it, 0) }
        sb.append("--- OCR ---\n")
        screenshot()?.let { bmp ->
            ocrLines(bmp).forEach { sb.append(it.rect.toShortString()).append(' ').append(it.text).append('\n') }
            bmp.recycle()
        }
        val f = HotStore.dumpFile
        val prev = if (f.exists() && f.length() < 1_000_000) f.readText() else ""
        f.writeText(prev + "\n===== DUMP ${java.util.Date()} =====\n" + sb)
        setStatus("Dump disimpan. Studio Jana > Hot > Kongsi dump.")
    }

    companion object {
        @Volatile
        var instance: RankingService? = null
        private val TIKTOK = setOf("com.ss.android.ugc.trill", "com.zhiliaoapp.musically")
    }
}
