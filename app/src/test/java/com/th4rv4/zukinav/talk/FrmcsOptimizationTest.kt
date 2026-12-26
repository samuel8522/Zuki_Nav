package com.th4rv4.zukinav.talk

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FrmcsOptimizationTest {
    @Test fun targetsMatchRoadmap() {
        assertEquals(1000L, FrmcsTargets.SESSION_SETUP_MS)
        assertEquals(150L, FrmcsTargets.FLOOR_GRANT_MS)
        assertEquals(204, FrmcsTargets.RTCP_APP_PT)
        assertEquals(0xB8, FrmcsTargets.TRAFFIC_CLASS_EF)
    }

    @Test fun floorRetryIs40Then50() {
        assertEquals(40L, FloorRetry.delayMs(0))
        assertEquals(50L, FloorRetry.delayMs(1))
        assertTrue(FloorRetry.shouldRetry(0, floorSettled = false))
        assertFalse(FloorRetry.shouldRetry(0, floorSettled = true))
        assertFalse(FloorRetry.shouldRetry(FloorRetry.MAX_ATTEMPTS, floorSettled = false))
    }

    @Test fun compactFloorShortNamesAndHeader() {
        assertEquals("g", CompactFloor.shortAction("grant"))
        assertEquals("request", CompactFloor.longAction("r"))
        val h = CompactFloor.rtcpAppHeader(0x01020304)
        assertEquals(204, h[1].toInt() and 0xFF)
        assertEquals("FLOR", String(h.copyOfRange(8, 12), Charsets.US_ASCII))
    }

    @Test fun decentralizedFloorDeterministic() {
        val a = FloorClaim("aaa", priority = 0, requestedAtMs = 100)
        val b = FloorClaim("bbb", priority = 2, requestedAtMs = 200)
        val c = FloorClaim("ccc", priority = 0, requestedAtMs = 50)
        assertEquals("bbb", DecentralizedFloor.winner(listOf(a, b, c))?.id)
        assertEquals("ccc", DecentralizedFloor.winner(listOf(a, c))?.id)
        assertTrue(DecentralizedFloor.iWin(b, listOf(a, c)))
        assertFalse(DecentralizedFloor.iWin(a, listOf(b, c)))
    }

    @Test fun networkFallbackModes() {
        assertEquals(
            TalkNetworkMode.ONLINE,
            NetworkFallback.decide(internetValidated = true, wifiOrLan = false, cellular = true),
        )
        assertEquals(
            TalkNetworkMode.LAN_ONLY,
            NetworkFallback.decide(internetValidated = false, wifiOrLan = true, cellular = false),
        )
        assertEquals(
            TalkNetworkMode.OFFLINE,
            NetworkFallback.decide(internetValidated = false, wifiOrLan = false, cellular = false),
        )
    }

    @Test fun signalStateMachineHysteresis() {
        assertEquals(
            SignalState.OFF_NETWORK,
            SignalStateMachine.next(SignalState.ONLINE, signalLevel = 0, inService = true),
        )
        assertEquals(
            SignalState.OFF_NETWORK,
            SignalStateMachine.next(SignalState.ONLINE, signalLevel = 4, inService = false),
        )
        assertEquals(
            SignalState.DEGRADED,
            SignalStateMachine.next(SignalState.OFF_NETWORK, signalLevel = 2, inService = true),
        )
        assertEquals(
            SignalState.ONLINE,
            SignalStateMachine.next(SignalState.DEGRADED, signalLevel = 3, inService = true),
        )
        assertEquals(
            SignalState.DEGRADED,
            SignalStateMachine.next(SignalState.DEGRADED, signalLevel = -1, inService = true),
        )
    }

    @Test fun proseDirectDerivedNotProvisioned() {
        val a = ProSeDirect.configFor("ABC123")
        val b = ProSeDirect.configFor("abc123")
        assertEquals(a, b) // same code -> same LAN multicast group
        assertFalse(a.isProvisioned)
        assertEquals(null, a.provisionedL2GroupId)
        assertTrue(a.derivedL2GroupId.startsWith("derived-"))
        assertTrue(a.derivedMulticastIpv6.startsWith("ff02::"))
        assertFalse(a.derivedL2GroupId.contains("ABC123"))
    }

    @Test fun kpiSummaryAndTargets() {
        val k = TalkKpi(joinToLiveMs = 640, pttToFloorMs = 90, floorRetries = 1)
        assertEquals(true, k.setupWithinTarget())
        assertEquals(true, k.floorWithinTarget())
        assertTrue(k.summary().contains("640ms/1000ms"))
        assertTrue(k.summary().contains("90ms/150ms"))
    }

    @Test fun pjsipScaffoldDisabledWithExactFlags() {
        assertFalse(SipPjsipScaffold.enabled)
        val cfg = SipPjsipScaffold.CONFIG_SITE_H
        assertTrue(cfg.contains("#define PJ_CONFIG_ANDROID 1"))
        assertTrue(cfg.contains("#define PJSIP_HAS_DIGEST_AKA_AUTH 1"))
        assertTrue(cfg.contains("#define PJSIP_ENCODE_SHORT_HNAME 1"))
        assertTrue(cfg.contains("#define PJSIP_DONT_SWITCH_TO_TCP 1"))
        assertTrue(cfg.contains("OBOE"))
    }
}
