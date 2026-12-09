package my.studiojana.work

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import my.studiojana.data.Kind
import my.studiojana.data.Library
import my.studiojana.data.MediaItem
import my.studiojana.data.Status
import my.studiojana.net.KzApi
import java.util.concurrent.TimeUnit

/** Urus kerja latar belakang (WorkManager). Tetap berjalan walaupun app ditutup. */
object Jobs {
    const val KEY_ID = "itemId"

    // KZMart benarkan 1 job aktif pada satu masa, jadi video dijana satu persatu (beratur).
    private const val VIDEO_QUEUE = "video-queue"

    private val constraints = Constraints.Builder()
        .setRequiredNetworkType(NetworkType.CONNECTED)
        .build()

    fun enqueue(ctx: Context, item: MediaItem) {
        val wm = WorkManager.getInstance(ctx)
        if (item.kind == Kind.VIDEO) {
            val req = OneTimeWorkRequestBuilder<VideoWorker>()
                .setInputData(workDataOf(KEY_ID to item.id))
                .setConstraints(constraints)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.SECONDS)
                .addTag(item.id)
                .build()
            wm.enqueueUniqueWork(VIDEO_QUEUE, ExistingWorkPolicy.APPEND_OR_REPLACE, req)
        } else {
            val req = OneTimeWorkRequestBuilder<ImageWorker>()
                .setInputData(workDataOf(KEY_ID to item.id))
                .setConstraints(constraints)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.SECONDS)
                .addTag(item.id)
                .build()
            wm.enqueueUniqueWork(item.id, ExistingWorkPolicy.REPLACE, req)
        }
    }

    fun retry(ctx: Context, item: MediaItem) {
        Library.update(item.id) {
            // Kekalkan jobId: kalau video sudah dihantar, sambung semak (tiada caj berganda)
            it.copy(status = Status.QUEUED, error = null, progress = "Dalam giliran…")
        }
        Library.get(item.id)?.let { enqueue(ctx, it) }
    }

    /** Padam item. Worker yang sedang berjalan akan nampak item hilang dan berhenti sendiri. */
    fun delete(ctx: Context, item: MediaItem) {
        Library.remove(item.id)
        if (item.kind == Kind.IMAGE) WorkManager.getInstance(ctx).cancelUniqueWork(item.id)
        val job = item.jobId
        if (item.isVideo && item.isActive && job != null && item.options["provider"] != "nexabot") {
            CoroutineScope(Dispatchers.IO).launch { KzApi.cancel(job) }
        }
    }
}
