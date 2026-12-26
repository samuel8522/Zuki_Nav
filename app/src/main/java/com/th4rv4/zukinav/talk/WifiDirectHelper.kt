package com.th4rv4.zukinav.talk

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.wifi.p2p.WifiP2pConfig
import android.net.wifi.p2p.WifiP2pDevice
import android.net.wifi.p2p.WifiP2pManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import java.security.SecureRandom

/**
 * Wi-Fi Direct group formation for the off-network Talk equivalent.
 * Once a group exists it is an ordinary IP LAN, so LanTalkTransport
 * multicast/broadcast floor + emergency signaling and WebRTC host
 * candidates work with no internet and no cellular coverage. This is
 * the consumer stand-in for ProSe PC5 direct mode — labelled as such,
 * never claimed as PC5 sidelink.
 *
 * Android may show a system consent dialog for group creation /
 * connection; that is platform behaviour and cannot be bypassed.
 */
class WifiDirectHelper(
    private val context: Context,
    private val onStatus: (String) -> Unit,
    private val onGroupInfo: (networkName: String, passphrase: String) -> Unit = { _, _ -> },
) {
    private val manager = context.getSystemService(Context.WIFI_P2P_SERVICE) as? WifiP2pManager
    private var channel: WifiP2pManager.Channel? = null

    val isSupported: Boolean
        get() = manager != null &&
            context.packageManager.hasSystemFeature(PackageManager.FEATURE_WIFI_DIRECT)

    private fun ensureChannel(): WifiP2pManager.Channel? {
        if (channel == null) {
            channel = manager?.initialize(context, Looper.getMainLooper(), null)
        }
        return channel
    }

    /**
     * Android 13+ Wi-Fi Direct needs NEARBY_WIFI_DEVICES (declared with
     * neverForLocation, so no location needed). Note Samsung's Settings
     * "Nearby devices" toggle is the Bluetooth permission group — granting
     * that does NOT grant NEARBY_WIFI_DEVICES, which is why the app must
     * runtime-request it (MainActivity.requestWifiDirectPermission) instead
     * of sending the rider to Settings. Fine location, if already granted
     * for trips, also satisfies the platform p2p check, so accept either.
     * Below Android 13, fine location is the p2p permission.
     */
    fun hasPermission(): Boolean {
        val fineLocation = context.checkSelfPermission(
            Manifest.permission.ACCESS_FINE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED
        if (Build.VERSION.SDK_INT < 33) return fineLocation
        val nearbyWifi = context.checkSelfPermission(
            Manifest.permission.NEARBY_WIFI_DEVICES,
        ) == PackageManager.PERMISSION_GRANTED
        return nearbyWifi || fineLocation
    }

    /** Permission to runtime-request for Wi-Fi Direct on this Android version. */
    fun requiredPermission(): String =
        if (Build.VERSION.SDK_INT >= 33) Manifest.permission.NEARBY_WIFI_DEVICES
        else Manifest.permission.ACCESS_FINE_LOCATION

    // Persistent group credentials, generated once and stored on this phone.
    // A plain createGroup() lets Android invent a random SSID/passphrase that
    // the app never showed, so the joining phone asked for a password nobody
    // could see. With an explicit config we know both, and requestGroupInfo
    // reads back what the platform actually created.
    private val prefs = context.getSharedPreferences("wifi_direct", Context.MODE_PRIVATE)

    private fun storedCredentials(): Pair<String, String> {
        var ssid = prefs.getString("ssid", null)
        var pass = prefs.getString("passphrase", null)
        if (ssid.isNullOrBlank() || pass.isNullOrBlank()) {
            val rnd = SecureRandom()
            val alphabet = "ABCDEFGHJKMNPQRSTUVWXYZ23456789"
            fun token(n: Int) = (1..n).map { alphabet[rnd.nextInt(alphabet.length)] }.joinToString("")
            ssid = "DIRECT-TT-" + token(4)
            pass = "TT-" + token(8)
            prefs.edit().putString("ssid", ssid).putString("passphrase", pass).apply()
        }
        return ssid to pass
    }

    /** Read back the live group's SSID + passphrase and surface them. */
    fun showGroupInfo(retry: Boolean = true) {
        val ch = ensureChannel() ?: return
        try {
            manager?.requestGroupInfo(ch) { group ->
                if (group != null && !group.networkName.isNullOrBlank()) {
                    onGroupInfo(group.networkName, group.passphrase ?: "")
                } else if (retry) {
                    Handler(Looper.getMainLooper()).postDelayed({ showGroupInfo(false) }, 800)
                } else {
                    val (ssid, pass) = storedCredentials()
                    onGroupInfo(ssid, pass)
                    onStatus("Group info not read back yet — showing saved network $ssid")
                }
            }
        } catch (e: SecurityException) {
            onStatus("Wi-Fi Direct permission denied — LAN on same Wi-Fi still works.")
        }
    }

    /** Create a Wi-Fi Direct group; this phone becomes group owner. */
    private fun createGroupPlain() {
        val ch = ensureChannel() ?: return
        try {
            manager?.createGroup(ch, object : WifiP2pManager.ActionListener {
                override fun onSuccess() {
                    onStatus("Wi-Fi Direct group created — reading network name + password…")
                    showGroupInfo()
                }
                override fun onFailure(reason: Int) {
                    // Group may already exist; still surface its credentials.
                    showGroupInfo()
                    onStatus("Wi-Fi Direct group failed (reason $reason) — if a group already exists its name + password are shown above.")
                }
            })
        } catch (e: SecurityException) {
            onStatus("Wi-Fi Direct permission denied — LAN on same Wi-Fi still works.")
        }
    }

    fun createGroup() {
        val ch = ensureChannel()
        if (manager == null || ch == null) {
            onStatus("Wi-Fi Direct not supported on this phone — use same Wi-Fi / hotspot LAN.")
            return
        }
        if (!hasPermission()) {
            onStatus("Wi-Fi Direct permission not granted yet — tap again and allow Nearby Wi-Fi devices. LAN on same Wi-Fi still works.")
            return
        }
        val (ssid, pass) = storedCredentials()
        // Show credentials immediately, before Android confirms creation.
        onGroupInfo(ssid, pass)
        try {
            val config = WifiP2pConfig.Builder()
                .setNetworkName(ssid)
                .setPassphrase(pass)
                .enablePersistentMode(true)
                .build()
            manager.createGroup(ch, config, object : WifiP2pManager.ActionListener {
                override fun onSuccess() {
                    onStatus("Wi-Fi Direct group created: $ssid — password shown on Talk screen.")
                    showGroupInfo()
                }
                override fun onFailure(reason: Int) {
                    // Some OEMs reject custom config / group already exists:
                    // fall back to platform group, then read back its real
                    // SSID + passphrase so the rider can still join manually.
                    onStatus("Custom group rejected (reason $reason) — creating standard group…")
                    createGroupPlain()
                }
            })
        } catch (e: SecurityException) {
            onStatus("Wi-Fi Direct permission denied — LAN on same Wi-Fi still works.")
        } catch (e: IllegalArgumentException) {
            createGroupPlain()
        }
    }

    /** Discover nearby Wi-Fi Direct peers and connect to the first rider. */
    fun discoverAndConnect() {
        val ch = ensureChannel()
        if (manager == null || ch == null) {
            onStatus("Wi-Fi Direct not supported on this phone — use same Wi-Fi / hotspot LAN.")
            return
        }
        if (!hasPermission()) {
            onStatus("Wi-Fi Direct permission not granted yet — tap again and allow Nearby Wi-Fi devices.")
            return
        }
        try {
            manager.discoverPeers(ch, object : WifiP2pManager.ActionListener {
                override fun onSuccess() {
                    onStatus("Searching Wi-Fi Direct riders…")
                    manager.requestPeers(ch) { peers ->
                        val target: WifiP2pDevice? = peers.deviceList.firstOrNull()
                        if (target == null) {
                            onStatus("No Wi-Fi Direct rider found yet — one phone taps Create group, others retry.")
                        } else {
                            connect(target)
                        }
                    }
                }
                override fun onFailure(reason: Int) =
                    onStatus("Wi-Fi Direct discovery failed (reason $reason).")
            })
        } catch (e: SecurityException) {
            onStatus("Wi-Fi Direct permission denied — LAN on same Wi-Fi still works.")
        }
    }

    private fun connect(target: WifiP2pDevice) {
        val ch = ensureChannel() ?: return
        try {
            val config = WifiP2pConfig().apply { deviceAddress = target.deviceAddress }
            manager?.connect(ch, config, object : WifiP2pManager.ActionListener {
                override fun onSuccess() = onStatus(
                    "Wi-Fi Direct connecting to ${target.deviceName ?: "rider"} — " +
                        "accept on the other phone if asked.",
                )
                override fun onFailure(reason: Int) =
                    onStatus("Wi-Fi Direct connect failed (reason $reason).")
            })
        } catch (e: SecurityException) {
            onStatus("Wi-Fi Direct permission denied.")
        }
    }

    fun removeGroup() {
        val ch = ensureChannel() ?: return
        try {
            manager?.removeGroup(ch, object : WifiP2pManager.ActionListener {
                override fun onSuccess() = onStatus("Wi-Fi Direct group removed.")
                override fun onFailure(reason: Int) =
                    onStatus("Wi-Fi Direct group remove failed (reason $reason).")
            })
        } catch (e: SecurityException) {
            onStatus("Wi-Fi Direct permission denied.")
        }
    }
}
