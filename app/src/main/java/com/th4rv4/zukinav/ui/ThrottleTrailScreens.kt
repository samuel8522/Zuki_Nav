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

    private fun build(): View {
        val plan = TTStore.get(host, "plan")
        return host.page(
            host.ui.title("Explore"),
            host.ui.text("StormTrail · Suzuki V-Strom SX 250", 13f, Palette.MUTED),
            grid(host,
                tile(host, R.drawable.ic_sec_message, "Talk") { host.showTalk() },
                tile(host, R.drawable.ic_tt_talk, "Storm Talk") { host.showTrailTalk() },
                tile(host, R.drawable.ic_globe, "Space") { host.showSpaceHub() },
                tile(host, R.drawable.ic_sec_route, "Live GPS") { host.showLiveGps() },
                tile(host, R.drawable.ic_tab_dash, "Cluster Dash") { host.showTab(MainActivity.Tab.LIVE) },
                tile(host, R.drawable.ic_sec_route, "Plan Trip") { planTrip() },
                tile(host, R.drawable.ic_sec_phone, "SOS Test") { showSosTest(host) },
                tile(host, R.drawable.ic_fuel, "Petrol Nearby") { maps("petrol pump near me") },
                tile(host, R.drawable.ic_sec_wrench, "Service Nearby") { maps("motorcycle service near me") },
                tile(host, R.drawable.ic_globe, "Food Nearby") { maps("restaurant near me") },
                tile(host, R.drawable.ic_heart, "Expenses") { host.showExpenses() },
                tile(host, R.drawable.ic_sec_gauge, "Speedo") { host.showSpeedo() },
                tile(host, R.drawable.ic_tab_trips, "Group") { host.showGroup() },
                tile(host, R.drawable.ic_sec_route, "Memories") { host.showMemories() },
                tile(host, R.drawable.ic_globe, "AI") { host.showAi() },
                tile(host, R.drawable.ic_sec_gauge, "Helmet Voice") { host.showHelmet() },
                tile(host, R.drawable.ic_heart, "Music") { showMusic(host) },
                tile(host, R.drawable.ic_sec_wrench, "Help") { host.showHelp() },
            ),
            if (plan.isNotBlank()) host.ui.card(
                host.ui.sectionLabel("PLANNED TRIP"),
                host.ui.text(plan, 16f, Palette.TEXT, Ui.Weight.MEDIUM),
                host.ui.button("Open in Maps", Ui.Btn.SECONDARY, 48) { planTrip() },
            ) else host.ui.card(
                host.ui.text("Create Ride / Invite Friend", 16f, Palette.TEXT, Ui.Weight.BOLD),
                host.ui.button("Invite a rider", Ui.Btn.PRIMARY, 50) {
                    var c = com.th4rv4.zukinav.talk.TalkCodes.normalize(TTStore.get(host, "group_code"))
                    if (!com.th4rv4.zukinav.talk.TalkCodes.isValid(c)) {
                        c = com.th4rv4.zukinav.talk.TalkCodes.generate()
                        TTStore.put(host, "group_code", c)
                    }
                    host.shareText("ThrottleTrail group ride",
                        com.th4rv4.zukinav.talk.TalkCodes.inviteText(c, group = true))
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
                host.ui.navRow("Music controls", "Play / pause / next") { showMusic(host) },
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
    private var rawRoll = 0f            // fused live lean, calibration applied
    private var gravityRoll = 0f        // roll from gravity vector alone
    private var gyroRateDegS = 0.0      // roll rate about forward axis (portrait mount)
    private var lastFilterNs = 0L
    private var lastRefreshMs = 0L
    private val leanFilter = com.th4rv4.zukinav.motion.LeanFilter()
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
                    TTStore.putFloat(host, "lean_zero", gravityRoll)
                    leanFilter.calibrationDeg = gravityRoll.toDouble()
                    leanFilter.reset()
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
        val lean = rawRoll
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
        leanFilter.calibrationDeg = TTStore.getFloat(host, "lean_zero", 0f).toDouble()
        leanFilter.reset(); lastFilterNs = 0
        sensorManager.getDefaultSensor(Sensor.TYPE_GRAVITY)?.let {
            sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME)
        } ?: sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)?.let {
            sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME)
        }
        sensorManager.getDefaultSensor(Sensor.TYPE_GYROSCOPE)?.let {
            sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME)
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
        // Complementary fusion: gyro carries fast lean changes, gravity
        // vector pulls drift back. Portrait, screen facing the rider, so
        // gyro -z is roll rate about forward axis (right lean positive).
        when (event.sensor.type) {
            Sensor.TYPE_GYROSCOPE -> gyroRateDegS = -Math.toDegrees(event.values[2].toDouble()) // clockwise (right lean) is -z
            else -> {
                val x = event.values[0]; val y = event.values[1]
                gravityRoll = Math.toDegrees(atan2(-x.toDouble(), y.toDouble())).toFloat() // right lean: gravity x<0
            }
        }
        val dt = if (lastFilterNs == 0L) 0.0 else (event.timestamp - lastFilterNs) / 1e9
        lastFilterNs = event.timestamp
        rawRoll = leanFilter.update(gyroRateDegS, gravityRoll.toDouble(), dt).toFloat()
        val now = android.os.SystemClock.elapsedRealtime()
        if (now - lastRefreshMs >= 100) { lastRefreshMs = now; refresh() }   // live ~10 Hz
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
        ui.button("● Start ride (GPS)", Ui.Btn.PRIMARY, 56) { host.showLiveGps() },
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
            ui.navRow("ThrottleTrail Space features", "›") { host.showSpaceHub() },
        ),
    )
}

