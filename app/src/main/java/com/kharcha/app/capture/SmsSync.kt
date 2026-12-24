package com.kharcha.app.capture

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.kharcha.app.KharchaApp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.TimeUnit

/**
 * Incremental inbox sync: reads only SMS newer than the last one processed. Used for the first
 * import, on every app open, and by a twice-daily safety-net job that recovers SMS a battery
 * manager stopped from being delivered live.
 */
object SmsSync {
    private val running = Mutex()
    private const val OVERLAP = 10 * 60_000L

    data class Result(val scanned: Int, val added: Int)

    suspend fun run(context: Context, sinceOverride: Long? = null, onProgress: (done: Int, total: Int) -> Unit = { _, _ -> }): Result {
        if (!SmsInbox.hasPermission(context)) return Result(0, 0)
        // Background runs skip if one is already in flight; explicit rescans wait their turn.
        if (sinceOverride != null) running.lock() else if (!running.tryLock()) return Result(0, 0)
        try {
            val c = (context.applicationContext as KharchaApp).container
            val last = c.prefs.current().lastSmsSync
            val since = sinceOverride ?: (last - OVERLAP).coerceAtLeast(0)
            val list = SmsInbox.readSince(context, since)
            val added = c.repository.importSms(list) { done -> onProgress(done, list.size) }
            val newest = list.maxOfOrNull { it.timestamp } ?: last
            if (newest > last) c.prefs.setLastSmsSync(newest)
            return Result(list.size, added)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // SecurityException (permission revoked mid-run), provider errors, DB errors: report nothing, don't crash.
            return Result(0, 0)
        } finally {
            running.unlock()
        }
    }

    fun schedule(context: Context) {
        val req = PeriodicWorkRequestBuilder<SyncWorker>(12, TimeUnit.HOURS, 2, TimeUnit.HOURS)
            .setConstraints(Constraints.Builder().setRequiresBatteryNotLow(true).build())
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork("sms-sync", ExistingPeriodicWorkPolicy.KEEP, req)
    }
}

class SyncWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        SmsSync.run(applicationContext)
        PaymentNotificationListener.ensureBound(applicationContext)
        return Result.success()
    }
}
