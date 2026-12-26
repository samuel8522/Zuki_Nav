package com.th4rv4.zukinav.talk

import java.util.concurrent.Executors

/**
 * Direct hardware-PTT path (roadmap 4 equivalent): a PTT key-down from the
 * floating button / helmet / hardware key is handled on a dedicated
 * listener thread and invokes the floor request directly, bypassing the
 * general UI dispatcher queue. Only the final WebView call hops to the UI
 * thread (Android requires it); timestamping and dispatch do not wait.
 *
 * Future native layer: the JNI hardware key-down would call
 * [SipEngine.nativeSendFloorRequest] on this same listener thread, with
 * the Oboe audio stream pre-opened in standby ([SipEngine.preOpenOboeStandby])
 * so there is no warm-up latency at key-down. Today the standby equivalent
 * is the pre-acquired, disabled mic track + resumed AudioContext in
 * talk.html (prewarmStandby).
 */
object PttDirectPath {
    private val listener = Executors.newSingleThreadExecutor { r ->
        Thread(r, "tt-ptt-listener").apply { isDaemon = true; priority = Thread.MAX_PRIORITY }
    }

    @Volatile var lastKeyDownAtMs: Long = 0L
        private set

    /** Invoke [action] directly on the PTT listener thread. */
    fun keyDown(action: () -> Unit) {
        lastKeyDownAtMs = System.currentTimeMillis()
        listener.execute(action)
    }

    fun keyUp(action: () -> Unit) {
        listener.execute(action)
    }
}
