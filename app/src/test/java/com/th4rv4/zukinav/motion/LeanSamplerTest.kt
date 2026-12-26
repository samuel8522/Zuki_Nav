package com.th4rv4.zukinav.motion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class LeanSamplerTest {
    @Test fun storesAboutOnePointPerSecondOnSteadyLean() {
        val s = LeanSampler()
        var kept = 0
        // 50 Hz samples for 10 s at a steady 20 degrees.
        for (i in 0..500) if (s.offer(i * 20L, 20.0)) kept++
        assertTrue("kept=$kept", kept in 10..12)
    }

    @Test fun extraPointsOnFastLeanChange() {
        val s = LeanSampler()
        assertTrue(s.offer(0, 0.0))
        assertFalse(s.offer(100, 5.0))          // too soon after last point
        assertTrue(s.offer(200, 5.0))           // >1 degree change at 5 Hz cap
        assertFalse(s.offer(300, 5.5))          // small change, not yet 1 s
        assertTrue(s.offer(1_200, 5.5))         // regular 1 s point
    }

    @Test fun wholeTripCurveNotOnePoint() {
        val s = LeanSampler()
        val kept = ArrayList<Pair<Long, Double>>()
        // 60 s ride: lean swings like corners, sampled at 50 Hz.
        for (i in 0..3_000) {
            val t = i * 20L
            val lean = 25.0 * kotlin.math.sin(t / 4_000.0)
            if (s.offer(t, lean)) kept += t to lean
        }
        assertTrue("points=${kept.size}", kept.size > 60)
        assertTrue(kept.maxOf { it.second } > 20.0)
        assertTrue(kept.minOf { it.second } < -20.0)
    }

    @Test fun filterTracksGravityAndCalibration() {
        val f = LeanFilter(calibrationDeg = 3.0)
        var lean = 0.0
        repeat(200) { lean = f.update(0.0, 23.0, 0.02) }   // gravity says 23, zero offset 3
        assertTrue(abs(lean - 20.0) < 0.5)
    }

    @Test fun filterGyroCarriesFastMovement() {
        val f = LeanFilter()
        f.update(0.0, 0.0, 0.02)
        // Rolling right at 30 deg/s for half a second, gravity lagging at 0.
        var lean = 0.0
        repeat(25) { lean = f.update(30.0, 0.0, 0.02) }
        assertTrue("lean=$lean", lean > 8.0)
    }

    @Test fun altitudeSeriesParses() {
        val lines = listOf(
            "L 1000 119",
            "A 1000 5423 13.0827 80.2707 423 91",
            "A 2000 5430 - - 450 -",
            "S minutes=1 right=12 left=10",
        )
        val alts = RideMotion.altitudes(lines)
        assertEquals(2, alts.size)
        assertEquals(542.3, alts[0].altitudeM, 0.001)
        assertEquals(42.3, alts[0].speedKmh, 0.001)
        assertEquals(91, alts[0].engineTempC)
        assertEquals(null, alts[1].lat)
        assertEquals(11.9, RideMotion.leans(lines)[0].second, 0.001)
    }
}
