package my.studiojana.work

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import my.studiojana.data.Library
import my.studiojana.data.Status
import my.studiojana.net.ApiException
import my.studiojana.net.GeminiApi
import my.studiojana.net.NexaApi
import java.io.File
import java.io.IOException

/** Jana satu gambar dengan Gemini atau Nexabot (Nano Banana Pro) dan simpan terus dalam app. 4 gambar = 4 worker serentak. */
class ImageWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) { execute() }

    private suspend fun execute(): Result {
        val id = inputData.getString(Jobs.KEY_ID) ?: return Result.failure()
        val item = Library.get(id) ?: return Result.success()
        if (item.status == Status.DONE) return Result.success()
        val batch = item.options["batch"] ?: id

        try {
            setForeground(Notif.foreground(applicationContext, batch.hashCode(), "Menjana gambar…"))
        } catch (e: Exception) {
            // teruskan tanpa foreground
        }

        Library.update(id) { it.copy(status = Status.PROCESSING, progress = "Menjana gambar…", error = null) }
        return try {
            val refs = item.inputs.map { File(it) }.filter { it.exists() }
            val ratio = item.options["ratio"] ?: "1:1"
            val (bytes, mime) = if (item.options["provider"] == "nexabot") {
                NexaApi.generateImage(prompt = item.prompt, aspect = ratio) // Nano Banana Pro: teks sahaja
            } else {
                GeminiApi.generateImage(prompt = item.prompt, images = refs, ratio = ratio)
            }
            if (Library.get(id) == null) return Result.success()
            val ext = if (mime.contains("png")) "png" else "jpg"
            val f = File(Library.mediaDir, "$id.$ext")
            f.writeBytes(bytes)
            Library.update(id) { it.copy(status = Status.DONE, filePath = f.absolutePath, progress = null) }
            Notif.done(applicationContext, batch.hashCode() + 1, "Gambar siap ✅", item.prompt.take(80))
            Result.success()
        } catch (e: ApiException) {
            if ((e.code == 429 || e.code >= 500) && runAttemptCount < 6) {
                Library.update(id) { it.copy(status = Status.QUEUED, progress = "Server sibuk, cuba semula…") }
                Result.retry()
            } else {
                fail(id, e.message ?: "Ralat")
                Result.success()
            }
        } catch (e: IOException) {
            if (runAttemptCount < 6) {
                Library.update(id) { it.copy(status = Status.QUEUED, progress = "Tiada internet, cuba semula…") }
                Result.retry()
            } else {
                fail(id, "Rangkaian: ${e.message}")
                Result.success()
            }
        } catch (e: Exception) {
            fail(id, e.message ?: e.toString())
            Result.success()
        }
    }

    private fun fail(id: String, msg: String) {
        Library.update(id) { it.copy(status = Status.FAILED, error = msg, progress = null) }
    }
}
