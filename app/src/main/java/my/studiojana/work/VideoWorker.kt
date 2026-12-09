package my.studiojana.work

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import my.studiojana.data.Library
import my.studiojana.data.Prefs
import my.studiojana.data.Status
import my.studiojana.net.ApiException
import my.studiojana.net.KzApi
import my.studiojana.net.NexaApi
import java.io.File
import java.io.IOException

/**
 * Hantar job ke KZMart atau Nexabot (Omni / Veo), semak status setiap 5 saat, kemudian muat turun MP4
 * terus ke dalam app. Kalau app/telefon dimatikan di tengah jalan, job id
 * sudah disimpan, jadi ia sambung semak semula (tak jana dua kali).
 */
class VideoWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) { execute() }

    private suspend fun execute(): Result {
        val id = inputData.getString(Jobs.KEY_ID) ?: return Result.failure()
        val start = Library.get(id) ?: return Result.success() // sudah dipadam
        if (start.status == Status.DONE) return Result.success()
        val nid = id.hashCode()
        val batch = start.options["batch"] ?: id
        val nexa = start.options["provider"] == "nexabot"
        val model = start.options["model"] ?: "omni"

        try {
            setForeground(Notif.foreground(applicationContext, nid, "Menjana video…"))
        } catch (e: Exception) {
            // Sesetengah telefon tak benarkan; kerja tetap diteruskan.
        }

        try {
            val jobId: String = start.jobId ?: run {
                Library.update(id) { it.copy(status = Status.PROCESSING, progress = "Menghantar…", error = null) }
                val o = start.options
                val files = start.inputs.map { File(it) }.filter { it.exists() }
                val newId = if (nexa) {
                    NexaApi.generateVideo(
                        model = model,
                        mode = o["mode"] ?: "sfv",
                        prompt = start.prompt,
                        ratio = o["ratio"] ?: "9:16",
                        resolution = o["resolution"] ?: "720",
                        files = files,
                    )
                } else {
                    KzApi.generate(
                        mode = o["mode"] ?: "sfv",
                        prompt = start.prompt,
                        ratio = o["ratio"] ?: "9:16",
                        resolution = o["resolution"] ?: "720",
                        files = files,
                    )
                }
                Library.update(id) { it.copy(jobId = newId, progress = "Dalam proses…") }
                newId
            }

            // Semak sehingga ~1 jam (720 x 5 saat)
            repeat(720) {
                if (Library.get(id) == null) {
                    if (!nexa) KzApi.cancel(jobId)
                    return Result.success()
                }
                val st = if (nexa) NexaApi.status(model, jobId) else KzApi.status(jobId)
                when (st.optString("status")) {
                    "done" -> {
                        Library.update(id) { it.copy(progress = "Memuat turun…") }
                        val dest = File(Library.mediaDir, "$id.mp4")
                        if (nexa) NexaApi.download(model, jobId, dest) else KzApi.download(jobId, dest)
                        if (Library.get(id) == null) {
                            dest.delete()
                            return Result.success()
                        }
                        Library.update(id) { it.copy(progress = "Memproses video (1080p / watermark)…") }
                        VideoPost.process(applicationContext, dest, VideoPost.fromPrefs())
                        Library.update(id) {
                            it.copy(status = Status.DONE, filePath = dest.absolutePath, progress = null, error = null)
                        }
                        Notif.done(applicationContext, batch.hashCode(), "Video siap ✅", start.prompt.take(80))
                        return Result.success()
                    }
                    "failed", "cancelled" -> {
                        fail(id, st.optString("error").ifBlank { "Gagal di server (kredit dipulangkan)" })
                        // job gagal di server -> Cuba lagi akan jana semula
                        Library.update(id) { it.copy(jobId = null) }
                        return Result.success()
                    }
                    else -> {
                        val pct = st.optInt("progress_pct", -1)
                        val txt = (if (nexa) st.optString("progress") else st.optString("progress_text"))
                            .ifBlank { if (st.optString("status") == "queued") "Dalam giliran server" else "Sedang dijana" }
                        Library.update(id) {
                            it.copy(status = Status.PROCESSING, progress = if (pct >= 0) "$txt ($pct%)" else txt)
                        }
                    }
                }
                delay(5_000)
            }
            return Result.retry()
        } catch (e: ApiException) {
            // 409 = ada job lain sedang aktif; 5xx = server sibuk -> cuba lagi
            return if ((e.code == 409 || e.code == 429 || e.code >= 500) && runAttemptCount < 20) {
                Library.update(id) { it.copy(status = Status.QUEUED, progress = "Menunggu giliran…") }
                Result.retry()
            } else {
                fail(id, e.message ?: "Ralat")
                Result.success()
            }
        } catch (e: IOException) {
            return if (runAttemptCount < 10) {
                Library.update(id) { it.copy(progress = "Tiada internet, cuba semula…") }
                Result.retry()
            } else {
                fail(id, "Rangkaian: ${e.message}")
                Result.success()
            }
        } catch (e: Exception) {
            fail(id, e.message ?: e.toString())
            return Result.success()
        }
    }

    private fun fail(id: String, msg: String) {
        Library.update(id) { it.copy(status = Status.FAILED, error = msg, progress = null) }
    }
}
