package com.th4rv4.zukinav.motion

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Handler
import android.os.Looper
import com.th4rv4.zukinav.service.DashService
import kotlin.math.sqrt
import kotlin.math.abs
import java.util.Locale

/** Parked gyroscope zero check. Phone-axis bias, not an arbitrary lean-angle offset. */
class GyroZeroSamples {
    private val sum = DoubleArray(3)
    private val sq = DoubleArray(3)
    private var n = 0
    private var first = 0L
    private var last = 0L
    private var moving = false
    fun add(t: Long, x: Double, y: Double, z: Double) {
        if (first == 0L) first = t
        last = t
        val v = doubleArrayOf(x, y, z)
        if (v.any { !it.isFinite() } || MotionMath.norm(x,y,z) > 0.12) moving = true
        for (i in 0..2) { sum[i] += v[i]; sq[i] += v[i] * v[i] }
        n++
    }
    fun result(): DoubleArray? {
        if (moving || n < 60 || last - first < 3_000_000_000L) return null
        val means = DoubleArray(3) { sum[it] / n }
        if (means.any { !it.isFinite() || abs(it) > 0.05 }) return null
        for (i in 0..2) if (sqrt(maxOf(0.0, sq[i] / n - means[i] * means[i])) > 0.015) return null
        return means
    }
}

class GyroCalibration(private val context: Context) {
    private val handler = Handler(Looper.getMainLooper())
    private val sm = context.getSystemService(SensorManager::class.java)
    private var listener: SensorEventListener? = null
    private var completion: Runnable? = null
    fun cancel() {
        listener?.let { sm?.unregisterListener(it) }; listener = null
        completion?.let { handler.removeCallbacks(it) }; completion = null
    }
    fun start(onResult: (String) -> Unit) {
        cancel()
        if ((DashService.liveBike?.speedKmh ?: 0) > 0) {
            onResult("Stop the bike before calibrating."); return
        }
        val gyro = sm?.getDefaultSensor(Sensor.TYPE_GYROSCOPE)
        val accel = sm?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        if (gyro == null || accel == null || sm == null) {
            onResult("Gyroscope or accelerometer unavailable."); return
        }
        val samples = GyroZeroSamples()
        var moved = false
        var base: DoubleArray? = null
        var accelCount = 0
        val l = object : SensorEventListener {
            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
            override fun onSensorChanged(e: SensorEvent) {
                if ((DashService.liveBike?.speedKmh ?: 0) > 0) moved = true
                if (e.sensor.type == Sensor.TYPE_GYROSCOPE) samples.add(e.timestamp,e.values[0].toDouble(),e.values[1].toDouble(),e.values[2].toDouble())
                if (e.sensor.type == Sensor.TYPE_ACCELEROMETER) {
                    val v = DoubleArray(3) { e.values[it].toDouble() }
                    if (abs(MotionMath.norm(v[0],v[1],v[2])-MotionMath.G)>0.35) moved=true
                    val b=base
                    if (b==null) base=v else if (MotionMath.degBetween(b,v)>2.0) moved=true
                    accelCount++
                }
            }
        }
        listener = l
        if (!sm.registerListener(l,gyro,SensorManager.SENSOR_DELAY_GAME) || !sm.registerListener(l,accel,SensorManager.SENSOR_DELAY_GAME)) {
            cancel(); onResult("Motion sensors unavailable."); return
        }
        completion = Runnable {
            cancel()
            val result=samples.result()
            if (moved || accelCount<40 || result==null) {
                onResult("Not saved: phone moved or readings were unstable. Try parked with engine off."); return@Runnable
            }
            val p=context.getSharedPreferences(PREF,Context.MODE_PRIVATE)
            p.edit().putFloat("x",result[0].toFloat()).putFloat("y",result[1].toFloat()).putFloat("z",result[2].toFloat()).putString("sensor",gyro.name).putLong("at",System.currentTimeMillis()).apply()
            onResult("Calibrated. Gyro zero saved for the next recording.")
        }.also { handler.postDelayed(it,4300) }
    }
    companion object {
        private const val PREF="stormtrail_gyro_zero"
        fun read(ctx:Context, sensor:Sensor?):DoubleArray {
            val p=ctx.getSharedPreferences(PREF,Context.MODE_PRIVATE)
            if(sensor==null||p.getString("sensor",null)!=sensor.name||p.getLong("at",0)<=0)return DoubleArray(3)
            val result=doubleArrayOf(p.getFloat("x",0f).toDouble(),p.getFloat("y",0f).toDouble(),p.getFloat("z",0f).toDouble())
            return if(result.any{!it.isFinite()||abs(it)>0.05}) DoubleArray(3) else result
        }
        fun status(ctx:Context):String {
            val at=ctx.getSharedPreferences(PREF,Context.MODE_PRIVATE).getLong("at",0)
            return if(at==0L) "Automatic drift correction active. No manual zero saved."
            else "Manual zero saved · "+java.text.SimpleDateFormat("dd MMM, HH:mm",Locale.getDefault()).format(java.util.Date(at))
        }
        fun clear(ctx:Context) { ctx.getSharedPreferences(PREF,Context.MODE_PRIVATE).edit().clear().apply() }
    }
}
