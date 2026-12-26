package com.th4rv4.zukinav.talk

/**
 * Talk codec configuration (FRMCS roadmap, codec step).
 *
 * Active today (consumer internet, WebRTC): Opus mono voice profile —
 * 48 kHz clock, 1 channel, 32 kbps cap, DTX + in-band FEC on, stereo off,
 * 20 ms ptime. talk.html applies exactly this (setCodecPreferences puts
 * Opus first, sender maxBitrate caps at 32 kbps, SDP fmtp is munged to
 * [OpusProfile.fmtp], receiver playout delay hint targets the same
 * 20-60 ms low-latency jitter window). The negotiated codec read back
 * from getStats is shown in Talk; nothing is claimed beyond that.
 *
 * AMR-WB / EVS are the 3GPP MCPTT codecs, but they only exist on the
 * SIP/IMS/PJSIP path, which is a disabled scaffold (SipPjsipScaffold):
 * no IMS core, no registrar, no native codec bundled, EVS licensing is
 * not free. They are therefore declared here as disabled codec
 * preferences with their exact SDP/config fields, ready for a testbed,
 * and are never offered on the WebRTC path. No fake native codec.
 */
object CodecConfig {
    /** Roadmap low-latency jitter window, ms (min/max prefetch). */
    const val JITTER_MIN_MS = 20
    const val JITTER_MAX_MS = 60

    /** Packetization time for every voice codec profile, ms. */
    const val PTIME_MS = 20

    object OpusProfile {
        const val MIME = "audio/opus"
        const val CLOCK_RATE = 48000
        const val CHANNELS = 1 // mono voice
        const val MAX_BITRATE_BPS = 32000
        const val USE_DTX = true
        const val USE_INBAND_FEC = true

        /** Exact SDP fmtp parameters applied to the Opus payload. */
        val fmtpParams: Map<String, String> = linkedMapOf(
            "minptime" to "10",
            "useinbandfec" to "1",
            "usedtx" to "1",
            "stereo" to "0",
            "sprop-stereo" to "0",
            "maxaveragebitrate" to MAX_BITRATE_BPS.toString(),
        )

        fun fmtp(payloadType: Int): String =
            "a=fmtp:$payloadType " +
                fmtpParams.entries.joinToString(";") { "${it.key}=${it.value}" }

        fun summary(): String =
            "Opus mono 32kbps DTX/FEC ptime ${PTIME_MS}ms"
    }

    /** One disabled SIP/IMS codec preference for the PJSIP scaffold. */
    data class ImsCodecPreference(
        val name: String,
        /** PJSIP/pjmedia codec id, e.g. "AMR-WB/16000/1". */
        val pjsipCodecId: String,
        val clockRate: Int,
        val channels: Int,
        /** pjmedia codec priority; 0 = disabled (PJMEDIA_CODEC_PRIO_DISABLED). */
        val pjsipPriority: Int,
        val enabled: Boolean,
        val sdpLines: List<String>,
        val note: String,
    )

    /**
     * Employee codec spec, exact: AMR-WB 16 kHz octet-aligned,
     * mode-set 0-8 (all modes 6.60-23.85 kbps), or EVS; ptime 20 ms;
     * jitter buffer min/max 20-60 ms low latency. Both disabled until
     * an IMS testbed + native codecs exist.
     */
    val imsCodecPreferences: List<ImsCodecPreference> = listOf(
        ImsCodecPreference(
            name = "AMR-WB",
            pjsipCodecId = "AMR-WB/16000/1",
            clockRate = 16000,
            channels = 1,
            pjsipPriority = 0, // disabled
            enabled = false,
            sdpLines = listOf(
                "a=rtpmap:96 AMR-WB/16000/1",
                "a=fmtp:96 octet-align=1;mode-set=0,1,2,3,4,5,6,7,8;" +
                    "mode-change-period=2;mode-change-capability=2;" +
                    "mode-change-neighbor=1;max-red=0",
                "a=ptime:$PTIME_MS",
                "a=maxptime:$PTIME_MS",
            ),
            note = "MCPTT baseline codec; needs OpenCore-AMR-WB in the " +
                "PJSIP build (PJMEDIA_HAS_OPENCORE_AMRWB_CODEC) + IMS.",
        ),
        ImsCodecPreference(
            name = "EVS",
            pjsipCodecId = "EVS/16000/1",
            clockRate = 16000,
            channels = 1,
            pjsipPriority = 0, // disabled
            enabled = false,
            sdpLines = listOf(
                "a=rtpmap:97 EVS/16000/1",
                "a=fmtp:97 br=5.9-24.4;bw=nb-swb;evs-mode-switch=0",
                "a=ptime:$PTIME_MS",
                "a=maxptime:$PTIME_MS",
            ),
            note = "No EVS codec ships in PJSIP; external licensed codec " +
                "+ IMS required. Declared for testbed parity only.",
        ),
    )

    /**
     * PJSIP-side codec/jitter settings for the disabled scaffold:
     * config_site.h codec flags plus pjsua media jitter-buffer fields
     * (jb_min_pre/jb_max_pre/jb_max in ms) for the 20-60 ms window.
     */
    const val PJSIP_CODEC_CONFIG: String = """
        /* config_site.h additions (disabled scaffold, see SipPjsipScaffold) */
        #define PJMEDIA_HAS_OPUS_CODEC 1
        #define PJMEDIA_HAS_OPENCORE_AMRWB_CODEC 1  /* AMR-WB 16kHz */
        /* EVS: no in-tree PJSIP codec; external licensed module required */

        /* pjsua media config (runtime, when a testbed exists):
           codec priorities: AMR-WB/16000/1 = 0 (disabled),
                             EVS/16000/1    = 0 (disabled),
                             opus/48000/2   = 255 (active fallback)
           jitter buffer low latency:
             cfg.media.jb_init    = 20;  // ms initial prefetch
             cfg.media.jb_min_pre = 20;  // ms min prefetch
             cfg.media.jb_max_pre = 60;  // ms max prefetch
             cfg.media.jb_max     = 60;  // ms max jitter buffer
           ptime: 20 ms (a=ptime:20 / a=maxptime:20 on every m=audio) */
    """

    /** One-line codec state for the Talk UI. */
    fun summaryLine(networkMode: String): String =
        "Codec ${OpusProfile.summary()} · jitter ${JITTER_MIN_MS}-${JITTER_MAX_MS}ms" +
            " · AMR-WB/EVS IMS only (disabled) · net $networkMode"

    /**
     * Munge an SDP offer/answer so the Opus fmtp carries exactly
     * [OpusProfile.fmtpParams] and the audio section carries ptime.
     * Pure logic, unit-tested; talk.html mirrors it before
     * setLocalDescription. Non-Opus codecs are left untouched.
     */
    fun applyOpusSdp(sdp: String): String {
        val lines = sdp.split("\r\n", "\n").toMutableList()
        val opusPt = lines.firstNotNullOfOrNull { line ->
            Regex("""a=rtpmap:(\d+) opus/48000""").find(line)?.groupValues?.get(1)
        } ?: return sdp
        val fmtp = OpusProfile.fmtp(opusPt.toInt())
        val fmtpIdx = lines.indexOfFirst { it.startsWith("a=fmtp:$opusPt ") }
        if (fmtpIdx >= 0) lines[fmtpIdx] = fmtp
        else {
            val rtpIdx = lines.indexOfFirst { it.startsWith("a=rtpmap:$opusPt ") }
            if (rtpIdx >= 0) lines.add(rtpIdx + 1, fmtp)
        }
        // ptime/maxptime on the audio section (replace or insert after m=audio).
        for (attr in listOf("a=ptime:$PTIME_MS", "a=maxptime:$PTIME_MS")) {
            val name = attr.substringBefore(':')
            val idx = lines.indexOfFirst { it.startsWith("$name:") }
            if (idx >= 0) lines[idx] = attr
            else {
                val mIdx = lines.indexOfFirst { it.startsWith("m=audio") }
                if (mIdx >= 0) lines.add(mIdx + 1, attr)
            }
        }
        return lines.joinToString("\r\n")
    }
}
