package com.th4rv4.zukinav.ui

import android.Manifest
import android.content.pm.PackageManager
import android.net.wifi.WifiManager
import android.content.Context
import android.content.ClipData
import android.content.ClipboardManager
import android.webkit.JavascriptInterface
import org.json.JSONObject
import java.net.DatagramPacket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.MulticastSocket
import java.net.NetworkInterface
import java.util.Collections
import java.net.Inet4Address
import android.view.View
import android.view.KeyEvent
import android.os.SystemClock
import android.webkit.PermissionRequest
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient

/**
 * The independent communications test lives at a fixed secure origin, with no
 * JavaScript interface into the dash or private ride files. Media is granted
 * only to the bundled page and only after Android permission is granted.
 */
class TrailTalkScreen(host: MainActivity) : Screen(host) {
    @Volatile private var mediaPermissionPending = false
    private var pendingMediaRequest: PermissionRequest? = null
    private var pendingAndroidPermissions = emptyList<String>()
    private val mediaPrefs = host.getSharedPreferences("stormtrail_media", Context.MODE_PRIVATE)
    private var keepVoice=false
    private var hardwareKey = mediaPrefs.getInt("ptt_key", KeyEvent.KEYCODE_UNKNOWN)
    private var keyArmUntil = 0L
    private var keyDown = false
    private fun keyLabel(): String = if (hardwareKey == KeyEvent.KEYCODE_UNKNOWN) "No hardware button assigned" else "PTT: " + KeyEvent.keyCodeToString(hardwareKey).removePrefix("KEYCODE_").replace('_', ' ')
    private fun notifyKeyLabel(label: String = keyLabel()) { web.evaluateJavascript("window.TrailTalk?.hardwareLabel(" + JSONObject.quote(label) + ")", null) }
    private fun allowedHardware(code: Int): Boolean = code in setOf(KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_VOLUME_DOWN, KeyEvent.KEYCODE_HEADSETHOOK, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_MEDIA_PLAY, KeyEvent.KEYCODE_MEDIA_PAUSE, KeyEvent.KEYCODE_MEDIA_NEXT, KeyEvent.KEYCODE_MEDIA_PREVIOUS, KeyEvent.KEYCODE_DPAD_CENTER) || code in KeyEvent.KEYCODE_F1..KeyEvent.KEYCODE_F12 || code in KeyEvent.KEYCODE_BUTTON_1..KeyEvent.KEYCODE_BUTTON_16 || code in KeyEvent.KEYCODE_BUTTON_A..KeyEvent.KEYCODE_BUTTON_MODE
    fun handleHardwareKey(event: KeyEvent): Boolean {
        val code = event.keyCode
        if (keyArmUntil > SystemClock.uptimeMillis() && event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0 && allowedHardware(code)) {
            releaseHardwareKey(); hardwareKey = code; keyArmUntil = 0L
            mediaPrefs.edit().putInt("ptt_key", code).apply(); notifyKeyLabel(); return true
        }
        if (code != hardwareKey || !allowedHardware(code)) return false
        if (event.action == KeyEvent.ACTION_DOWN && !keyDown && event.repeatCount == 0) { keyDown=true; web.evaluateJavascript("window.TrailTalk?.hardwarePress()", null) }
        if (event.action == KeyEvent.ACTION_UP) releaseHardwareKey()
        return event.action == KeyEvent.ACTION_DOWN || event.action == KeyEvent.ACTION_UP
    }
    fun releaseHardwareKey() { if (keyDown) { keyDown=false; web.evaluateJavascript("window.TrailTalk?.hardwareRelease()", null) } }
    private val origin = "https://talk.throttletrail.invalid"
    private val group = InetAddress.getByName("239.192.48.21")
    private val port = 47821
    private val groupVault = TalkGroupVault(host.applicationContext)
    @Volatile private var relay: MulticastSocket? = null
    private var multicastLock: WifiManager.MulticastLock? = null
    @Volatile private var joinedInterfaces = emptyList<NetworkInterface>()
    private val web = WebView(host).apply {
        setBackgroundColor(0xff101218.toInt())
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = false
        settings.allowFileAccess = false
        settings.allowContentAccess = false
        settings.mediaPlaybackRequiresUserGesture = false
        webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
                request.url.toString() != "$origin/index.html"
            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
                if (request.url.scheme != "https" || request.url.host != "talk.throttletrail.invalid") return null
                return when (request.url.path) {
                    "/index.html" -> WebResourceResponse("text/html", "UTF-8", host.assets.open("trail-talk.html"))
                    "/talk.js" -> WebResourceResponse("application/javascript", "UTF-8", host.assets.open("trail-talk.js"))
                    else -> WebResourceResponse("text/plain", "UTF-8", "Not found".byteInputStream())
                }
            }
        }
        webChromeClient = object : WebChromeClient() {
            override fun onPermissionRequest(request: PermissionRequest) {
                host.runOnUiThread {
                    val requestedOrigin = request.origin
                    if (requestedOrigin.scheme != "https" || requestedOrigin.host != "talk.throttletrail.invalid") {
                        request.deny(); return@runOnUiThread
                    }
                    val permissions = request.resources.mapNotNull {
                        when (it) {
                            PermissionRequest.RESOURCE_AUDIO_CAPTURE -> Manifest.permission.RECORD_AUDIO
                            PermissionRequest.RESOURCE_VIDEO_CAPTURE -> Manifest.permission.CAMERA
                            else -> null
                        }
                    }
                    if (permissions.size != request.resources.size) { request.deny(); return@runOnUiThread }
                    val missing = permissions.filter { host.checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
                    if (missing.isNotEmpty()) {
                        if (pendingMediaRequest != null) { request.deny(); return@runOnUiThread }
                        pendingMediaRequest = request
                        pendingAndroidPermissions = permissions
                        mediaPermissionPending = true
                        host.requestPermissions(missing.distinct().toTypedArray(), 113)
                    } else request.grant(request.resources)
                }
            }
            override fun onPermissionRequestCanceled(request: PermissionRequest) {
                if (pendingMediaRequest == request) { pendingMediaRequest = null; pendingAndroidPermissions = emptyList(); mediaPermissionPending = false }
            }
        }
        addJavascriptInterface(LanBridge(), "TrailLan")
        loadUrl("$origin/index.html")
    }
    override val view: View = web
    fun finishMediaPermission() {
        val request = pendingMediaRequest ?: return
        pendingMediaRequest = null
        val granted = pendingAndroidPermissions.all { host.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }
        pendingAndroidPermissions = emptyList()
        mediaPermissionPending = false
        try { if (granted) request.grant(request.resources) else request.deny() } catch (_:Exception) {}
    }

    private inner class LanBridge {
        @JavascriptInterface fun loadDirectorySession(): String = groupVault.loadSession()
        @JavascriptInterface fun saveDirectorySession(raw:String): Boolean = groupVault.saveSession(raw)
        @JavascriptInterface fun getTalkTheme(): String = mediaPrefs.getString("talkTheme","system") ?: "system"
        @JavascriptInterface fun setTalkTheme(theme:String) { if(theme in listOf("system","light","dark"))mediaPrefs.edit().putString("talkTheme",theme).apply() }
        @JavascriptInterface fun voiceForeground(enable:Boolean) {
            host.runOnUiThread {
                if(enable) {
                    if(!host.hasWindowFocus() || host.checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED)return@runOnUiThread
                    try {
                        RiderVoiceService.endSession={host.runOnUiThread{keepVoice=false;RiderVoiceService.pttHook=null;web.evaluateJavascript("window.TrailTalk?.leave()",null)}}
                        host.startForegroundService(android.content.Intent(host,RiderVoiceService::class.java))
                        keepVoice=true
                        RiderVoiceService.pttHook={down->host.runOnUiThread{if(down)web.evaluateJavascript("window.TrailTalk?.hardwarePress()",null)else releaseHardwareKey()}}
                    }catch(_:Exception){keepVoice=false}
                }else{
                    keepVoice=false;RiderVoiceService.pttHook=null;RiderVoiceService.endSession=null
                    host.stopService(android.content.Intent(host,RiderVoiceService::class.java))
                }
            }
        }
        @JavascriptInterface fun getHardwareKeyLabel(): String = keyLabel()
        @JavascriptInterface fun armHardwareKey() { host.runOnUiThread { keyArmUntil=SystemClock.uptimeMillis()+12000; notifyKeyLabel("Press a volume or supported accessory button…"); web.postDelayed({ if (keyArmUntil != 0L && SystemClock.uptimeMillis() >= keyArmUntil) { keyArmUntil=0L; notifyKeyLabel() } }, 12100) } }
        @JavascriptInterface fun clearHardwareKey() { host.runOnUiThread { releaseHardwareKey(); keyArmUntil=0L; hardwareKey=KeyEvent.KEYCODE_UNKNOWN; mediaPrefs.edit().remove("ptt_key").apply(); notifyKeyLabel() } }
        @JavascriptInterface fun start(): String = startLan()
        @JavascriptInterface fun stop() = stopLan()
        @JavascriptInterface fun getAutoMedia(): String = JSONObject().put("mic",mediaPrefs.getBoolean("mic",true)).put("camera",mediaPrefs.getBoolean("camera",false)).toString()
        @JavascriptInterface fun setAutoMedia(mic:Boolean,camera:Boolean) { mediaPrefs.edit().putBoolean("mic",mic).putBoolean("camera",camera).apply() }
        @JavascriptInterface fun cameraAllowed(): Boolean = (com.th4rv4.zukinav.service.DashService.liveBike?.speedKmh ?: 0) == 0
        @JavascriptInterface fun loadGroups(): String = groupVault.load()
        @JavascriptInterface fun saveGroups(raw: String): Boolean = groupVault.save(raw)
        @JavascriptInterface fun copyCode(value: String) {
            if (value.length !in 4..64 || !value.matches(Regex("[A-Za-z0-9_-]+"))) return
            host.runOnUiThread {
                val clipboard = host.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                val clip = ClipData.newPlainText("StormTrail channel", value)
                if (android.os.Build.VERSION.SDK_INT >= 33) {
                    clip.description.extras = android.os.PersistableBundle().apply {
                        putBoolean(android.content.ClipDescription.EXTRA_IS_SENSITIVE, true)
                    }
                }
                clipboard.setPrimaryClip(clip)
                host.toast("Channel copied")
            }
        }
        @JavascriptInterface fun locationFix(): String {
            if (host.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) return ""
            val lm = host.getSystemService(Context.LOCATION_SERVICE) as android.location.LocationManager
            var best: android.location.Location? = null
            for (provider in listOf(android.location.LocationManager.GPS_PROVIDER, android.location.LocationManager.NETWORK_PROVIDER, android.location.LocationManager.PASSIVE_PROVIDER)) {
                try { val l = lm.getLastKnownLocation(provider) ?: continue
                    if (best == null || l.time > best!!.time) best = l
                } catch (_: Exception) { }
            }
            val l = best ?: return ""
            val o = JSONObject().put("lat", l.latitude).put("lon", l.longitude).put("ts", l.time)
            if (l.hasAccuracy()) o.put("acc", l.accuracy.toDouble())
            if (l.hasSpeed()) o.put("spd", l.speed.toDouble())
            if (l.hasBearing()) o.put("hdg", l.bearing.toDouble())
            return o.toString()
        }

        @JavascriptInterface fun openMap(lat: Double, lon: Double) {
            host.runOnUiThread {
                try { host.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("geo:$lat,$lon?q=$lat,$lon")).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Exception) { }
            }
        }

        @JavascriptInterface fun saveVoiceClip(name: String, base64: String): Boolean = VoiceHistory.save(host.applicationContext, name, base64)

        @JavascriptInterface fun voiceClips(): String = VoiceHistory.list(host.applicationContext)

        @JavascriptInterface fun voiceClipData(id: String): String = VoiceHistory.data(host.applicationContext, id)

        @JavascriptInterface fun deleteVoiceClip(id: String): Boolean = VoiceHistory.delete(host.applicationContext, id)

        @JavascriptInterface fun send(raw: String) {
            // JS only supplies encrypted signaling envelopes from the bundled page.
            val packet = raw.toByteArray(Charsets.UTF_8)
            if (packet.size > 11000 || packet.isEmpty()) return
            val socket = relay ?: return
            Thread {
                for (net in joinedInterfaces) try {
                    synchronized(socket) {
                        socket.networkInterface = net
                        socket.send(DatagramPacket(packet, packet.size, group, port))
                    }
                } catch (_: Exception) { }
            }.start()
        }
    }

    @Synchronized private fun startLan(): String {
        if (relay != null) return "ok"
        var stage = "acquire Wi-Fi multicast lock"
        try {
            val wifi = host.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
            multicastLock = wifi.createMulticastLock("StormTrail-local").apply { setReferenceCounted(false); acquire() }
            stage = "find local Wi-Fi"
            val interfaces = Collections.list(NetworkInterface.getNetworkInterfaces())
                .filter { it.isUp && !it.isLoopback && it.supportsMulticast() &&
                    (it.name.startsWith("wlan") || it.name.startsWith("swlan") ||
                     it.name.startsWith("p2p") || it.name.startsWith("ap") || it.name.startsWith("softap")) &&
                    Collections.list(it.inetAddresses).any { addr -> addr is Inet4Address } }
            if (interfaces.isEmpty()) { stopLan(); return "No active local Wi-Fi. Connect both phones to the same hotspot or Wi-Fi Direct group first." }
            stage = "bind UDP port $port"
            // Bind at construction; Android's unbound MulticastSocket can expose
            // local port -1 when socket options are set before bind.
            val socket = NearbySocket.open(port)
            relay = socket
            stage = "join multicast group"
            var joinError: String? = null
            joinedInterfaces = interfaces.filter { net ->
                try { socket.joinGroup(InetSocketAddress(group, port), net); true }
                catch (e: Exception) { joinError = e.message; false }
            }
            if (joinedInterfaces.isEmpty()) {
                stopLan()
                return "Cannot join local Wi-Fi multicast: " + (joinError ?: "check your local network")
            }
            Thread {
                val buf = ByteArray(12000)
                while (relay === socket && !socket.isClosed) {
                    try {
                        val dg = DatagramPacket(buf, buf.size)
                        socket.receive(dg)
                        val raw = String(dg.data, dg.offset, dg.length, Charsets.UTF_8)
                        host.runOnUiThread { if (relay === socket) web.evaluateJavascript("window.TrailTalk?.receive(" + JSONObject.quote(raw) + ")", null) }
                    } catch (_: Exception) { break }
                }
            }.apply { isDaemon = true; start() }
            return "ok"
        } catch (e: Exception) { stopLan(); return "Nearby failed ($stage): " + (e.message ?: "check Wi-Fi") }
    }

    @Synchronized private fun stopLan() {
        relay?.close(); relay = null
        joinedInterfaces = emptyList()
        try { multicastLock?.release() } catch (_: Exception) { }
        multicastLock = null
    }
    // Foreground-only test: switching away releases media and the channel.
    // The dash foreground service remains independent and is not stopped.
    override fun onHide() {
        releaseHardwareKey(); keyArmUntil=0L
        if (mediaPermissionPending) return
        if(keepVoice && RiderVoiceService.active){web.evaluateJavascript("window.TrailTalk?.background()",null);return}
        stopLan(); web.evaluateJavascript("window.TrailTalk?.suspend()", null); web.onPause()
    }
    override fun onShow() { web.onResume(); web.evaluateJavascript("window.TrailTalk?.resume()", null) }
    fun dispose() { keepVoice=false;RiderVoiceService.pttHook=null;RiderVoiceService.endSession=null;host.stopService(android.content.Intent(host,RiderVoiceService::class.java));try { pendingMediaRequest?.deny() } catch (_:Exception) {}; pendingMediaRequest=null; stopLan(); web.evaluateJavascript("window.TrailTalk?.leave()", null); web.removeJavascriptInterface("TrailLan"); web.destroy() }
}
