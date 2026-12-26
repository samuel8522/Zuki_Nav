package com.th4rv4.zukinav.talk

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import java.net.DatagramPacket
import java.net.InetAddress
import java.net.MulticastSocket
import java.net.NetworkInterface

/**
 * Off-network group-call / emergency signaling transport — consumer LAN
 * equivalent of ProSe PC5 direct mode, clearly NOT carrier PC5.
 *
 * Real PC5 sidelink needs operator-provisioned L2 group IDs and device /
 * network support that consumer apps do not get. Sammy authorized own
 * deterministic test values instead: talk.html derives an L2 group id
 * (TT-L2-<hash>), a link-local multicast IPv6 (ff02::…) and an IPv4
 * multicast group (239.x.x.x) from the channel code hash, identical on
 * every rider phone with the same code. This transport binds floor,
 * emergency, hello, offer/answer/ICE and preset signaling to that group
 * over UDP multicast + broadcast, which works on the same Wi-Fi, a phone
 * hotspot, or a Wi-Fi Direct group once formed (see WifiDirectHelper).
 * Payloads are the unchanged encrypted Talk v2 envelope; receivers dedupe
 * by message id, so internet + LAN dual delivery is safe.
 */
class LanTalkTransport(
    private val context: Context,
    private val onPacket: (topicHash: String, payload: String) -> Unit,
) {
    @Volatile private var socket: MulticastSocket? = null
    @Volatile private var running = false
    private var thread: Thread? = null
    private var multicastLock: WifiManager.MulticastLock? = null
    @Volatile var topicHash: String = ""
        private set
    @Volatile var groupAddress: String = ""
        private set
    @Volatile var port: Int = DEFAULT_PORT
        private set
    val isRunning: Boolean get() = running

    /** Start listening/sending on the derived multicast group. Idempotent. */
    @Synchronized
    fun start(topicHash: String, multicastIpv4: String, port: Int = DEFAULT_PORT): Boolean {
        if (running && this.topicHash == topicHash && groupAddress == multicastIpv4) return true
        stop()
        return try {
            val group = InetAddress.getByName(multicastIpv4)
            val sock = MulticastSocket(port).apply {
                reuseAddress = true
                broadcast = true
                trafficClass = FrmcsTargets.TRAFFIC_CLASS_EF // DSCP EF attempt
                timeToLive = 1 // link-local only, like direct mode
            }
            bindToWifiNetwork(sock)
            joinGroupOnInterfaces(sock, group)
            val wifi = context.applicationContext
                .getSystemService(Context.WIFI_SERVICE) as? WifiManager
            multicastLock = wifi?.createMulticastLock("throttletrail-talk-lan")?.apply {
                setReferenceCounted(false)
                acquire()
            }
            socket = sock
            this.topicHash = topicHash
            groupAddress = multicastIpv4
            this.port = port
            running = true
            thread = Thread({ receiveLoop(sock) }, "tt-lan-talk").apply {
                isDaemon = true
                priority = Thread.MAX_PRIORITY - 1
                start()
            }
            true
        } catch (e: Exception) {
            running = false
            false
        }
    }

    @Synchronized
    fun stop() {
        running = false
        try { socket?.close() } catch (e: Exception) { /* already closed */ }
        socket = null
        thread = null
        try { multicastLock?.release() } catch (e: Exception) { /* not held */ }
        multicastLock = null
    }

    /** Send one encrypted envelope to the multicast group + broadcast. */
    fun send(topicHash: String, payload: String): Boolean {
        val sock = socket ?: return false
        if (!running || payload.length > MAX_PAYLOAD) return false
        val bytes = "$MAGIC $topicHash $payload".toByteArray(Charsets.UTF_8)
        var sent = false
        for (target in listOf(groupAddress, BROADCAST)) {
            try {
                sock.send(
                    DatagramPacket(bytes, bytes.size, InetAddress.getByName(target), port),
                )
                sent = true
            } catch (e: Exception) {
                // One path failing (e.g. no multicast route) must not kill
                // the other; broadcast usually still reaches the LAN.
            }
        }
        return sent
    }

    private fun receiveLoop(sock: MulticastSocket) {
        val buffer = ByteArray(65535)
        while (running) {
            try {
                val packet = DatagramPacket(buffer, buffer.size)
                sock.receive(packet)
                val text = String(packet.data, 0, packet.length, Charsets.UTF_8)
                val parts = text.split(" ", limit = 3)
                if (parts.size == 3 && parts[0] == MAGIC && parts[1] == topicHash) {
                    onPacket(parts[1], parts[2])
                }
            } catch (e: Exception) {
                if (!running) break
                // Transient receive error: keep listening for emergency.
            }
        }
    }

    /** Pin traffic to the Wi-Fi / Wi-Fi Direct network handle when present. */
    private fun bindToWifiNetwork(sock: MulticastSocket) {
        try {
            val cm = context.getSystemService(ConnectivityManager::class.java) ?: return
            val wifiNetwork = cm.allNetworks.firstOrNull { network ->
                cm.getNetworkCapabilities(network)
                    ?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
            }
            wifiNetwork?.bindSocket(sock)
        } catch (e: Exception) {
            // Default routing still works on most LANs.
        }
    }

    private fun joinGroupOnInterfaces(sock: MulticastSocket, group: InetAddress) {
        var joinedAny = false
        try {
            val interfaces = NetworkInterface.getNetworkInterfaces()
            while (interfaces.hasMoreElements()) {
                val iface = interfaces.nextElement()
                if (!iface.isUp || iface.isLoopback || !iface.supportsMulticast()) continue
                try {
                    sock.joinGroup(java.net.InetSocketAddress(group, port), iface)
                    joinedAny = true
                } catch (e: Exception) {
                    // Try the next interface (Wi-Fi vs Wi-Fi Direct vs hotspot).
                }
            }
        } catch (e: Exception) {
            // Fall through to the default join below.
        }
        if (!joinedAny) {
            @Suppress("DEPRECATION")
            sock.joinGroup(group)
        }
    }

    companion object {
        const val DEFAULT_PORT = 47821
        const val MAX_PAYLOAD = 30000
        private const val MAGIC = "TTLAN1"
        private const val BROADCAST = "255.255.255.255"
    }
}
