package com.th4rv4.zukinav.backup

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.th4rv4.zukinav.util.Prefs
import java.util.concurrent.TimeUnit

/** Retries a pending trip-end export to the rider's chosen SAF folder
 *  (normally a Google Drive folder picked once in Settings). */
class DriveExportWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val prefs = Prefs(applicationContext)
        if (prefs.backupFolder == null) return Result.success()
        if (!prefs.backupPending && prefs.backupLastAt > 0) return Result.success()
        return if (Backup.toSavedFolder(applicationContext)) Result.success() else Result.retry()
    }

    companion object {
        private const val UNIQUE = "drive-export"
        fun enqueue(ctx: Context) {
            val req = OneTimeWorkRequestBuilder<DriveExportWorker>()
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 1, TimeUnit.MINUTES)
                .build()
            WorkManager.getInstance(ctx.applicationContext)
                .enqueueUniqueWork(UNIQUE, ExistingWorkPolicy.KEEP, req)
        }
    }
}
