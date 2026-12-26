package com.th4rv4.zukinav.ui

import android.Manifest
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.media.AudioManager
import android.media.ToneGenerator
import android.net.Uri
import android.os.Bundle
import android.os.CountDownTimer
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import com.th4rv4.zukinav.R
import com.th4rv4.zukinav.service.DashService
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/** Local ThrottleTrail data (channels, expenses, lean calibration, choices). */
object TTStore {
    private fun sp(ctx: Context) = ctx.getSharedPreferences("throttletrail", Context.MODE_PRIVATE)
    fun get(ctx: Context, k: String, def: String = "") = sp(ctx).getString(k, def) ?: def
    fun put(ctx: Context, k: String, v: String) = sp(ctx).edit().putString(k, v).apply()
    fun getInt(ctx: Context, k: String, def: Int = 0) = sp(ctx).getInt(k, def)
    fun putInt(ctx: Context, k: String, v: Int) = sp(ctx).edit().putInt(k, v).apply()
    fun getFloat(ctx: Context, k: String, def: Float = 0f) = sp(ctx).getFloat(k, def)
    fun putFloat(ctx: Context, k: String, v: Float) = sp(ctx).edit().putFloat(k, v).apply()
    fun list(ctx: Context, k: String): MutableList<String> =
        get(ctx, k).split("\n").filter { it.isNotBlank() }.toMutableList()
    fun putList(ctx: Context, k: String, v: List<String>) = put(ctx, k, v.joinToString("\n"))
}

private fun tile(host: MainActivity, icon: Int, label: String, onClick: () -> Unit): LinearLayout {
    val ui = host.ui
    return LinearLayout(host).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER
        background = ui.rounded(Palette.SURFACE, 20, Palette.BORDER)
        setPadding(ui.dp(8), ui.dp(16), ui.dp(8), ui.dp(16))
        isClickable = true
        addView(ui.icon(icon, 28, Palette.ACCENT_SOFT), LinearLayout.LayoutParams(ui.dp(28), ui.dp(28)))
        addView(ui.text(label, 13f, Palette.TEXT, Ui.Weight.MEDIUM).apply {
            gravity = Gravity.CENTER; setPadding(0, ui.dp(8), 0, 0)
        })
        setOnClickListener { onClick() }
    }
}

private fun grid(host: MainActivity, vararg tiles: LinearLayout): LinearLayout {
    val rows = ArrayList<View>()
    var i = 0
    while (i < tiles.size) {
        val row = LinearLayout(host).apply { orientation = LinearLayout.HORIZONTAL }
        for (j in 0..1) {
            if (i + j < tiles.size) {
                row.addView(tiles[i + j], LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    if (j == 0) marginEnd = host.ui.dp(12)
                })
            } else row.addView(View(host), LinearLayout.LayoutParams(0, 1, 1f))
        }
        rows += row; i += 2
    }
    return host.ui.vstack(12, *rows.toTypedArray())
}

fun showSosTest(host: MainActivity) {
    var timer: CountDownTimer? = null
    val count = host.ui.text("30", 64f, Palette.DANGER, Ui.Weight.BOLD).apply { gravity = Gravity.CENTER }
    val dlg = AlertDialog.Builder(host, host.dialogTheme)
        .setTitle("SOS — TEST MODE")
        .setMessage("Crash test. No message is sent to your emergency contact in test mode.\n\nTap I'm OK to cancel.")
        .setView(count)
        .setPositiveButton("I'm OK") { _, _ -> timer?.cancel(); host.toast("SOS test cancelled — nothing sent") }
        .setNeutralButton("Call 112") { _, _ ->
            timer?.cancel()
            host.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:112")))
        }
        .setNegativeButton("Send test SOS now") { _, _ ->
            timer?.cancel()
            host.shareText("ThrottleTrail SOS TEST", "SOS TEST from ThrottleTrail. Time: ${java.util.Date()}. This is only a test.")
        }
        .setOnCancelListener { timer?.cancel() }
        .show()
    timer = object : CountDownTimer(30_000, 1000) {
        override fun onTick(ms: Long) { count.text = "${(ms / 1000) + 1}" }
        override fun onFinish() {
            count.text = "0"
            host.toast("SOS test finished — nothing sent to emergency contact")
            dlg.dismiss()
        }
    }.start()
}

/** Explore: route ideas, nearby help, plan trip, Talk, SOS, music, expenses. */
class ExploreScreen(host: MainActivity) : Screen(host) {
    override val view: View = build()

    private fun maps(query: String) {
        val uri = Uri.parse("geo:0,0?q=" + Uri.encode(query))
        try { host.startActivity(Intent(Intent.ACTION_VIEW, uri)) }
        catch (e: Exception) { host.openUrl("https://www.google.com/maps/search/" + Uri.encode(query)) }
    }

    private fun planTrip() {
        var origin = ""; var dest = ""; var stops = ""
        val form = host.ui.vstack(10,
            host.ui.input("", "From (e.g. Bengaluru)") { origin = it },
            host.ui.input("", "To (e.g. Pedamuttevi)") { dest = it },
            host.ui.input("", "Stops, comma separated (optional)") { stops = it },
        ).apply { setPadding(host.ui.dp(20), host.ui.dp(8), host.ui.dp(20), 0) }
        AlertDialog.Builder(host, host.dialogTheme).setTitle("Plan a trip").setView(form)
            .setPositiveButton("Open route") { _, _ ->
                if (dest.isBlank()) { host.toast("Enter destination"); return@setPositiveButton }
                val waypoints = stops.split(",").map { it.trim() }.filter { it.isNotEmpty() }
                    .joinToString("|") { Uri.encode(it) }
                var url = "https://www.google.com/maps/dir/?api=1&destination=" + Uri.encode(dest) + "&travelmode=driving"
                if (origin.isNotBlank()) url += "&origin=" + Uri.encode(origin)
                if (waypoints.isNotEmpty()) url += "&waypoints=$waypoints"
                TTStore.put(host, "plan", "$origin → $dest" + if (stops.isNotBlank()) " via $stops" else "")
                host.openUrl(url)
            }
            .setNegativeButton("Cancel", null).show()
    }

    private fun expenses() {
        val items = TTStore.list(host, "expenses")
        val total = items.sumOf { it.substringAfterLast("₹").toDoubleOrNull() ?: 0.0 }
        var label = ""; var amount = ""
        val form = host.ui.vstack(10,
            host.ui.text(if (items.isEmpty()) "No expenses yet." else items.joinToString("\n") + "\n\nTotal ₹${total.roundToInt()}", 14f, Palette.TEXT_SOFT),
            host.ui.input("", "What (fuel / food / toll…)") { label = it },
            host.ui.input("", "Amount ₹", numeric = true) { amount = it },
        ).apply { setPadding(host.ui.dp(20), host.ui.dp(8), host.ui.dp(20), 0) }
        AlertDialog.Builder(host, host.dialogTheme).setTitle("Trip expenses").setView(form)
            .setPositiveButton("Add") { _, _ ->
                val amt = amount.toDoubleOrNull()
                if (label.isNotBlank() && amt != null) {
                    items += "$label ₹${amt.roundToInt()}"
                    TTStore.putList(host, "expenses", items)
                    host.toast("Expense added")
                } else host.toast("Enter what and amount")
            }
            .setNegativeButton("Close", null).show()
    }

    private fun build(): View {
        val plan = TTStore.get(host, "plan")
        return host.page(
            host.ui.title("Explore"),
            host.ui.text("ThrottleTrail · Suzuki V-Strom SX 250", 13f, Palette.MUTED),
            grid(host,
                tile(host, R.drawable.ic_sec_message, "Talk") { host.showTalk() },
                tile(host, R.drawable.ic_tab_dash, "Cluster Dash") { host.showTab(MainActivity.Tab.LIVE) },
                tile(host, R.drawable.ic_sec_route, "Plan Trip") { planTrip() },
                tile(host, R.drawable.ic_sec_phone, "SOS Test") { showSosTest(host) },
                tile(host, R.drawable.ic_fuel, "Petrol Nearby") { maps("petrol pump near me") },
                tile(host, R.drawable.ic_sec_wrench, "Service Nearby") { maps("motorcycle service near me") },
                tile(host, R.drawable.ic_globe, "Food Nearby") { maps("restaurant near me") },
                tile(host, R.drawable.ic_heart, "Expenses") { expenses() },
                tile(host, R.drawable.ic_sec_gauge, "Speedo") { host.showSpeedo() },
                tile(host, R.drawable.ic_tab_trips, "Group") { host.showGroup() },
                tile(host, R.drawable.ic_sec_route, "Memories") { host.showTab(MainActivity.Tab.PREVIOUS) },
                tile(host, R.drawable.ic_globe, "AI") { host.toast("AI tips: check range, fuel and service in Garage before a long ride") },
            ),
            if (plan.isNotBlank()) host.ui.card(
                host.ui.sectionLabel("PLANNED TRIP"),
                host.ui.text(plan, 16f, Palette.TEXT, Ui.Weight.MEDIUM),
                host.ui.button("Open in Maps", Ui.Btn.SECONDARY, 48) { planTrip() },
            ) else host.ui.card(
                host.ui.text("Create Ride / Invite Friend", 16f, Palette.TEXT, Ui.Weight.BOLD),
                host.ui.button("Invite a rider", Ui.Btn.PRIMARY, 50) {
                    host.shareText("ThrottleTrail ride", "Join my ThrottleTrail ride. Open Talk and join my channel code.")
                },
            ),
            host.ui.sectionLabel("ROUTE IDEAS"),
            host.ui.listCard(
                host.ui.navRow("Bengaluru → Pedamuttevi", "~660 km") { maps("Pedamuttevi") },
                host.ui.navRow("Bengaluru → Mysuru", "~145 km") { maps("Mysuru") },
                host.ui.navRow("Bengaluru → Coorg", "weekend") { maps("Madikeri Coorg") },
                host.ui.navRow("Bengaluru → Shivamogga", "~300 km") { maps("Shivamogga") },
            ),
            host.ui.sectionLabel("MORE"),
            host.ui.listCard(
                host.ui.navRow("Music", "Spotify") {
                    try { host.startActivity(host.packageManager.getLaunchIntentForPackage("com.spotify.music")!!) }
                    catch (e: Exception) { host.openUrl("https://open.spotify.com") }
                },
                host.ui.navRow("Settings & Cluster Setup") { host.showSettingsTab() },
                host.ui.navRow("Dash Test (parked)") { host.showDashTest() },
            ),
            host.ui.text("Nearby listings can be wrong — verify before you rely on them.", 12f, Palette.MUTED),
        )
    }
}

/** Analog speedometer dial, 0–180 km/h, red zone from 140. */
class AnalogSpeedo(ctx: Context) : View(ctx) {
    var speed = 0f
        set(v) { field = v.coerceIn(0f, 180f); invalidate() }
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun onMeasure(w: Int, h: Int) {
        val size = minOf(MeasureSpec.getSize(w), (resources.displayMetrics.density * 320).toInt())
        setMeasuredDimension(size, size)
    }

    override fun onDraw(canvas: Canvas) {
        val cx = width / 2f; val cy = height / 2f
        val r = minOf(cx, cy) - 8f
        paint.style = Paint.Style.FILL; paint.color = Palette.SHEET
        canvas.drawCircle(cx, cy, r, paint)
        paint.style = Paint.Style.STROKE; paint.strokeWidth = r * 0.045f; paint.color = Palette.BORDER
        canvas.drawCircle(cx, cy, r * 0.97f, paint)
        for (v in 0..180 step 10) {
            val a = Math.toRadians(135.0 + v * 270.0 / 180.0)
            val major = v % 20 == 0
            val inner = r * if (major) 0.78f else 0.84f
            paint.strokeWidth = r * if (major) 0.02f else 0.01f
            paint.color = if (v >= 140) Palette.DANGER else Palette.TEXT_SOFT
            canvas.drawLine(cx + inner * cos(a).toFloat(), cy + inner * sin(a).toFloat(),
                cx + r * 0.90f * cos(a).toFloat(), cy + r * 0.90f * sin(a).toFloat(), paint)
            if (major) {
                paint.style = Paint.Style.FILL; paint.textSize = r * 0.11f; paint.textAlign = Paint.Align.CENTER
                canvas.drawText("$v", cx + r * 0.64f * cos(a).toFloat(),
                    cy + r * 0.64f * sin(a).toFloat() + r * 0.04f, paint)
                paint.style = Paint.Style.STROKE
            }
        }
        val na = Math.toRadians(135.0 + speed * 270.0 / 180.0)
        paint.strokeWidth = r * 0.03f; paint.color = Palette.DANGER; paint.strokeCap = Paint.Cap.ROUND
        canvas.drawLine(cx - r * 0.12f * cos(na).toFloat(), cy - r * 0.12f * sin(na).toFloat(),
            cx + r * 0.82f * cos(na).toFloat(), cy + r * 0.82f * sin(na).toFloat(), paint)
        paint.style = Paint.Style.FILL; paint.color = Palette.TEXT
        canvas.drawCircle(cx, cy, r * 0.07f, paint)
        paint.textSize = r * 0.13f; paint.textAlign = Paint.Align.CENTER
        canvas.drawText("${speed.roundToInt()}", cx, cy + r * 0.42f, paint)
        paint.textSize = r * 0.08f; paint.color = Palette.MUTED
        canvas.drawText("km/h", cx, cy + r * 0.56f, paint)
    }
}

/** Speedo tab: cluster speed first, GPS fallback, lean with calibration. */
class SpeedoScreen(host: MainActivity) : Screen(host), SensorEventListener, LocationListener {
    private val analog = AnalogSpeedo(host)
    private val digital = host.ui.text("0", 96f, Palette.TEXT, Ui.Weight.BOLD).apply { gravity = Gravity.CENTER }
    private val source = host.ui.text("Waiting for cluster / GPS…", 13f, Palette.MUTED).apply { gravity = Gravity.CENTER }
    private val leanText = host.ui.text("Lean —", 20f, Palette.TEXT, Ui.Weight.BOLD).apply { gravity = Gravity.CENTER }
    private val leanMax = host.ui.text("", 13f, Palette.MUTED).apply { gravity = Gravity.CENTER }
    private val gearText = host.ui.text("", 14f, Palette.MUTED).apply { gravity = Gravity.CENTER }
    private var gpsSpeed = 0f
    private var rawRoll = 0f
    private var maxL = 0f; private var maxR = 0f
    private val sensorManager = host.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val locationManager = host.getSystemService(Context.LOCATION_SERVICE) as LocationManager
    private val stateListener: () -> Unit = { view.post { refresh() } }

    override val view: View = build()

    private fun build(): View {
        val mode = TTStore.getInt(host, "speedo_mode", 0)
        analog.visibility = if (mode == 1) View.VISIBLE else View.GONE
        digital.visibility = if (mode == 1) View.GONE else View.VISIBLE
        val center = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
            addView(analog, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))
            addView(digital)
            addView(host.ui.text("km/h", 16f, Palette.MUTED).apply { gravity = Gravity.CENTER })
            addView(source); addView(gearText)
        }
        return host.page(
            host.ui.title("Speedo"),
            host.ui.segmented(listOf("Digital", "Analog", "Sport", "Minimal", "Adventure"),
                TTStore.getInt(host, "speedo_theme", 0), fill = true) { i ->
                TTStore.putInt(host, "speedo_theme", i)
                val analogMode = i == 1 || i == 4
                TTStore.putInt(host, "speedo_mode", if (analogMode) 1 else 0)
                analog.visibility = if (analogMode) View.VISIBLE else View.GONE
                digital.visibility = if (analogMode) View.GONE else View.VISIBLE
                digital.textSize = if (i == 3) 120f else 96f
                refresh()
            },
            host.ui.card(center),
            host.ui.card(
                leanText, leanMax,
                host.ui.button("Calibrate lean zero (parked, phone mounted)", Ui.Btn.SECONDARY, 50) {
                    TTStore.putFloat(host, "lean_zero", rawRoll)
                    maxL = 0f; maxR = 0f
                    host.toast("Lean calibrated")
                    refresh()
                },
                host.ui.text("Lean is from phone sensors. Mount the phone fixed; recalibrate if it reads ~0 in corners.", 12f, Palette.MUTED),
            ),
            host.ui.button("SOS Test", Ui.Btn.DANGER, 54) { showSosTest(host) },
        )
    }

    private fun refresh() {
        val bike = DashService.liveBike
        val speed: Float
        if (bike != null) {
            speed = bike.speedKmh.toFloat()
            source.text = "Cluster · ODO ${bike.odoKm} km" +
                (bike.fuelBars?.let { " · Fuel $it/6" } ?: "") +
                (bike.engineTempC?.let { " · $it°C" } ?: "")
        } else {
            speed = gpsSpeed
            source.text = if (gpsSpeed > 0) "GPS speed (cluster not connected)" else "Waiting for cluster / GPS…"
        }
        digital.text = "${speed.roundToInt()}"
        analog.speed = speed
        val gear = when {
            speed < 1 -> "N (estimated)"
            speed < 25 -> "1 (estimated)"; speed < 45 -> "2 (estimated)"
            speed < 65 -> "3 (estimated)"; speed < 85 -> "4 (estimated)"
            speed < 110 -> "5 (estimated)"; else -> "6 (estimated)"
        }
        gearText.text = "Gear $gear — cluster sends no gear/RPM"
        val lean = rawRoll - TTStore.getFloat(host, "lean_zero", 0f)
        if (lean < -maxL) maxL = -lean
        if (lean > maxR) maxR = lean
        leanText.text = when {
            abs(lean) < 1f -> "Lean 0°"
            lean < 0 -> "Lean ${abs(lean).roundToInt()}° L"
            else -> "Lean ${lean.roundToInt()}° R"
        }
        leanMax.text = "Max ${maxL.roundToInt()}° L · ${maxR.roundToInt()}° R"
    }

    override fun onShow() {
        DashService.addStateListener(stateListener)
        sensorManager.getDefaultSensor(Sensor.TYPE_GRAVITY)?.let {
            sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_UI)
        } ?: sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)?.let {
            sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_UI)
        }
        if (host.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
            try {
                locationManager.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 0f, this)
            } catch (e: Exception) { /* GPS unavailable */ }
        }
        refresh()
    }

    override fun onHide() {
        DashService.removeStateListener(stateListener)
        sensorManager.unregisterListener(this)
        try { locationManager.removeUpdates(this) } catch (e: Exception) { }
    }

    override fun onSensorChanged(event: SensorEvent) {
        val x = event.values[0]; val y = event.values[1]
        rawRoll = Math.toDegrees(atan2(x.toDouble(), y.toDouble())).toFloat()
        refresh()
    }
    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
    override fun onLocationChanged(location: Location) {
        gpsSpeed = if (location.hasSpeed()) location.speed * 3.6f else 0f
        refresh()
    }
    @Deprecated("Deprecated in Java") override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
    override fun onProviderEnabled(provider: String) {}
    override fun onProviderDisabled(provider: String) {}
}

/** Talk: channels, presence, hold-to-talk UI, local messages/history. Voice transport is not wired in this native build yet — stated in-app. */
class TalkScreen(host: MainActivity) : Screen(host) {
    override val view: View = build()

    private fun build(): View {
        val channels = TTStore.list(host, "talk_channels")
        if (channels.isEmpty()) {
            channels += listOf("GearUpWheels · PUBLIC", "Coorg Ride · PUBLIC")
            TTStore.putList(host, "talk_channels", channels)
        }
        val current = TTStore.get(host, "talk_current", channels.first())
        val messages = TTStore.list(host, "talk_messages")
        val status = host.ui.text("Channel: $current", 16f, Palette.TEXT, Ui.Weight.BOLD)
        val presence = TTStore.get(host, "talk_presence", "Available")

        val hold = host.ui.button("HOLD TO TALK", Ui.Btn.PRIMARY, 84) {}
        hold.setOnTouchListener { v, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> {
                    hold.text = "TALKING…"
                    try { ToneGenerator(AudioManager.STREAM_MUSIC, 80).startTone(ToneGenerator.TONE_PROP_BEEP, 150) } catch (ex: Exception) {}
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    hold.text = "HOLD TO TALK"
                    val hist = TTStore.list(host, "talk_history")
                    hist += "You talked in $current · ${java.text.SimpleDateFormat("HH:mm", java.util.Locale.US).format(java.util.Date())}"
                    TTStore.putList(host, "talk_history", hist.takeLast(30))
                    v.performClick(); true
                }
                else -> false
            }
        }

        var newName = ""; var joinCode = ""; var msg = ""
        return host.page(
            host.ui.title("Talk"),
            host.ui.card(
                status,
                host.ui.text("Presence: $presence · Mic is asked only when you tap Talk/Join in the live voice build.", 13f, Palette.MUTED),
                host.ui.segmented(listOf("Available", "Busy"), if (presence == "Busy") 1 else 0, fill = true) { i ->
                    TTStore.put(host, "talk_presence", if (i == 1) "Busy" else "Available")
                },
                hold,
                host.ui.text("Honest status: channels/messages are saved on this phone. Live two-phone voice transport is not connected in this APK yet — do not rely on it while riding.", 13f, Palette.WARN),
            ),
            host.ui.sectionLabel("CHANNELS"),
            host.ui.listCard(*channels.map { ch ->
                host.ui.navRow(ch, if (ch == current) "joined" else null) {
                    TTStore.put(host, "talk_current", ch)
                    status.text = "Channel: $ch"
                    host.toast("Joined $ch")
                }
            }.toTypedArray()),
            host.ui.card(
                host.ui.input("", "New channel name") { newName = it },
                host.ui.button("Create channel", Ui.Btn.SECONDARY, 50) {
                    if (newName.isBlank()) { host.toast("Enter a name"); return@button }
                    val code = (1..6).map { "ABCDEFGHJKLMNPQRSTUVWXYZ23456789".random() }.joinToString("")
                    val ch = "$newName · $code"
                    channels += ch
                    TTStore.putList(host, "talk_channels", channels)
                    TTStore.put(host, "talk_current", ch)
                    host.toast("Created $ch — reopen Talk to see it")
                },
                host.ui.input("", "Join with 6-letter code") { joinCode = it.uppercase() },
                host.ui.button("Join channel", Ui.Btn.SECONDARY, 50) {
                    if (joinCode.length != 6) { host.toast("Code must be 6 characters"); return@button }
                    val ch = "Private · $joinCode"
                    if (ch !in channels) channels += ch
                    TTStore.putList(host, "talk_channels", channels)
                    TTStore.put(host, "talk_current", ch)
                    status.text = "Channel: $ch"
                    host.toast("Joined $ch")
                },
            ),
            host.ui.sectionLabel("MESSAGES"),
            host.ui.card(
                host.ui.text(if (messages.isEmpty()) "No messages yet." else messages.takeLast(10).joinToString("\n"), 14f, Palette.TEXT_SOFT),
                host.ui.input("", "Message") { msg = it },
                host.ui.button("Send message", Ui.Btn.PRIMARY, 50) {
                    if (msg.isBlank()) return@button
                    messages += "You: $msg"
                    TTStore.putList(host, "talk_messages", messages.takeLast(50))
                    host.toast("Saved — reopen Talk to see it")
                },
            ),
            host.ui.sectionLabel("HISTORY"),
            host.ui.card(host.ui.text(
                TTStore.list(host, "talk_history").takeLast(10).ifEmpty { listOf("No talk history yet.") }.joinToString("\n"),
                14f, Palette.TEXT_SOFT)),
        )
    }
}

/** Rides home card: range, bars, ODO, mileage, petrol ₹/km, totals, last ride. */
fun ttHomeCard(host: MainActivity): View {
    val ui = host.ui
    val state = com.th4rv4.zukinav.fuel.FuelStore.state(host)
    val mileage = com.th4rv4.zukinav.fuel.FuelStore.mileage(host)
    val odo = state.lastOdoKm ?: 0
    val range = if (odo > 0) com.th4rv4.zukinav.fuel.FuelStore.range(host, odo) else null
    val trips = com.th4rv4.zukinav.trips.TripStore.all(host)
    val totalKm = trips.sumOf { it.distanceKm }
    val last = trips.maxByOrNull { it.start }
    val bars = state.gaugeBars
    val petrol = mileage.costPerKm?.let { "Petrol ≈ ₹${String.format(java.util.Locale.US, "%.2f", it)}/km" } ?: "Petrol ₹/km after fills with amount"
    return ui.vstack(12,
        ui.card(
            ui.sectionLabel("RANGE LEFT (EST.)"),
            ui.text(if (range != null) "${range.km} km" else "Connect dash to read range", 34f, Palette.TEXT, Ui.Weight.BOLD),
            ui.text("${bars?.toString() ?: "–"}/6 bars · ODO ${if (odo > 0) "%,d km".format(odo) else "—"}", 14f, Palette.MUTED),
            ui.text("Mileage ${mileage.average?.let { String.format(java.util.Locale.US, "%.1f km/L", it) } ?: "—"} · $petrol", 14f, Palette.TEXT_SOFT),
            ui.text("Drive export: ${host.prefs.backupStatus ?: if (host.prefs.backupFolder != null) "folder set, exports after every trip" else "pick Drive folder in Settings"}", 13f, Palette.MUTED),
        ),
        ui.button("● Start ride (GPS)", Ui.Btn.PRIMARY, 56) { host.showTab(MainActivity.Tab.LIVE) },
        grid(host,
            tile(host, R.drawable.ic_sec_message, "Talk") { host.showTalk() },
            tile(host, R.drawable.ic_sec_phone, "SOS") { showSosTest(host) },
            tile(host, R.drawable.ic_sec_route, "Plan") { host.showTab(MainActivity.Tab.EXPLORE) },
            tile(host, R.drawable.ic_tab_bike, "Garage") { host.showTab(MainActivity.Tab.GARAGE) },
        ),
        ui.card(
            ui.text("${String.format(java.util.Locale.US, "%,.0f", totalKm)} km total · ${trips.size} rides", 18f, Palette.TEXT, Ui.Weight.BOLD),
            ui.text(last?.let { "Last ride ${String.format(java.util.Locale.US, "%.1f", it.distanceKm)} km · ${com.th4rv4.zukinav.trips.TripFormat.title(it)}" } ?: "No rides yet", 14f, Palette.MUTED),
        ),
        ui.listCard(
            ui.navRow("Upload Backup / Import", "Settings") { host.showSettingsTab() },
            ui.navRow("Export to Drive now", host.prefs.backupStatus ?: "") {
                com.th4rv4.zukinav.backup.Backup.exportNow(host) { ok ->
                    host.runOnUiThread { host.toast(if (ok) "Exported to Drive folder" else "Export queued — will retry") }
                }
            },
            ui.navRow("Merge rides", "Previous") { host.showTab(MainActivity.Tab.PREVIOUS) },
            ui.navRow("Add fuel", "Garage") { host.showFuel() },
        ),
    )
}

/** Group ride equivalents: 4-char join code, roster, midway stops, hazards, helmet voice. */
class GroupScreen(host: MainActivity) : Screen(host) {
    override val view: View = build()
    private fun code(): String {
        var c = TTStore.get(host, "group_code")
        if (c.length != 4) { c = (1..4).map { "ABCDEFGHJKMNPQRSTUVWXYZ23456789".random() }.joinToString(""); TTStore.put(host, "group_code", c) }
        return c
    }
    private fun addItem(key: String, title: String, hint: String) {
        var v = ""
        val form = host.ui.vstack(10, host.ui.input("", hint) { v = it }).apply { setPadding(host.ui.dp(20), host.ui.dp(8), host.ui.dp(20), 0) }
        AlertDialog.Builder(host, host.dialogTheme).setTitle(title).setView(form)
            .setPositiveButton("Add") { _, _ ->
                if (v.isNotBlank()) { val l = TTStore.list(host, key); l += v; TTStore.putList(host, key, l); host.showGroup() }
            }.setNegativeButton("Cancel", null).show()
    }
    private fun voiceCommand() {
        try {
            val i = Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL, android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(android.speech.RecognizerIntent.EXTRA_PROMPT, "Say: talk, SOS, fuel, stop, hazard")
            host.startActivity(i)
        } catch (e: Exception) { host.toast("Voice commands need a speech app / helmet Bluetooth") }
    }
    private fun build(): View {
        val roster = TTStore.list(host, "group_roster")
        val stops = TTStore.list(host, "group_stops")
        val hazards = TTStore.list(host, "group_hazards")
        return host.page(
            host.ui.title("Group Ride"),
            host.ui.card(
                host.ui.sectionLabel("JOIN CODE"),
                host.ui.text(code(), 40f, Palette.TEXT, Ui.Weight.BOLD),
                host.ui.text("Share this 4-character code. Live crew map needs riders online in Talk; no background GPS tracking here.", 13f, Palette.MUTED),
                host.ui.button("Invite riders", Ui.Btn.PRIMARY, 50) {
                    host.shareText("ThrottleTrail group ride", "Join my group ride. Code: ${code()}. Open ThrottleTrail → Group / Talk.")
                },
            ),
            grid(host,
                tile(host, R.drawable.ic_sec_message, "Talk") { host.showTalk() },
                tile(host, R.drawable.ic_sec_phone, "SOS") { showSosTest(host) },
                tile(host, R.drawable.ic_sec_gauge, "Helmet Voice") { voiceCommand() },
                tile(host, R.drawable.ic_tab_dash, "Dash") { host.showTab(MainActivity.Tab.LIVE) },
            ),
            host.ui.sectionLabel("RIDERS"),
            host.ui.listCard(
                *(if (roster.isEmpty()) listOf(host.ui.navRow("No riders added yet", "Add") { addItem("group_roster", "Add rider", "Name · lead / tail") })
                  else roster.map { r -> host.ui.navRow(r, "") { host.toast(r) } }).toTypedArray(),
                host.ui.navRow("Add rider", "+") { addItem("group_roster", "Add rider", "Name · lead / tail") },
            ),
            host.ui.sectionLabel("MIDWAY STOPS (EDITABLE)"),
            host.ui.listCard(
                *(if (stops.isEmpty()) listOf(host.ui.navRow("No stops yet", "Add") { addItem("group_stops", "Add stop", "Place · fuel / food / rest") })
                  else stops.map { s -> host.ui.navRow(s, "Maps") {
                      host.openUrl("https://www.google.com/maps/search/" + Uri.encode(s)) } }).toTypedArray(),
                host.ui.navRow("Add / edit stop", "+") { addItem("group_stops", "Add stop", "Place · fuel / food / rest") },
                host.ui.navRow("Clear stops", "") { TTStore.putList(host, "group_stops", mutableListOf()); host.showGroup() },
            ),
            host.ui.sectionLabel("ROAD HAZARDS"),
            host.ui.listCard(
                *(if (hazards.isEmpty()) listOf(host.ui.navRow("No hazards reported", "Report") { addItem("group_hazards", "Report hazard", "Pothole / gravel / animal · place") })
                  else hazards.map { h -> host.ui.navRow(h, "") { host.shareText("Road hazard", h) } }).toTypedArray(),
                host.ui.navRow("Report hazard", "+") { addItem("group_hazards", "Report hazard", "Pothole / gravel / animal · place") },
            ),
            host.ui.text("Tail rider: keep Talk open and call out gaps. Solo and group SOS are test-only until you approve live alerts.", 13f, Palette.MUTED),
        )
    }
}
