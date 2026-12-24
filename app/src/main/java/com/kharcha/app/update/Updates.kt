package com.kharcha.app.update

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.kharcha.app.AppContainer
import com.kharcha.app.BuildConfig
import com.kharcha.app.KharchaApp
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.TimeUnit

/** Opt-in update checks: nothing is scheduled or fetched automatically unless the user switched it on. */
object Updates {
    private const val WORK = "update-check"
    private const val WORK_NOW = "update-check-now"
    private const val HOUR = 60 * 60_000L
    private const val DAY = 24 * HOUR
    private val running = Mutex()
    @Volatile private var lastAttempt = 0L

    /** Checks GitHub and remembers the answer so Home and Settings can show it offline. */
    suspend fun check(c: AppContainer): CheckResult {
        val result = UpdateChecker.check()
        when (result) {
            is CheckResult.Available -> c.prefs.setLatestUpdate(result.info)
            CheckResult.UpToDate -> c.prefs.setLatestUpdate(null)
            is CheckResult.Error -> {}
        }
        return result
    }

    /** The one path for automatic checks: notifies once per version, and only while still opted in. */
    suspend fun autoCheck(c: AppContainer) = running.withLock {
        val before = c.prefs.current()
        if (!before.autoUpdateCheck) return@withLock
        // The one-off and periodic jobs can land together; don't ask GitHub twice.
        val now = System.currentTimeMillis()
        // Failed attempts count too, so two queued jobs can't retry back to back.
        if (now - before.lastUpdateCheck !in 0 until HOUR && now - lastAttempt !in 0 until HOUR) {
            lastAttempt = now
            check(c)
        }
        // Re-read: the switch may have been turned off while the request was in flight.
        val s = c.prefs.current()
        val info = s.update ?: return@withLock
        if (s.autoUpdateCheck && s.notifiedUpdate != info.build && c.notifier.updateAvailable(info.version)) {
            c.prefs.setNotifiedUpdate(info.build)
        }
    }

    suspend fun onAppOpen(context: Context, c: AppContainer) {
        UpdateInstaller.restore(context)
        if (BuildConfig.DEBUG) return
        val s = c.prefs.current()
        if (!s.autoUpdateCheck) return
        val since = System.currentTimeMillis() - s.lastUpdateCheck
        schedule(context, true, checkNow = since > DAY || since < 0)
    }

    fun schedule(context: Context, on: Boolean, checkNow: Boolean = true) {
        val wm = WorkManager.getInstance(context)
        if (!on || BuildConfig.DEBUG) {
            wm.cancelUniqueWork(WORK)
            wm.cancelUniqueWork(WORK_NOW)
            return
        }
        val constraints = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).setRequiresBatteryNotLow(true).build()
        // Delayed by a day, so it never doubles up with the immediate check below.
        val daily = PeriodicWorkRequestBuilder<UpdateWorker>(24, TimeUnit.HOURS)
            .setInitialDelay(24, TimeUnit.HOURS)
            .setConstraints(constraints)
            .build()
        wm.enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.KEEP, daily)
        if (checkNow) {
            val once = OneTimeWorkRequestBuilder<UpdateWorker>().setConstraints(constraints).build()
            wm.enqueueUniqueWork(WORK_NOW, ExistingWorkPolicy.KEEP, once)
        }
    }
}

class UpdateWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        Updates.autoCheck((applicationContext as KharchaApp).container)
        return Result.success()
    }
}
