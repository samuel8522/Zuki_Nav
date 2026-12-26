package com.th4rv4.zukinav.motion

import kotlin.math.abs

/**
 * Decides which lean samples are stored, so a ride's lean curve is a curve —
 * not one point. Continuous sensor samples (tens per second) are throttled to
 * about one stored point per second, plus an extra point whenever lean moves
 * more than [changeDeg] (at most every [minChangeIntervalMs], ~5 Hz), so
 * corner entry/exit shape survives in the backup motion file and graphs.
 */
class LeanSampler(
    private val minIntervalMs: Long = 1_000,
    private val changeDeg: Double = 1.0,
    private val minChangeIntervalMs: Long = 200,
) {
    private var lastAtMs: Long? = null
    private var lastDeg: Double = 0.0

    fun reset() {
        lastAtMs = null
        lastDeg = 0.0
    }

    /** True when this sample should be stored as an `L` point. */
    fun offer(atMs: Long, leanDeg: Double): Boolean {
        val last = lastAtMs
        val keep = when {
            last == null -> true
            atMs - last >= minIntervalMs -> true
            atMs - last >= minChangeIntervalMs && abs(leanDeg - lastDeg) > changeDeg -> true
            else -> false
        }
        if (keep) {
            lastAtMs = atMs
            lastDeg = leanDeg
        }
        return keep
    }
}

/**
 * Complementary filter for live lean: gyro roll rate carries fast movement,
 * the gravity vector pulls drift back to true vertical. [calibrationDeg] is
 * the persisted zero offset (phone mounted slightly tilted), subtracted from
 * every reading.
 */
class LeanFilter(
    private val alpha: Double = 0.96,
    var calibrationDeg: Double = 0.0,
) {
    var leanDeg: Double = 0.0
        private set
    private var started = false

    fun reset() {
        started = false
        leanDeg = 0.0
    }

    /**
     * One fused update. [gyroRollRateDegS] is roll rate about the bike's
     * forward axis (right lean positive), [gravityRollDeg] the roll from the
     * gravity/accelerometer vector, [dtSeconds] time since the last update.
     */
    fun update(gyroRollRateDegS: Double, gravityRollDeg: Double, dtSeconds: Double): Double {
        val gravity = gravityRollDeg - calibrationDeg
        leanDeg = if (!started || dtSeconds <= 0.0 || dtSeconds > 0.5) {
            started = true
            gravity
        } else {
            val predicted = leanDeg + gyroRollRateDegS * dtSeconds
            alpha * predicted + (1.0 - alpha) * gravity
        }
        return leanDeg
    }
}
