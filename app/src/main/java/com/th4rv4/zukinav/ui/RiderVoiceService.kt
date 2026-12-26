package com.th4rv4.zukinav.ui

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder

/** Foreground session lifetime for the bundled voice view. Actual background
 * audio delivery is device/WebView dependent and requires physical testing. */
class RiderVoiceService : Service() {
    companion object {
        @Volatile var active = false
        @Volatile var endSession: (() -> Unit)? = null
        private const val CHANNEL = "stormtrail_voice"
        private const val END = "app.throttletrail.rider.END_VOICE"
    }
    override fun onBind(intent:Intent?):IBinder?=null
    override fun onStartCommand(intent:Intent?,flags:Int,startId:Int):Int {
        if(intent?.action==END){endSession?.invoke();stopSelf();return START_NOT_STICKY}
        try {
            val nm=getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(NotificationChannel(CHANNEL,"StormTrail voice session",NotificationManager.IMPORTANCE_LOW))
            val open=PendingIntent.getActivity(this,0,Intent(this,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val end=PendingIntent.getService(this,1,Intent(this,RiderVoiceService::class.java).setAction(END),PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val n=Notification.Builder(this,CHANNEL).setSmallIcon(android.R.drawable.ic_btn_speak_now).setContentTitle("StormTrail voice session").setContentText("Voice group active · tap End to disconnect").setOngoing(true).setContentIntent(open).addAction(Notification.Action.Builder(null,"End",end).build()).build()
            startForeground(572,n,ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE or ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
            active=true
        }catch(_:Exception){active=false;endSession?.invoke();stopSelf()}
        return START_NOT_STICKY
    }
    override fun onDestroy(){active=false;stopForeground(STOP_FOREGROUND_REMOVE);super.onDestroy()}
}
