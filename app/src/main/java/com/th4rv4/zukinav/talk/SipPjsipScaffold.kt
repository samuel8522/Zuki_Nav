package com.th4rv4.zukinav.talk

/**
 * Roadmap 4 (Android JNI & PJSIP configuration layer) as a disabled
 * scaffold. No native PJSIP code is bundled: PJSIP is dual-licensed
 * (GPL / commercial), there is no IMS core or SIP server to register to,
 * and AKA needs ISIM/USIM access a consumer app does not have. Bundling
 * dead native code would only bloat and break the build.
 *
 * When an IMS/SIP testbed exists (server, identities, provisioning), the
 * integration boundary is [SipEngine]: implement it with a PJSIP JNI
 * module built with [CONFIG_SITE_H], attach native threads to the JVM
 * (pj_jni_attach_jvm), use Oboe for low-latency audio, and forward PTT
 * key-down events through [SipEngine.pttKeyDown] with no copies of the
 * audio path. Until then [SipPjsipScaffold.enabled] stays false and Talk
 * runs on WebRTC + MQTT.
 */
object SipPjsipScaffold {
    /** Flip only with a real SIP/IMS endpoint + provisioned identities. */
    const val enabled: Boolean = false

    /** Exact config_site.h flags from the roadmap, ready for the JNI build. */
    const val CONFIG_SITE_H: String = """
        /* ThrottleTrail FRMCS/PJSIP config_site.h (roadmap 4) */
        #define PJ_CONFIG_ANDROID 1
        #define PJSIP_HAS_DIGEST_AKA_AUTH 1   /* libmilenage, ISIM/USIM AKA */
        #define PJSIP_ENCODE_SHORT_HNAME 1    /* compact headers (roadmap 1) */
        #define PJSIP_DONT_SWITCH_TO_TCP 1    /* stay on UDP, no TCP switch */
        #define PJMEDIA_AUDIO_DEV_HAS_OBOE 1  /* PJMEDIA -> Android Oboe low-latency audio */
        #include <pj/config_site_sample.h>
    """

    /** What a testbed must supply before [enabled] can become true. */
    val requiredProvisioning: List<String> = listOf(
        "SIP/IMS registrar + proxy address (P-CSCF) reachable from the phone",
        "IMPU/IMPI identities and AKA or digest credentials per rider",
        "MCPTT application server (floor control) or off-network profile",
        "QoS policy for 5QI 65/69 flows on the serving network",
        "PJSIP licence choice (GPL compliance or commercial licence)",
    )
}

/** JNI boundary for a future PJSIP engine. Not implemented yet. */
interface SipEngine {
    /**
     * Bind PJSIP ephemeral source ports to the Android OS network handle
     * (Network.bindSocket on the native socket fd) to avoid consumer
     * NAT/ICE overhead. Null = default routing.
     */
    fun bindNetwork(network: android.net.Network?)
    fun register(registrar: String, impu: String, impi: String)
    fun unregister()
    /** Zero-copy PTT key-down/up floor trigger from the UI/helmet button. */
    fun pttKeyDown()
    fun pttKeyUp()
    /**
     * JNI hardware PTT key-down: invoked directly on the listener thread,
     * bypassing the dispatcher, calling native sendFloorRequest.
     */
    fun nativeSendFloorRequest()
    /** Pre-open the Oboe audio stream in standby: no warm-up at key-down. */
    fun preOpenOboeStandby()
    fun onFloorGranted(callback: (holderId: String) -> Unit)
    /**
     * TelephonyCallback signal/service events forwarded to native.
     * OFF_NETWORK is the switch-to-ProSe-PC5 point on a provisioned
     * device; consumer builds use LAN/off-network fallback instead.
     */
    fun onSignalStateChanged(state: SignalState, signalLevel: Int)
    fun switchToProSePc5()
    /**
     * Bind the ProSe PC5 direct-mode state machine to its L2 group /
     * multicast IPv6 config. Consumer builds pass the derived LAN
     * equivalent (ProSeDirect.configFor); provisioned ids only ever come
     * from an operator profile, never invented in-app.
     */
    fun bindProSeDirectMode(config: ProSeDirectConfig)
}
