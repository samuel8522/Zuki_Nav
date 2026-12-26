package com.th4rv4.zukinav.talk

/**
 * FRMCS/MCX optimization roadmap, honestly adapted to consumer internet.
 *
 * Sammy's roadmap targets (screenshots, 26 Dec 2026):
 *  1. SIP/IMS session setup < 1000 ms (pre-registration, IPsec, 5QI 65/69,
 *     SigComp/compact headers, pre-allocated RTP/RTCP sockets, SDP early
 *     media + implicit floor grant, bypass ICE probing).
 *  2. RTCP APP (PT=204) floor control < 150 ms (immediate non-compound
 *     packets, dedicated priority socket DSCP EF / 5QI 69, adaptive
 *     T100/T101 retransmission 40-50 ms, no jitter-buffer hold on control).
 *  3. ProSe PC5 off-network fallback (monitor NR/IMS + RSRP/SINR via
 *     TelephonyManager, switch IMS PDN -> PC5 sidelink, TS 24.379
 *     off-network call control, decentralized floor arbitration).
 *  4. Android JNI + PJSIP config layer (config_site.h flags, AKA via
 *     libmilenage, short header names, Oboe, pj_jni_attach_jvm, zero-copy
 *     PTT callbacks).
 *
 * Reality on a consumer Android phone with no IMS core, no SIP server and
 * no credentials: the app cannot register to IMS, cannot request 5QI QoS
 * flows, cannot bind the IMS PDN and cannot use ProSe PC5 sidelink. Those
 * are carrier/device-provisioned capabilities, not app features. This file
 * implements the real equivalents that ARE possible over WebRTC + MQTT and
 * keeps the SIP/PJSIP layer as a disabled, documented scaffold
 * (see SipPjsipScaffold) so a future IMS testbed can be wired in without
 * faking it today. Nothing here claims FRMCS/MCPTT certification.
 */
object FrmcsTargets {
    /** Roadmap 1: session setup access target. */
    const val SESSION_SETUP_MS = 1000L

    /** Hard budget: total setup must stay well under 3 s even cold. */
    const val SESSION_SETUP_BUDGET_MS = 3000L

    /** Roadmap 2: floor request -> grant target. */
    const val FLOOR_GRANT_MS = 150L

    /** Roadmap 2: T100/T101 adaptive retransmission window. */
    const val FLOOR_RETRY_MIN_MS = 40L
    const val FLOOR_RETRY_MAX_MS = 50L

    /** DSCP Expedited Forwarding (EF) = 46, traffic class byte 0xB8. */
    const val DSCP_EF = 46
    const val TRAFFIC_CLASS_EF = 0xB8

    /** RTCP APP packet type from the roadmap (floor control). */
    const val RTCP_APP_PT = 204
}

/** Measured KPI sample for one Talk session. Null = not measured yet. */
data class TalkKpi(
    val joinToLiveMs: Long? = null,
    val pttToFloorMs: Long? = null,
    val floorRetries: Int = 0,
    val networkMode: String = "online",
    /** Setup breakdown (talk.html mirrors these): pre-auth wait, media
     *  standby adoption, ICE pre-gather, and warm-path hit flags. */
    val authMs: Long? = null,
    val mediaMs: Long? = null,
    val icePreGatherMs: Long? = null,
    val signalingPrewarmed: Boolean = false,
    val preauthenticated: Boolean = false,
    val mediaStandbyReady: Boolean = false,
) {
    fun setupWithinTarget(): Boolean? =
        joinToLiveMs?.let { it < FrmcsTargets.SESSION_SETUP_MS }

    fun setupWithinBudget(): Boolean? =
        joinToLiveMs?.let { it < FrmcsTargets.SESSION_SETUP_BUDGET_MS }

    fun breakdown(): String = listOfNotNull(
        if (preauthenticated) "auth pre-derived" else authMs?.let { "auth ${it}ms" },
        if (signalingPrewarmed) "signaling prewarmed" else null,
        if (mediaStandbyReady) "media standby ready" else mediaMs?.let { "media ${it}ms" },
        icePreGatherMs?.let { "ice pre-gather ${it}ms" },
        joinToLiveMs?.let {
            "total ${it}ms/${FrmcsTargets.SESSION_SETUP_BUDGET_MS}ms budget · " +
                "${FrmcsTargets.SESSION_SETUP_MS}ms target"
        },
    ).joinToString(" · ")

    fun floorWithinTarget(): Boolean? =
        pttToFloorMs?.let { it < FrmcsTargets.FLOOR_GRANT_MS }

    fun summary(): String {
        val setup = joinToLiveMs?.let { "setup ${it}ms/${FrmcsTargets.SESSION_SETUP_MS}ms" }
            ?: "setup —"
        val floor = pttToFloorMs?.let { "floor ${it}ms/${FrmcsTargets.FLOOR_GRANT_MS}ms" }
            ?: "floor —"
        return "KPI $setup · $floor · retries $floorRetries · $networkMode"
    }
}

/**
 * Compact floor-control packet (roadmap 1 SigComp/compact headers +
 * roadmap 2 RTCP APP PT=204), encoded as short-key fields so the existing
 * encrypted Talk v2 envelope carries it without breaking Space interop:
 * older peers ignore the extra "f" field and still read t/action/holder.
 *
 * Wire shape: {"f":{"pt":204,"a":"g","h":"<holderId>","p":1,"q":[...]}}
 * a: r=request, g=grant, x=release (short names, cf. PJSIP short hname).
 */
object CompactFloor {
    const val ACTION_REQUEST = "r"
    const val ACTION_GRANT = "g"
    const val ACTION_RELEASE = "x"

    fun shortAction(action: String): String = when (action) {
        "request" -> ACTION_REQUEST
        "grant" -> ACTION_GRANT
        "release" -> ACTION_RELEASE
        else -> action.take(1)
    }

    fun longAction(short: String): String = when (short) {
        ACTION_REQUEST -> "request"
        ACTION_GRANT -> "grant"
        ACTION_RELEASE -> "release"
        else -> short
    }

    /** Header bytes of the equivalent RTCP APP packet, for testbed parity. */
    fun rtcpAppHeader(ssrc: Int): ByteArray = byteArrayOf(
        0x80.toByte(), // V=2, P=0, subtype=0
        FrmcsTargets.RTCP_APP_PT.toByte(),
        0, 2, // length: 3 words total - 1
        (ssrc ushr 24).toByte(), (ssrc ushr 16).toByte(),
        (ssrc ushr 8).toByte(), ssrc.toByte(),
        'F'.code.toByte(), 'L'.code.toByte(), 'O'.code.toByte(), 'R'.code.toByte(),
    )
}

/**
 * Adaptive T100/T101-style floor retransmission (roadmap 2): resend the
 * floor request/grant quickly (40 ms, then 50 ms, then capped backoff)
 * until the floor state is observed, instead of waiting for a periodic
 * compound scheduler. Pure logic, unit-tested; talk.html mirrors it.
 */
object FloorRetry {
    const val MAX_ATTEMPTS = 4

    fun delayMs(attempt: Int): Long = when (attempt) {
        0 -> FrmcsTargets.FLOOR_RETRY_MIN_MS // 40 ms
        1 -> FrmcsTargets.FLOOR_RETRY_MAX_MS // 50 ms
        2 -> 90L
        else -> 160L
    }

    fun shouldRetry(attempt: Int, floorSettled: Boolean): Boolean =
        !floorSettled && attempt < MAX_ATTEMPTS
}

/**
 * Decentralized floor arbitration for off-network / signaling-down mode
 * (roadmap 3 equivalent): when no server can arbitrate, every phone runs
 * the same deterministic rule over the last known roster — highest
 * priority wins, then earliest request time, then lowest id — so all
 * phones converge on the same holder without a coordinator. On consumer
 * hardware the "off-network" path is same-Wi-Fi/LAN peer-to-peer plus the
 * Bluetooth helmet headset; ProSe PC5 sidelink itself is not available.
 */
data class FloorClaim(val id: String, val priority: Int, val requestedAtMs: Long)

object DecentralizedFloor {
    fun winner(claims: List<FloorClaim>): FloorClaim? =
        claims.sortedWith(
            compareByDescending<FloorClaim> { it.priority }
                .thenBy { it.requestedAtMs }
                .thenBy { it.id },
        ).firstOrNull()

    fun iWin(myClaim: FloorClaim, others: List<FloorClaim>): Boolean =
        winner(others + myClaim)?.id == myClaim.id
}

/**
 * Signal state machine (roadmap 3): cellular signal level (0-4, -1
 * unknown) + service state drive ONLINE -> DEGRADED -> OFF_NETWORK with
 * hysteresis, so a one-sample dip does not flap the mode. OFF_NETWORK is
 * where a provisioned device would switch to ProSe PC5; here it switches
 * Talk to LAN peer-to-peer + decentralized floor (consumer equivalent).
 */
enum class SignalState { ONLINE, DEGRADED, OFF_NETWORK }

object SignalStateMachine {
    fun next(current: SignalState, signalLevel: Int, inService: Boolean): SignalState = when {
        !inService -> SignalState.OFF_NETWORK
        signalLevel < 0 -> current // unknown: hold state
        signalLevel == 0 -> SignalState.OFF_NETWORK
        signalLevel == 1 ->
            if (current == SignalState.OFF_NETWORK) SignalState.DEGRADED else SignalState.DEGRADED
        signalLevel >= 3 -> SignalState.ONLINE
        else -> // level 2: hysteresis band, only recover one step
            if (current == SignalState.OFF_NETWORK) SignalState.DEGRADED else current
    }
}

/**
 * ProSe PC5 direct-mode configuration (roadmap 3). Real PC5 needs
 * pre-provisioned L2 group IDs from the network/operator; none exist for
 * this app, so [provisionedL2GroupId] stays null and is never invented.
 * For the consumer LAN equivalent, a group id and a link-local multicast
 * IPv6 address are deterministically derived from the channel code hash,
 * so every rider on the same code computes the same LAN multicast group
 * for local floor arbitration. Derived != provisioned, and no PC5
 * sidelink transmission is claimed.
 */
data class ProSeDirectConfig(
    val provisionedL2GroupId: String? = null,
    val provisionedMulticastIpv6: String? = null,
    val derivedL2GroupId: String,
    val derivedMulticastIpv6: String,
) {
    val l2GroupId: String get() = provisionedL2GroupId ?: derivedL2GroupId
    val multicastIpv6: String get() = provisionedMulticastIpv6 ?: derivedMulticastIpv6
    val isProvisioned: Boolean get() = provisionedL2GroupId != null
}

object ProSeDirect {
    fun configFor(code: String): ProSeDirectConfig {
        val digest = java.security.MessageDigest.getInstance("SHA-256")
            .digest("tt-prose-direct-v1:${TalkCodes.normalize(code)}".toByteArray(Charsets.UTF_8))
        val hex = digest.joinToString("") { "%02x".format(it) }
        // Derived group id: clearly labelled, not an operator-provisioned id.
        val groupId = "derived-" + hex.take(12)
        // ff02::/16 link-local multicast, last 32 bits from the hash.
        val tail = hex.takeLast(8)
        val ipv6 = "ff02::${tail.substring(0, 4)}:${tail.substring(4, 8)}"
        return ProSeDirectConfig(derivedL2GroupId = groupId, derivedMulticastIpv6 = ipv6)
    }
}

/** Network modes the fallback monitor can report to Talk. */
enum class TalkNetworkMode { ONLINE, LAN_ONLY, OFFLINE }

object NetworkFallback {
    /**
     * Roadmap 3 decision, consumer equivalent: internet up -> normal
     * MQTT+WebRTC; internet down but Wi-Fi/LAN present -> keep peer-to-peer
     * media, decentralized floor; nothing -> offline, queue presets and
     * keep the helmet Bluetooth route ready. Signal level (0-4, -1 unknown)
     * only downgrades ONLINE when the link is also unvalidated.
     */
    fun decide(
        internetValidated: Boolean,
        wifiOrLan: Boolean,
        cellular: Boolean,
        signalLevel: Int = -1,
    ): TalkNetworkMode = when {
        internetValidated -> TalkNetworkMode.ONLINE
        wifiOrLan -> TalkNetworkMode.LAN_ONLY
        cellular && signalLevel >= 1 -> TalkNetworkMode.ONLINE
        cellular -> TalkNetworkMode.LAN_ONLY
        else -> TalkNetworkMode.OFFLINE
    }
}

/**
 * Session-setup acceleration (SIP/IMS equivalent, no IMS core): keep a
 * persistent warm signaling session between calls (unsubscribe on leave,
 * ping keepalive, rejoin = subscribe-only), pre-derive channel auth/key
 * material before Join is tapped, and pre-establish media paths (standby
 * peer connections with ICE candidate pre-gather, adopted by the first
 * real peer). Pure budget logic, unit-tested; talk.html implements it.
 * Cold setup must stay well under [FrmcsTargets.SESSION_SETUP_BUDGET_MS];
 * warm setup aims at [FrmcsTargets.SESSION_SETUP_MS].
 */
object SetupBudget {
    /** Worst-case cold join estimate from measured stage costs. */
    fun estimateMs(
        authMs: Long,
        signalingMs: Long,
        subscribeMs: Long,
        mediaMs: Long,
        preauthenticated: Boolean,
        signalingPrewarmed: Boolean,
        mediaStandbyReady: Boolean,
    ): Long =
        (if (preauthenticated) 0 else authMs) +
            (if (signalingPrewarmed) 0 else signalingMs) +
            subscribeMs +
            (if (mediaStandbyReady) 0 else mediaMs)

    fun withinBudget(totalMs: Long): Boolean =
        totalMs < FrmcsTargets.SESSION_SETUP_BUDGET_MS

    fun withinTarget(totalMs: Long): Boolean =
        totalMs < FrmcsTargets.SESSION_SETUP_MS
}
