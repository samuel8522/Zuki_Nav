package com.th4rv4.zukinav.ui

import android.Manifest
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.view.KeyEvent
import android.view.View
import android.webkit.JavascriptInterface
import android.webkit.PermissionRequest
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.widget.LinearLayout
import com.th4rv4.zukinav.R
import com.th4rv4.zukinav.service.DashService
import com.th4rv4.zukinav.talk.CodecConfig
import com.th4rv4.zukinav.talk.FrmcsNetworkMonitor
import com.th4rv4.zukinav.talk.LanTalkTransport
import com.th4rv4.zukinav.talk.Pc5Capability
import com.th4rv4.zukinav.talk.WifiDirectHelper
import com.th4rv4.zukinav.talk.PttDirectPath
import com.th4rv4.zukinav.talk.RideAssistant
import com.th4rv4.zukinav.talk.RideSnapshot
import com.th4rv4.zukinav.talk.TalkCodes
import com.th4rv4.zukinav.talk.TalkNetworkMode
import com.th4rv4.zukinav.talk.VoiceCommand
import com.th4rv4.zukinav.talk.VoiceParser
import org.json.JSONObject
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Routes call/talk audio to a Bluetooth helmet headset when one is connected
 * (communication device / SCO), else speaker. Bluetooth here is the headset
 * link only — the Talk channel itself travels over Wi-Fi / mobile internet.
 */
object AudioRoute {
    private var previousMode: Int? = null
    private val owners = mutableSetOf<String>()

    fun start(ctx: Context, owner: String = "talk"): String {
        owners += owner
        val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        if (previousMode == null) previousMode = am.mode
        return try {
            am.mode = AudioManager.MODE_IN_COMMUNICATION
            if (Build.VERSION.SDK_INT >= 31) {
                val sco = am.availableCommunicationDevices.firstOrNull {
                    it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO
                }
                if (sco != null && am.setCommunicationDevice(sco)) {
                    return "Helmet Bluetooth: ${sco.productName ?: "headset"}"
                }
                val speaker = am.availableCommunicationDevices.firstOrNull {
                    it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
                }
                if (speaker != null) am.setCommunicationDevice(speaker)
                "Phone speaker (no helmet Bluetooth connected)"
            } else {
                @Suppress("DEPRECATION")
                if (am.isBluetoothScoAvailableOffCall) {
                    am.startBluetoothSco()
                    @Suppress("DEPRECATION") am.isBluetoothScoOn = true
                    "Helmet Bluetooth (SCO)"
                } else {
                    @Suppress("DEPRECATION") am.isSpeakerphoneOn = true
                    "Phone speaker (no helmet Bluetooth connected)"
                }
            }
        } catch (e: Exception) {
            "Phone speaker (audio routing unavailable: ${e.message})"
        }
    }

    fun stop(ctx: Context, owner: String = "talk") {
        owners -= owner
        if (owners.isNotEmpty()) return // another live screen still needs the route
        val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        try {
            if (Build.VERSION.SDK_INT >= 31) am.clearCommunicationDevice()
            else {
                @Suppress("DEPRECATION") am.stopBluetoothSco()
                @Suppress("DEPRECATION") am.isBluetoothScoOn = false
                @Suppress("DEPRECATION") am.isSpeakerphoneOn = false
            }
            previousMode?.let { am.mode = it }
        } catch (e: Exception) { /* already restored */ }
        previousMode = null
    }
}

/** Snapshot of the rider's real data for the on-device assistant / voice answers. */
fun rideSnapshot(host: MainActivity): RideSnapshot {
    val fuel = com.th4rv4.zukinav.fuel.FuelStore.state(host)
    val mileage = com.th4rv4.zukinav.fuel.FuelStore.mileage(host)
    val odo = DashService.liveBike?.odoKm ?: host.prefs.lastBike?.odoKm ?: fuel.lastOdoKm
    val range = odo?.let { com.th4rv4.zukinav.fuel.FuelStore.range(host, it) }
    val trips = com.th4rv4.zukinav.trips.TripStore.all(host)
    val last = trips.maxByOrNull { it.start }
    val maint = com.th4rv4.zukinav.maint.MaintStore.state(host)
    val now = System.currentTimeMillis()
    val serviceLines = maint.reminders.filter { it.enabled && it.active }.map { r ->
        val st = com.th4rv4.zukinav.maint.MaintBook.status(r, odo ?: maint.odoKm, now, host.prefs.maintEarlyKm)
        "${r.name}: ${com.th4rv4.zukinav.maint.MaintBook.chip(r, st)}"
    }
    val expenses = TTStore.list(host, "expenses")
        .sumOf { it.substringAfterLast("₹").toDoubleOrNull() ?: 0.0 }
    return RideSnapshot(
        odoKm = odo,
        rangeKm = range?.km,
        rangeIsEstimate = range?.estimate ?: true,
        fuelBars = DashService.liveBike?.fuelBars ?: fuel.gaugeBars,
        mileageAvg = mileage.average,
        mileageLast = mileage.last,
        costPerKm = mileage.costPerKm,
        tripCount = trips.size,
        totalKm = trips.sumOf { it.distanceKm },
        lastTripKm = last?.distanceKm,
        lastTripLabel = last?.let { com.th4rv4.zukinav.trips.TripFormat.title(it) },
        topSpeedKmh = trips.maxOfOrNull { it.topSpeedKmh },
        serviceLines = serviceLines,
        expenseTotalRupees = expenses.takeIf { it > 0 },
        refillCount = fuel.refills.size,
    )
}

fun copyToClipboard(host: MainActivity, label: String, text: String) {
    val cm = host.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText(label, text))
    host.toast("Copied")
}

/** Single live engine: Talk and Group never hold the mic at the same time. */
object LiveEngine {
    var active: LiveWeb? = null
        private set
    fun claim(web: LiveWeb) {
        if (active !== web) active?.leave()
        active = web
    }
    fun release(web: LiveWeb) { if (active === web) active = null }
}

/** The live Talk/Group web engine (assets/talk.html) in a secure-context WebView. */
class LiveWeb(
    private val host: MainActivity,
    private val mode: String,
    private val initialCode: String,
    private val role: String,
    private val onJoined: (String) -> Unit,
    private val onGroup: (String, String, String) -> Unit = { _, _, _ -> },
) {
    val webView: WebView = WebView(host).apply {
        // Hold-to-talk must not scroll the page underneath.
        setOnTouchListener { v, _ ->
            v.parent?.requestDisallowInterceptTouchEvent(true)
            false
        }
    }
    private var loaded = false
    var joinedCode: String = ""
        private set
    var kpiText: String = ""
        private set
    /** Visible PTT state: idle/talking/queued/busy/muted (any tab). */
    var pttState: String = "idle"
        private set
    // Roadmap 3 equivalent: network/signal monitor -> Talk fallback mode.
    private val networkMonitor = FrmcsNetworkMonitor(host) { mode ->
        val hint = when (mode) {
            TalkNetworkMode.ONLINE -> "online"
            TalkNetworkMode.LAN_ONLY -> "lan"
            TalkNetworkMode.OFFLINE -> "offline"
        }
        host.runOnUiThread {
            if (loaded) webView.evaluateJavascript(
                "window.TTTalk && TTTalk.networkHint(${JSONObject.quote(hint)})", null,
            )
        }
    }

    // Off-network LAN/Wi-Fi Direct signaling (ProSe PC5 test equivalent):
    // same encrypted envelope over UDP multicast/broadcast, deduped in JS.
    private val lanTransport = LanTalkTransport(host) { topicHash, payload ->
        host.runOnUiThread {
            if (loaded) webView.evaluateJavascript(
                "window.TTTalk && TTTalk.lanReceive(" +
                    JSONObject.quote(topicHash) + "," + JSONObject.quote(payload) + ")",
                null,
            )
        }
    }
    var onWifiGroup: ((String, String) -> Unit)? = null
    val wifiDirect = WifiDirectHelper(
        host,
        onStatus = { status -> host.runOnUiThread { host.toast(status) } },
        onGroupInfo = { ssid, pass ->
            host.runOnUiThread { onWifiGroup?.invoke(ssid, pass) }
        },
    )

    inner class Bridge {
        @JavascriptInterface fun share(text: String) =
            host.runOnUiThread { host.shareText("ThrottleTrail", text) }
        @JavascriptInterface fun copy(text: String) =
            host.runOnUiThread { copyToClipboard(host, "ThrottleTrail code", text) }
        @JavascriptInterface fun onJoined(code: String, name: String, role: String) =
            host.runOnUiThread { joinedCode = code; LiveEngine.claim(this@LiveWeb); this@LiveWeb.onJoined(code) }
        @JavascriptInterface fun onLeave() =
            host.runOnUiThread { joinedCode = ""; LiveEngine.release(this@LiveWeb); AudioRoute.stop(host, mode) }
        @JavascriptInterface fun onGroup(kind: String, text: String, name: String) =
            host.runOnUiThread { this@LiveWeb.onGroup(kind, text, name) }
        /** Incoming preset/emergency: native banner on any tab + TTS. */
        @JavascriptInterface fun onPreset(sender: String, text: String, emergency: Boolean) =
            host.runOnUiThread { host.onIncomingPreset(sender, text, emergency) }
        /** FRMCS KPI line from Talk (setup/floor ms vs 1000/150 targets). */
        @JavascriptInterface fun onKpi(text: String) =
            host.runOnUiThread { kpiText = text; TTStore.put(host, "talk_kpi", text) }
        /** LAN off-network transport bound to derived L2 group/multicast. */
        @JavascriptInterface fun lanStart(topicHash: String, group: String, port: Int): Boolean =
            lanTransport.start(topicHash, group, port)
        @JavascriptInterface fun lanSend(topicHash: String, payload: String): Boolean =
            lanTransport.send(topicHash, payload)
        @JavascriptInterface fun lanStop() = lanTransport.stop()
        /** PTT state -> floating button text/colour on every tab. */
        @JavascriptInterface fun onPttState(state: String) =
            host.runOnUiThread { pttState = state; host.onPttState(state) }
    }

    fun loadIfReady() {
        if (loaded) return
        if (host.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            host.askMicPermission()
            return
        }
        loaded = true
        // Pre-warm: priority socket (DSCP EF attempt, bound to the active
        // network handle) + network fallback monitoring.
        networkMonitor.preallocatePrioritySocket()?.close()
        networkMonitor.start()
        val html = host.assets.open("talk.html").bufferedReader().use { it.readText() }
        val config = JSONObject()
            .put("mode", mode)
            .put("code", initialCode)
            .put("name", TTStore.get(host, "rider_name", "Sammy"))
            .put("role", role)
            .put("autoJoin", initialCode.isNotBlank())
            .toString()
        val page = html.replace("/*__TT_CONFIG__*/ null", config)
        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            mediaPlaybackRequiresUserGesture = false
            cacheMode = WebSettings.LOAD_NO_CACHE
        }
        webView.webChromeClient = object : WebChromeClient() {
            override fun onPermissionRequest(request: PermissionRequest) {
                val micOk = host.checkSelfPermission(Manifest.permission.RECORD_AUDIO) ==
                    PackageManager.PERMISSION_GRANTED
                val wanted = request.resources.filter {
                    it == PermissionRequest.RESOURCE_AUDIO_CAPTURE ||
                        it == PermissionRequest.RESOURCE_VIDEO_CAPTURE
                }.toTypedArray()
                if (micOk && wanted.isNotEmpty()) request.grant(wanted) else request.deny()
            }
        }
        webView.addJavascriptInterface(Bridge(), "AndroidTalk")
        // https base URL gives crypto.subtle + getUserMedia a secure context.
        webView.loadDataWithBaseURL("https://throttletrail.local/", page, "text/html", "UTF-8", null)
    }

    /** Deep link / helmet voice changed the stored code while screen was cached. */
    fun joinIfDifferent(code: String) {
        val c = TalkCodes.normalize(code)
        if (loaded && TalkCodes.isValid(c) && c != joinedCode) join(c)
    }

    fun leave() {
        if (loaded) webView.evaluateJavascript("window.TTTalk && TTTalk.leave()", null)
    }
    /**
     * Floating PTT (any tab): direct listener-thread path, bypassing the
     * general dispatcher; only the WebView call hops to the UI thread.
     */
    fun externalPtt(down: Boolean) {
        if (!loaded) return
        val action = {
            host.runOnUiThread {
                webView.evaluateJavascript(
                    "window.TTTalk && TTTalk.externalPtt($down)", null,
                )
            }
        }
        if (down) PttDirectPath.hardwareKeyDown(action) else PttDirectPath.hardwareKeyUp(action)
    }
    fun preset(text: String, emergency: Boolean = false) {
        if (loaded) webView.evaluateJavascript(
            "window.TTTalk && TTTalk.preset(${JSONObject.quote(text)}, $emergency)", null)
    }
    /** Talk opened / app foreground: prewarm signaling + mic standby. */
    fun prewarm() {
        loadIfReady()
        if (loaded) webView.evaluateJavascript(
            "window.TTTalk && TTTalk.prewarm()", null)
    }

    fun join(code: String) {
        val c = TalkCodes.normalize(code)
        if (loaded) webView.evaluateJavascript(
            "window.TTTalk && TTTalk.join(${JSONObject.quote(c)})", null,
        )
    }
}

private fun webLayout(host: MainActivity, web: LiveWeb, heightDp: Int): LinearLayout =
    LinearLayout(host).apply {
        orientation = LinearLayout.VERTICAL
        addView(
            web.webView,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, host.ui.dp(heightDp)),
        )
    }

/** LIVE Talk: WebRTC mesh voice, MQTT signaling, same code as ThrottleTrail Space. */
class TalkScreen(host: MainActivity) : Screen(host) {
    private val routeText = host.ui.text("Audio route: —", 13f, Palette.MUTED)
    // Codec/KPI/network state also native-visible above the WebView;
    // Talk page shows the live KPI + negotiated codec lines.
    private val codecText = host.ui.text(
        CodecConfig.summaryLine("online") +
            " · KPI setup/floor in Talk below · floating PTT on every tab",
        13f, Palette.MUTED,
    )
    private val codeText = host.ui.text("", 15f, Palette.TEXT, Ui.Weight.BOLD)
    private val offnetText = host.ui.text(
        "Off-network: LAN / Wi-Fi Direct group floor + emergency " +
            "(derived test L2 group + multicast in Talk below). " +
            "Consumer equivalent — not carrier ProSe PC5.",
        13f, Palette.MUTED,
    )
    private var wifiSsid = ""
    private var wifiPass = ""
    private val wifiCredText = host.ui.text(
        "Wi-Fi Direct: tap Wi-Fi Direct group — network name + password will show here.",
        15f, Palette.TEXT, Ui.Weight.BOLD,
    )
    private val web = LiveWeb(
        host, mode = "talk",
        initialCode = TalkCodes.normalize(TTStore.get(host, "talk_code")),
        role = "rider",
        onJoined = { code ->
            TTStore.put(host, "talk_code", code)
            codeText.text = "Channel $code · ${TalkCodes.deepLink(code)}"
            routeText.text = "Audio route: " + AudioRoute.start(host, "talk")
        },
    )
    override val view: View = build()

    private fun build(): View {
        web.onWifiGroup = { ssid, pass ->
            wifiSsid = ssid; wifiPass = pass
            wifiCredText.text =
                "Wi-Fi Direct group\nNetwork: $ssid\nPassword: $pass\n" +
                    "Other phone: tap Join Wi-Fi Direct in this app (no password), " +
                    "or join this network in Wi-Fi Settings using the password."
        }
        var name = TTStore.get(host, "rider_name", "Sammy")
        return host.page(
            host.ui.title("Live Talk"),
            host.ui.text(
                "Live voice over Wi-Fi / mobile internet. Same code in the app or " +
                    "ThrottleTrail Space = same channel. Bluetooth connects your helmet " +
                    "headset; it is not a phone-to-phone mesh.",
                13f, Palette.MUTED,
            ),
            host.ui.card(
                codeText, routeText, codecText,
                host.ui.input(name, "Your name") { name = it; TTStore.put(host, "rider_name", it) },
                host.ui.hstack(10,
                    host.ui.button("New channel", Ui.Btn.PRIMARY, 50) {
                        val c = TalkCodes.generate()
                        TTStore.put(host, "talk_code", c)
                        web.join(c)
                        host.shareText("ThrottleTrail Talk", TalkCodes.inviteText(c, group = false))
                    },
                    host.ui.button("Helmet voice", Ui.Btn.SECONDARY, 50) { host.showHelmet() },
                    weighted = true,
                ),
            ),
            host.ui.card(
                offnetText,
                host.ui.hstack(10,
                    host.ui.button("Wi-Fi Direct group", Ui.Btn.SECONDARY, 50) {
                        host.requestWifiDirectPermission { granted ->
                            if (granted) web.wifiDirect.createGroup()
                            else host.toast("Allow Nearby Wi-Fi devices to create the group")
                        }
                    },
                    host.ui.button("Join Wi-Fi Direct", Ui.Btn.SECONDARY, 50) {
                        host.requestWifiDirectPermission { granted ->
                            if (granted) web.wifiDirect.discoverAndConnect()
                            else host.toast("Allow Nearby Wi-Fi devices to join")
                        }
                    },
                    host.ui.button("PC5 check", Ui.Btn.SECONDARY, 50) {
                        offnetText.text = Pc5Capability.check(host).summary()
                    },
                    weighted = true,
                ),
                wifiCredText,
                host.ui.hstack(10,
                    host.ui.button("Copy password", Ui.Btn.SECONDARY, 50) {
                        if (wifiPass.isBlank()) host.toast("Tap Wi-Fi Direct group first")
                        else copyToClipboard(host, "Wi-Fi Direct password", wifiPass)
                    },
                    host.ui.button("Share Wi-Fi details", Ui.Btn.SECONDARY, 50) {
                        if (wifiSsid.isBlank()) host.toast("Tap Wi-Fi Direct group first")
                        else host.shareText(
                            "ThrottleTrail Wi-Fi Direct",
                            "Join my ThrottleTrail Wi-Fi Direct group\n" +
                                "Network: $wifiSsid\nPassword: $wifiPass",
                        )
                    },
                    weighted = true,
                ),
            ),
            webLayout(host, web, 760),
        )
    }

    override fun onShow() {
        web.prewarm()
        web.joinIfDifferent(TTStore.get(host, "talk_code"))
        routeText.text = "Audio route: " + AudioRoute.start(host, "talk")
        val c = TalkCodes.normalize(TTStore.get(host, "talk_code"))
        if (c.isNotBlank()) codeText.text = "Channel $c · ${TalkCodes.deepLink(c)}"
    }
    // Deliberately no onHide teardown: Talk keeps running when switching tabs.
}

/** Group ride: real invite (share sheet + deep link + code), live roster/stops/hazards. */
class GroupScreen(host: MainActivity) : Screen(host) {
    private var role = TTStore.get(host, "group_role", "rider")
    private val codeText = host.ui.text("", 34f, Palette.TEXT, Ui.Weight.BOLD)
    private val routeText = host.ui.text("Audio route: —", 13f, Palette.MUTED)
    private val web = LiveWeb(
        host, mode = "group",
        initialCode = TalkCodes.normalize(TTStore.get(host, "group_code")),
        role = role,
        onJoined = { code ->
            TTStore.put(host, "group_code", code)
            codeText.text = code
            routeText.text = "Audio route: " + AudioRoute.start(host, "group")
        },
        onGroup = { kind, text, name ->
            if (text.isNotBlank()) {
                val key = if (kind == "hazard") "group_hazards" else "group_stops"
                val list = TTStore.list(host, key)
                val entry = "$text · $name"
                if (entry !in list) { list += entry; TTStore.putList(host, key, list) }
            }
        },
    )
    override val view: View = build()

    private fun currentCode(): String {
        var c = TalkCodes.normalize(TTStore.get(host, "group_code"))
        if (!TalkCodes.isValid(c)) {
            c = TalkCodes.generate()
            TTStore.put(host, "group_code", c)
        }
        return c
    }

    private fun build(): View {
        val code = currentCode()
        codeText.text = code
        var joinInput = ""
        val stops = TTStore.list(host, "group_stops")
        val hazards = TTStore.list(host, "group_hazards")
        return host.page(
            host.ui.title("Group Ride"),
            host.ui.card(
                host.ui.sectionLabel("GROUP CODE — SHARE WITH RIDERS"),
                codeText,
                host.ui.text(TalkCodes.deepLink(code), 13f, Palette.MUTED),
                routeText,
                host.ui.segmented(
                    listOf("Rider", "Lead", "Tail"),
                    listOf("rider", "lead", "tail").indexOf(role).coerceAtLeast(0),
                    fill = true,
                ) { i ->
                    role = listOf("rider", "lead", "tail")[i]
                    TTStore.put(host, "group_role", role)
                    host.toast("Role $role — applies when you (re)join below")
                },
                host.ui.hstack(10,
                    host.ui.button("Invite riders", Ui.Btn.PRIMARY, 52) {
                        host.shareText(
                            "ThrottleTrail group ride",
                            TalkCodes.inviteText(currentCode(), group = true),
                        )
                    },
                    host.ui.button("Copy code", Ui.Btn.SECONDARY, 52) {
                        copyToClipboard(host, "Group code", currentCode())
                    },
                    weighted = true,
                ),
                host.ui.hstack(10,
                    host.ui.button("New group", Ui.Btn.SECONDARY, 50) {
                        val c = TalkCodes.generate()
                        TTStore.put(host, "group_code", c)
                        codeText.text = c
                        web.join(c)
                    },
                    host.ui.button("Helmet voice", Ui.Btn.SECONDARY, 50) { host.showHelmet() },
                    weighted = true,
                ),
                host.ui.input("", "Join with a code from another rider") { joinInput = it },
                host.ui.button("Join group", Ui.Btn.PRIMARY, 50) {
                    val c = TalkCodes.normalize(joinInput)
                    if (!TalkCodes.isValid(c)) host.toast("Code must be 4–8 letters/numbers")
                    else {
                        TTStore.put(host, "group_code", c)
                        codeText.text = c
                        web.join(c)
                    }
                },
            ),
            host.ui.text(
                "Live roster, midway stops and hazard broadcasts appear below while " +
                    "riders are online in this group. Voice uses the same live channel.",
                13f, Palette.MUTED,
            ),
            webLayout(host, web, 900),
            host.ui.sectionLabel("SAVED STOPS"),
            host.ui.listCard(
                *(if (stops.isEmpty()) listOf(host.ui.navRow("No stops saved yet", "") {})
                  else stops.map { s ->
                      host.ui.navRow(s, "Maps") {
                          host.openUrl("https://www.google.com/maps/search/" + Uri.encode(s))
                      }
                  }).toTypedArray(),
                host.ui.navRow("Clear stops", "") {
                    TTStore.putList(host, "group_stops", mutableListOf()); host.showGroup()
                },
            ),
            host.ui.sectionLabel("SAVED HAZARDS"),
            host.ui.listCard(
                *(if (hazards.isEmpty()) listOf(host.ui.navRow("No hazards saved yet", "") {})
                  else hazards.map { h -> host.ui.navRow(h, "") { host.toast(h) } }).toTypedArray(),
                host.ui.navRow("Clear hazards", "") {
                    TTStore.putList(host, "group_hazards", mutableListOf()); host.showGroup()
                },
            ),
            host.ui.button("SOS Test", Ui.Btn.DANGER, 52) { showSosTest(host) },
        )
    }

    override fun onShow() {
        web.prewarm()
        web.joinIfDifferent(TTStore.get(host, "group_code"))
        codeText.text = currentCode()
        routeText.text = "Audio route: " + AudioRoute.start(host, "group")
    }
}

/** On-device AI ride assistant: real answers from trip/fuel/ODO data, offline. */
class AiScreen(host: MainActivity) : Screen(host) {
    private val log = host.ui.text(
        "Ask about mileage, range, service, last ride, expenses — answered from your own data, offline.",
        15f, Palette.TEXT_SOFT,
    )
    private var question = ""
    private var tts: TextToSpeech? = null
    override val view: View = build()

    private fun ask(q: String) {
        if (q.isBlank()) return
        val answer = RideAssistant.answer(q, rideSnapshot(host))
        log.text = "You: $q\n\nAssistant: $answer\n\n" + log.text
        question = ""
    }

    private fun build(): View {
        val chips = listOf("Mileage?", "Range left?", "Service due?", "Last ride?", "Pre-ride check", "Expenses?")
        return host.page(
            host.ui.title("AI Ride Assistant"),
            host.ui.text("On-device · offline · your real trip, fuel and ODO data. No cloud AI, no invented figures.", 13f, Palette.MUTED),
            host.ui.listCard(*chips.map { c -> host.ui.navRow(c, "") { ask(c) } }.toTypedArray()),
            host.ui.card(
                host.ui.input("", "Ask anything about your rides…") { question = it },
                host.ui.hstack(10,
                    host.ui.button("Ask", Ui.Btn.PRIMARY, 50) { ask(question) },
                    host.ui.button("Speak answer", Ui.Btn.SECONDARY, 50) {
                        val answer = RideAssistant.answer(
                            question.ifBlank { "pre-ride check" }, rideSnapshot(host),
                        )
                        log.text = "Assistant: $answer\n\n" + log.text
                        speak(answer)
                    },
                    weighted = true,
                ),
            ),
            host.ui.card(log),
        )
    }

    private fun speak(text: String) {
        if (tts == null) {
            tts = TextToSpeech(host) { status ->
                if (status == TextToSpeech.SUCCESS) {
                    tts?.language = Locale.US
                    tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "ai")
                }
            }
        } else tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "ai")
    }
}

/**
 * Helmet voice: tap the big button, speak through the helmet mic (Bluetooth SCO),
 * commands run for real and replies are spoken back. No continuous hotword —
 * Android does not allow a reliable always-listening trigger here, stated in-app.
 */
class HelmetScreen(host: MainActivity) : Screen(host) {
    private val status = host.ui.text(
        "Tap the big button, then speak. No always-on hotword — one tap per command, " +
            "so it works with gloves at a stop and never listens in the background.",
        14f, Palette.MUTED,
    )
    private val heard = host.ui.text("", 16f, Palette.TEXT)
    private var recognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    override val view: View = build()

    private fun build(): View = host.page(
        host.ui.title("Helmet Voice"),
        host.ui.card(status, heard),
        host.ui.button("🎙  TAP & SPEAK", Ui.Btn.PRIMARY, 110) { listen() },
        host.ui.sectionLabel("TRY SAYING"),
        host.ui.listCard(
            host.ui.navRow("“Start ride” / “Stop ride”", "") { run(VoiceParser.parse("start ride")) },
            host.ui.navRow("“Create talk” / “Join talk ABC123”", "") { run(VoiceParser.parse("create talk")) },
            host.ui.navRow("“Fuel range” / “Mileage” / “Service due”", "") { run(VoiceParser.parse("fuel range")) },
            host.ui.navRow("“Navigate to Mysuru”", "") { host.toast("Say it after tapping TAP & SPEAK") },
            host.ui.navRow("“Play music” / “Next song”", "") { run(VoiceParser.parse("play music")) },
            host.ui.navRow("“SOS” (test only)", "") { run(VoiceParser.parse("sos")) },
        ),
    )

    private fun speak(text: String) {
        heard.text = text
        if (tts == null) {
            tts = TextToSpeech(host) { s ->
                if (s == TextToSpeech.SUCCESS) {
                    tts?.language = Locale.US
                    tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "helmet")
                }
            }
        } else tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "helmet")
    }

    private fun listen() {
        if (host.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            host.askMicPermission()
            status.text = "Allow microphone, then tap again. Helmet mic needs Bluetooth connected."
            return
        }
        if (!SpeechRecognizer.isRecognitionAvailable(host)) {
            status.text = "Speech recognition is not available on this phone (needs Google speech services)."
            return
        }
        val route = AudioRoute.start(host, "helmet")
        status.text = "Listening via $route…"
        recognizer?.destroy()
        recognizer = SpeechRecognizer.createSpeechRecognizer(host).apply {
            setRecognitionListener(object : RecognitionListener {
                override fun onResults(results: Bundle) {
                    val text = results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull().orEmpty()
                    heard.text = "Heard: “$text”"
                    run(VoiceParser.parse(text))
                }
                override fun onError(error: Int) {
                    status.text = "Didn't catch that (error $error). Tap and try again, closer to the helmet mic."
                }
                override fun onPartialResults(partial: Bundle) {
                    val text = partial.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull().orEmpty()
                    if (text.isNotBlank()) heard.text = "…$text"
                }
                override fun onReadyForSpeech(params: Bundle?) { status.text = "Listening… speak now" }
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() { status.text = "Got it — working…" }
                override fun onEvent(eventType: Int, params: Bundle?) {}
            })
            startListening(
                Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-IN")
                    .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                    .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            )
        }
    }

    private fun run(cmd: VoiceCommand) {
        when (cmd) {
            is VoiceCommand.StartRide -> { speak("Opening Live ride."); host.showTab(MainActivity.Tab.LIVE) }
            is VoiceCommand.StopRide -> {
                speak("Opening Live. Tap End Ride there to save the ride.")
                host.showTab(MainActivity.Tab.LIVE)
            }
            is VoiceCommand.CreateTalk -> {
                val c = TalkCodes.generate()
                TTStore.put(host, "talk_code", c)
                speak("Talk channel $c created. Share the code with your riders.")
                host.showTalk()
            }
            is VoiceCommand.JoinTalk -> {
                if (cmd.code != null) {
                    TTStore.put(host, "talk_code", cmd.code)
                    speak("Joining Talk ${cmd.code}.")
                } else speak("Opening Talk. Enter the channel code.")
                host.showTalk()
            }
            is VoiceCommand.OpenGroup -> { speak("Opening group ride."); host.showGroup() }
            is VoiceCommand.SosTest -> { speak("SOS test only. Nothing is sent."); showSosTest(host) }
            is VoiceCommand.Query -> speak(RideAssistant.answer(cmd.question, rideSnapshot(host)))
            is VoiceCommand.Navigate -> {
                speak("Navigating to ${cmd.place}.")
                val uri = Uri.parse("google.navigation:q=" + Uri.encode(cmd.place) + "&mode=d")
                try { host.startActivity(Intent(Intent.ACTION_VIEW, uri)) }
                catch (e: Exception) {
                    host.openUrl("https://www.google.com/maps/dir/?api=1&destination=" +
                        Uri.encode(cmd.place) + "&travelmode=driving")
                }
            }
            is VoiceCommand.Music -> {
                musicKey(host, cmd.action)
                speak("Music ${cmd.action}.")
            }
            is VoiceCommand.Help -> speak(
                "Say start ride, create talk, join talk with a code, fuel range, mileage, " +
                    "service due, navigate to a place, play music, or SOS test."
            )
            is VoiceCommand.Unknown -> speak(
                "I heard ${cmd.heard.ifBlank { "nothing" }}. Try: fuel range, start ride, create talk, navigate to Mysuru."
            )
        }
    }

    override fun onHide() {
        try { recognizer?.stopListening() } catch (e: Exception) { }
        AudioRoute.stop(host, "helmet")
    }
}

/** Real media controls for whatever player is active (Spotify etc.), no keys needed. */
fun musicKey(host: MainActivity, action: String) {
    val am = host.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    val code = when (action) {
        "pause" -> KeyEvent.KEYCODE_MEDIA_PAUSE
        "next" -> KeyEvent.KEYCODE_MEDIA_NEXT
        "previous" -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
        else -> KeyEvent.KEYCODE_MEDIA_PLAY
    }
    am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
    am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
}

fun showMusic(host: MainActivity) {
    val body = host.ui.vstack(10,
        host.ui.text("Controls the music app already playing (Spotify / YouTube Music). Start playback there first if nothing responds.", 13f, Palette.MUTED),
        host.ui.hstack(10,
            host.ui.button("⏮ Prev", Ui.Btn.SECONDARY, 54) { musicKey(host, "previous") },
            host.ui.button("▶ Play", Ui.Btn.PRIMARY, 54) { musicKey(host, "play") },
            host.ui.button("⏸ Pause", Ui.Btn.SECONDARY, 54) { musicKey(host, "pause") },
            host.ui.button("⏭ Next", Ui.Btn.SECONDARY, 54) { musicKey(host, "next") },
            weighted = true,
        ),
        host.ui.button("Open Spotify", Ui.Btn.SECONDARY, 50) {
            try { host.startActivity(host.packageManager.getLaunchIntentForPackage("com.spotify.music")!!) }
            catch (e: Exception) { host.openUrl("https://open.spotify.com") }
        },
        host.ui.button("Open YouTube Music", Ui.Btn.SECONDARY, 50) {
            try {
                host.startActivity(
                    host.packageManager.getLaunchIntentForPackage("com.google.android.apps.youtube.music")!!
                )
            } catch (e: Exception) { host.openUrl("https://music.youtube.com") }
        },
    ).apply { setPadding(host.ui.dp(20), host.ui.dp(8), host.ui.dp(20), 0) }
    AlertDialog.Builder(host, host.dialogTheme).setTitle("Music").setView(body)
        .setPositiveButton("Close", null).show()
}

/** Memories: real local CRUD (title + note + date), shareable. */
class MemoriesScreen(host: MainActivity) : Screen(host) {
    override val view: View get() = build()
    private fun build(): View {
        val items = TTStore.list(host, "memories")
        var title = ""; var note = ""
        val date = java.text.SimpleDateFormat("d MMM yyyy", Locale.US).format(java.util.Date())
        return host.page(
            host.ui.title("Memories"),
            host.ui.card(
                host.ui.input("", "Title (e.g. Coorg sunrise)") { title = it },
                host.ui.input("", "Note") { note = it },
                host.ui.button("Save memory", Ui.Btn.PRIMARY, 50) {
                    if (title.isBlank()) { host.toast("Enter a title"); return@button }
                    items.add(0, "$date · $title" + if (note.isNotBlank()) " — $note" else "")
                    TTStore.putList(host, "memories", items)
                    host.showMemories()
                },
            ),
            if (items.isEmpty()) host.ui.card(host.ui.text("No memories yet. Save your first ride moment above.", 14f, Palette.MUTED))
            else host.ui.listCard(*items.mapIndexed { i, m ->
                host.ui.navRow(m, "⋯") {
                    AlertDialog.Builder(host, host.dialogTheme).setTitle("Memory").setMessage(m)
                        .setPositiveButton("Share") { _, _ -> host.shareText("ThrottleTrail memory", m) }
                        .setNegativeButton("Delete") { _, _ ->
                            items.removeAt(i); TTStore.putList(host, "memories", items); host.showMemories()
                        }
                        .setNeutralButton("Close", null).show()
                }
            }.toTypedArray()),
        )
    }
}

/** Expenses: real local CRUD with categories, totals, edit/delete, CSV share. */
class ExpensesScreen(host: MainActivity) : Screen(host) {
    override val view: View get() = build()
    private fun build(): View {
        val items = TTStore.list(host, "expenses")
        val total = items.sumOf { it.substringAfterLast("₹").toDoubleOrNull() ?: 0.0 }
        var label = ""; var amount = ""; var category = "Fuel"
        return host.page(
            host.ui.title("Trip Expenses"),
            host.ui.card(
                host.ui.text("Total ₹${total.roundToInt()} · ${items.size} entr${if (items.size == 1) "y" else "ies"}", 20f, Palette.TEXT, Ui.Weight.BOLD),
                host.ui.segmented(listOf("Fuel", "Food", "Toll", "Stay", "Other"), 0, fill = true) { i ->
                    category = listOf("Fuel", "Food", "Toll", "Stay", "Other")[i]
                },
                host.ui.input("", "What (e.g. petrol at Nellore)") { label = it },
                host.ui.input("", "Amount ₹", numeric = true) { amount = it },
                host.ui.button("Add expense", Ui.Btn.PRIMARY, 50) {
                    val amt = amount.toDoubleOrNull()
                    if (label.isBlank() || amt == null || amt <= 0) { host.toast("Enter what and amount"); return@button }
                    val date = java.text.SimpleDateFormat("d MMM", Locale.US).format(java.util.Date())
                    items.add(0, "$date · $category · $label ₹${amt.roundToInt()}")
                    TTStore.putList(host, "expenses", items)
                    host.showExpenses()
                },
                host.ui.button("Share as CSV", Ui.Btn.SECONDARY, 48) {
                    val csv = "entry,amount_rupees\n" + items.joinToString("\n") {
                        "\"${it.substringBeforeLast(" ₹")}\",${it.substringAfterLast("₹")}"
                    }
                    host.shareText("ThrottleTrail expenses", csv)
                },
            ),
            if (items.isEmpty()) host.ui.card(host.ui.text("No expenses yet.", 14f, Palette.MUTED))
            else host.ui.listCard(*items.mapIndexed { i, e ->
                host.ui.navRow(e, "⋯") {
                    AlertDialog.Builder(host, host.dialogTheme).setTitle("Expense").setMessage(e)
                        .setNegativeButton("Delete") { _, _ ->
                            items.removeAt(i); TTStore.putList(host, "expenses", items); host.showExpenses()
                        }
                        .setPositiveButton("Close", null).show()
                }
            }.toTypedArray()),
        )
    }
}
