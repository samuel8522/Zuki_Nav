package com.th4rv4.zukinav.backup

import android.content.Context
import com.th4rv4.zukinav.util.Prefs
import java.util.concurrent.atomic.AtomicBoolean

/** Retries a pending trip-end export to the rider's chosen SAF folder
 *  (normally a Google Drive folder picked once in Settings).
 *  Plain thread retry — no extra dependency. Pending state is kept in
 *  prefs, so opening the app again also re-queues the export. */
object DriveExportWorker {
    private val running = AtomicBoolean(false)

    fun enqueue(ctx: Context) {
        val app = ctx.applicationContext
        if (!running.compareAndSet(false, true)) return
        Thread {
            var delayMs = 60_000L
            try {
                repeat(6) {
                    val prefs = Prefs(app)
                    if (prefs.backupFolder == null) return@Thread
                    if (!prefs.backupPending && prefs.backupLastAt > 0) return@Thread
                    if (Backup.toSavedFolder(app)) return@Thread
                    Thread.sleep(delayMs)
                    delayMs = minOf(delayMs * 2, 30 * 60_000L)
                }
            } catch (e: InterruptedException) {
                // App process going away; pending flag remains for next open.
            } finally {
                running.set(false)
            }
        }.apply { isDaemon = true }.start()
    }
}
