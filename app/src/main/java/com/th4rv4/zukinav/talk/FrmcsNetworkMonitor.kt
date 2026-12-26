package com.th4rv4.zukinav.talk

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Build
import android.telephony.TelephonyManager
import java.net.DatagramSocket

/**
 * Roadmap 2/3 consumer equivalents:
 *  - DSCP EF marking attempt on a pre-allocated UDP socket (roadmap 1
 *    pre-allocated media sockets + roadmap 2 priority socket). Android
 *    lets an app set the traffic class; whether the carrier honours EF /
 *    maps it to 5QI 69 is network policy and cannot be forced.
 *  - Network/signal monitoring (roadmap 3): ConnectivityManager for
 *    validated internet / Wi-Fi LAN / cellular, TelephonyManager signal
 *    level when the permission is already granted. On coverage loss Talk
 *    is told to fall back to LAN peer-to-peer + decentralized floor
 *    arbitration (see DecentralizedFloor). ProSe PC5 sidelink and the
 *    IMS PDN are not accessible to consumer apps, so they are not faked.
 */
class FrmcsNetworkMonitor(
    private val context: Context,
    private val onMode: (TalkNetworkMode) -> Unit,
) {
    private val cm = context.getSystemService(ConnectivityManager::class.java)
    private var callback: ConnectivityManager.NetworkCallback? = null
    private var telephonyCallback: Any? = null
    @Volatile var mode: TalkNetworkMode = TalkNetworkMode.OFFLINE
        private set
    @Volatile var signalState: SignalState = SignalState.ONLINE
        private set
    @Volatile private var lastSignalLevel: Int = -1
    @Volatile private var lastInService: Boolean = true

    /**
     * Bind a socket's ephemeral source port directly to the active Android
     * OS network handle (Network.bindSocket), so traffic leaves on the
     * intended interface (Wi-Fi LAN vs cellular) instead of relying on
     * default routing / NAT behaviour. Returns false if no network or the
     * platform refuses; never fakes a binding.
     */
    fun bindSocketToActiveNetwork(socket: DatagramSocket): Boolean {
        val network = cm?.activeNetwork ?: return false
        return try {
            network.bindSocket(socket)
            true
        } catch (e: Exception) {
            false
        }
    }

    /** Pre-allocated UDP socket, DSCP EF attempted, bound to active network. */
    fun preallocatePrioritySocket(): DatagramSocket? = try {
        DatagramSocket().apply {
            trafficClass = FrmcsTargets.TRAFFIC_CLASS_EF
            reuseAddress = true
            bindSocketToActiveNetwork(this)
        }
    } catch (e: Exception) {
        null
    }

    private fun signalLevel(): Int {
        if (context.checkSelfPermission(Manifest.permission.READ_PHONE_STATE) !=
            PackageManager.PERMISSION_GRANTED
        ) return -1
        return try {
            val tm = context.getSystemService(TelephonyManager::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) tm?.signalStrength?.level ?: -1
            else -1
        } catch (e: Exception) {
            -1
        }
    }

    private fun evaluate() {
        val caps = cm?.getNetworkCapabilities(cm.activeNetwork)
        val validated = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
        val wifi = caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true ||
            caps?.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) == true
        val cellular = caps?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true
        val level = if (lastSignalLevel >= 0) lastSignalLevel else signalLevel()
        signalState = SignalStateMachine.next(signalState, level, lastInService)
        // OFF_NETWORK = the ProSe PC5 switch point on a provisioned device;
        // here cellular is treated as gone so Talk falls back to LAN/offline.
        val cellularUsable = cellular && signalState != SignalState.OFF_NETWORK
        val next = NetworkFallback.decide(validated, wifi, cellularUsable, level)
        if (next != mode) {
            mode = next
            onMode(next)
        }
    }

    fun start() {
        if (callback != null) return
        evaluate()
        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) = evaluate()
            override fun onLost(network: Network) = evaluate()
            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) =
                evaluate()
        }
        callback = cb
        try {
            cm?.registerNetworkCallback(NetworkRequest.Builder().build(), cb)
        } catch (e: Exception) {
            // Monitoring is best-effort; Talk still works without it.
        }
        startTelephonyCallback()
    }

    private fun startTelephonyCallback() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        if (context.checkSelfPermission(Manifest.permission.READ_PHONE_STATE) !=
            PackageManager.PERMISSION_GRANTED
        ) return
        try {
            val tm = context.getSystemService(TelephonyManager::class.java) ?: return
            val cb = FrmcsTelephonyCallback { level, inService ->
                lastSignalLevel = level
                lastInService = inService
                evaluate()
            }
            telephonyCallback = cb
            tm.registerTelephonyCallback(context.mainExecutor, cb)
        } catch (e: Exception) {
            // Best-effort; connectivity monitoring still drives fallback.
        }
    }

    fun stop() {
        callback?.let { try { cm?.unregisterNetworkCallback(it) } catch (e: Exception) {} }
        callback = null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (telephonyCallback as? FrmcsTelephonyCallback)?.let { cb ->
                try {
                    context.getSystemService(TelephonyManager::class.java)
                        ?.unregisterTelephonyCallback(cb)
                } catch (e: Exception) {}
            }
        }
        telephonyCallback = null
    }
}
