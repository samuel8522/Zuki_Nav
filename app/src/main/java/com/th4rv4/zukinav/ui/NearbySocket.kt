package com.th4rv4.zukinav.ui

import java.net.MulticastSocket

/** Bind immediately; the port constructor enables address reuse before binding. */
object NearbySocket {
    @JvmStatic fun open(port: Int): MulticastSocket {
        require(port in 1..65535) { "Invalid local signaling port" }
        val socket = MulticastSocket(port)
        try {
            check(socket.isBound && socket.localPort == port) { "Local signaling socket did not bind" }
            socket.timeToLive = 1
            return socket
        } catch (e: Exception) {
            socket.close()
            throw e
        }
    }
}
