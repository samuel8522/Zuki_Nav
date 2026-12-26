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

    @Test fun setupBudgetWarmVsCold() {
        assertEquals(3000L, FrmcsTargets.SESSION_SETUP_BUDGET_MS)
        // Cold: every stage paid. Warm: only subscribe remains.
        val cold = SetupBudget.estimateMs(
            authMs = 40, signalingMs = 900, subscribeMs = 60, mediaMs = 500,
            preauthenticated = false, signalingPrewarmed = false, mediaStandbyReady = false,
        )
        val warm = SetupBudget.estimateMs(
            authMs = 40, signalingMs = 900, subscribeMs = 60, mediaMs = 500,
            preauthenticated = true, signalingPrewarmed = true, mediaStandbyReady = true,
        )
        assertEquals(1500L, cold)
        assertEquals(60L, warm)
        assertTrue(SetupBudget.withinBudget(cold))
        assertTrue(SetupBudget.withinTarget(warm))
        assertFalse(SetupBudget.withinBudget(3000))
        val k = TalkKpi(
            joinToLiveMs = 640, authMs = 0, signalingPrewarmed = true,
            preauthenticated = true, mediaStandbyReady = true, icePreGatherMs = 210,
        )
        assertEquals(true, k.setupWithinBudget())
        assertTrue(k.breakdown().contains("auth pre-derived"))
        assertTrue(k.breakdown().contains("total 640ms/3000ms budget"))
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

    @Test fun codecOpusProfileActive() {
        assertEquals("audio/opus", CodecConfig.OpusProfile.MIME)
        assertEquals(48000, CodecConfig.OpusProfile.CLOCK_RATE)
        assertEquals(1, CodecConfig.OpusProfile.CHANNELS)
        assertEquals(32000, CodecConfig.OpusProfile.MAX_BITRATE_BPS)
        assertTrue(CodecConfig.OpusProfile.USE_DTX)
        assertTrue(CodecConfig.OpusProfile.USE_INBAND_FEC)
        assertEquals(20, CodecConfig.PTIME_MS)
        assertEquals(20, CodecConfig.JITTER_MIN_MS)
        assertEquals(60, CodecConfig.JITTER_MAX_MS)
        assertTrue(CodecConfig.summaryLine("online").contains("AMR-WB/EVS IMS only (disabled)"))
    }

    @Test fun imsCodecsDisabledWithExactSdp() {
        val amr = CodecConfig.imsCodecPreferences.first { it.name == "AMR-WB" }
        assertFalse(amr.enabled); assertEquals(0, amr.pjsipPriority)
        assertEquals("AMR-WB/16000/1", amr.pjsipCodecId)
        assertTrue(amr.sdpLines.any { it.contains("octet-align=1") })
        assertTrue(amr.sdpLines.any { it.contains("mode-set=0,1,2,3,4,5,6,7,8") })
        assertTrue(amr.sdpLines.contains("a=ptime:20"))
        val evs = CodecConfig.imsCodecPreferences.first { it.name == "EVS" }
        assertFalse(evs.enabled); assertEquals(0, evs.pjsipPriority)
        assertTrue(evs.sdpLines.any { it.startsWith("a=rtpmap:97 EVS/16000/1") })
        assertTrue(CodecConfig.PJSIP_CODEC_CONFIG.contains("jb_min_pre = 20"))
        assertTrue(CodecConfig.PJSIP_CODEC_CONFIG.contains("jb_max_pre = 60"))
        assertTrue(CodecConfig.PJSIP_CODEC_CONFIG.contains("jb_max     = 60"))
    }

    @Test fun opusSdpMungeExact() {
        val sdp = "v=0\r\nm=audio 9 UDP/TLS/RTP/SAVPF 111 126\r\n" +
            "a=rtpmap:111 opus/48000/2\r\na=fmtp:111 minptime=10\r\n" +
            "a=rtpmap:126 telephone-event/48000\r\n"
        val out = CodecConfig.applyOpusSdp(sdp)
        assertTrue(out.contains(
            "a=fmtp:111 minptime=10;useinbandfec=1;usedtx=1;stereo=0;" +
                "sprop-stereo=0;maxaveragebitrate=32000"))
        assertTrue(out.contains("a=ptime:20"))
        assertTrue(out.contains("a=maxptime:20"))
        assertTrue(out.contains("a=rtpmap:126 telephone-event/48000"))
        // No Opus -> unchanged, AMR-WB never injected on WebRTC path.
        assertEquals("v=0", CodecConfig.applyOpusSdp("v=0"))
        assertFalse(out.contains("AMR-WB"))
    }
}
