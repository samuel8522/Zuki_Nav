package com.th4rv4.zukinav.ui

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.session.MediaSession
import android.os.IBinder
import android.os.PowerManager
import android.view.KeyEvent

/**
 * Foreground session lifetime for the bundled voice view (0.5.1 hardening).
 * Holds a partial wake lock, media audio focus and a MediaSession so paired
 * headset/media buttons can drive PTT through the media-button path while
 * the screen is off. Actual background audio delivery and screen-off PTT
 * still need verification on physical devices. All resource holds are
 * best-effort: failures fall back to the previous foreground-service-only
 * behaviour.
 */
class RiderVoiceService : Service() {
    companion object {
        @Volatile var active = false
        /** Invoked to end the session; TrailTalkScreen resets its keep flag. */
        @Volatile var endSession: (() -> Unit)? = null

        /** Set by TrailTalkScreen while the voice view is alive: true = press, false = release. */
        @Volatile var pttHook: ((Boolean) -> Unit)? = null

        private const val CHANNEL = "stormtrail_voice"
        private const val END = "app.throttletrail.rider.END_VOICE"
    }

    private var wakeLock: PowerManager.WakeLock? = null
    private var focusRequest: AudioFocusRequest? = null
    private var session: MediaSession? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == END) {
            endSession?.invoke()
            stopSelf()
            return START_NOT_STICKY
        }
        try {
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL, "StormTrail voice session", NotificationManager.IMPORTANCE_LOW))
            val open = PendingIntent.getActivity(this, 0,
                Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val end = PendingIntent.getService(this, 1,
                Intent(this, RiderVoiceService::class.java).setAction(END),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val n = Notification.Builder(this, CHANNEL)
                .setSmallIcon(android.R.drawable.ic_btn_speak_now)
                .setContentTitle("StormTrail voice session")
                .setContentText("Voice group active · tap End to disconnect")
                .setOngoing(true)
                .setContentIntent(open)
                .addAction(Notification.Action.Builder(null, "End", end).build())
                .build()
            startForeground(572, n,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE or ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
            active = true
            holdResources()
        } catch (_: Exception) {
            active = false
            endSession?.invoke()
            stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun holdResources() {
        try {
            val pm = getSystemService(PowerManager::class.java)
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "stormtrail:voice").apply {
                setReferenceCounted(false)
                acquire(4 * 60 * 60 * 1000L)
            }
        } catch (_: Exception) { wakeLock = null }
        try {
            val am = getSystemService(AudioManager::class.java)
            focusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build())
                .build()
            am.requestAudioFocus(focusRequest!!)
        } catch (_: Exception) { focusRequest = null }
        try {
            session = MediaSession(this, "StormTrail PTT").apply {
                setCallback(object : MediaSession.Callback() {
                    @Suppress("DEPRECATION")
                    override fun onMediaButtonEvent(mediaButtonIntent: Intent?): Boolean {
                        val ev = mediaButtonIntent?.getParcelableExtra<KeyEvent>(Intent.EXTRA_KEY_EVENT)
                            ?: return false
                        when (ev.keyCode) {
                            KeyEvent.KEYCODE_HEADSETHOOK,
                            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
                            KeyEvent.KEYCODE_MEDIA_PLAY,
                            KeyEvent.KEYCODE_MEDIA_STOP -> {
                                if (ev.action == KeyEvent.ACTION_DOWN && ev.repeatCount == 0) pttHook?.invoke(true)
                                if (ev.action == KeyEvent.ACTION_UP) pttHook?.invoke(false)
                                return true
                            }
                        }
                        return false
                    }
                })
                isActive = true
            }
        } catch (_: Exception) { session = null }
    }

    override fun onDestroy() {
        active = false
        pttHook = null
        try { session?.isActive = false; session?.release() } catch (_: Exception) { }
        session = null
        try { focusRequest?.let { getSystemService(AudioManager::class.java).abandonAudioFocusRequest(it) } } catch (_: Exception) { }
        focusRequest = null
        try { wakeLock?.release() } catch (_: Exception) { }
        wakeLock = null
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }
}
