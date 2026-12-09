package my.studiojana.hot

import android.app.Activity
import android.content.ClipboardManager
import android.content.Intent
import android.os.Bundle

/**
 * Activity lutsinar yang hidup sekejap untuk menangkap pautan produk:
 *  - dibuka oleh RankingService selepas "Copy link" (baca clipboard — hanya dibenarkan bila app di depan), atau
 *  - dipilih dalam menu Kongsi TikTok (terima teks pautan terus).
 * Terus ditutup supaya TikTok kembali ke depan.
 */
class LinkCatcherActivity : Activity() {
    private var done = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (intent?.action == Intent.ACTION_SEND) {
            deliver(intent.getStringExtra(Intent.EXTRA_TEXT))
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && !done) {
            val cm = getSystemService(ClipboardManager::class.java)
            val text = try {
                cm?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(this)?.toString()
            } catch (e: Exception) {
                null
            }
            deliver(text)
        }
    }

    private fun deliver(text: String?) {
        if (done) return
        done = true
        val link = text?.let { Regex("""https?://\S+""").find(it)?.value }
        if (link != null) HotStore.lastLink.value = link to System.currentTimeMillis()
        finish()
        overridePendingTransition(0, 0)
    }
}
