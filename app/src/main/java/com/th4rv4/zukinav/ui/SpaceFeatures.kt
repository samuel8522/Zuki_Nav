package com.th4rv4.zukinav.ui

import android.Manifest
import android.app.AlertDialog
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.view.View
import com.th4rv4.zukinav.fuel.FuelStore
import com.th4rv4.zukinav.trips.TripStore
import org.json.JSONObject
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.*

/**
 * ThrottleTrail Space features, local Android equivalents.
 * Space server actions (90) map to on-device storage (TTStore / TripStore /
 * FuelStore / backup zip) because a phone app has no Space database, blob
 * store, owner-email sender or same-origin relay. Server-only items and
 * their local equivalents are listed in STORMTRAIL.md. No floating Talk
 * overlay: Talk is reached from home / Explore / Talk screen only.
 */
object SpaceCalc {
    /** Weighted full-to-full mileage proof: 767 km / 25.70 L = 29.844 km/L. */
    fun mileage(totalKm: Double, totalLitres: Double): Double? =
        if (totalLitres > 0) totalKm / totalLitres else null
    /** Range = tank x mileage - km since full fill. 12 x 29.844 - 28 = 330 km. */
    fun rangeKm(tankLitres: Double, kmpl: Double, kmSinceFull: Double): Int =
        max(0.0, tankLitres * kmpl - kmSinceFull).roundToInt()
    fun petrolMoney(km: Double, kmpl: Double, pricePerLitre: Double): Double =
        if (kmpl > 0) km / kmpl * pricePerLitre else 0.0
    fun barsKm(bars: Int, litresPerBar: Double, kmpl: Double): Double = bars * litresPerBar * kmpl
}

private fun today(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
private fun nowStamp(): String = SimpleDateFormat("d MMM yyyy HH:mm", Locale.US).format(Date())

/** Generic local CRUD list (Space create-or-update/delete actions, on-device). */
class SpaceListScreen(
    host: MainActivity, private val title: String, private val key: String,
    private val hint1: String, private val hint2: String, private val note: String = "",
) : Screen(host) {
    override val view: View get() = build()
    private fun build(): View {
        val items = TTStore.list(host, key)
        var a = ""; var b = ""
        val views = ArrayList<View>()
        views += ui.title(title)
        if (note.isNotBlank()) views += ui.text(note, 13f, Palette.MUTED)
        views += ui.card(
            ui.input("", hint1) { a = it },
            ui.input("", hint2) { b = it },
            ui.button("Add", Ui.Btn.PRIMARY, 50) {
                if (a.isBlank()) { host.toast("Enter $hint1"); return@button }
                items.add(0, "${today()} · $a" + if (b.isNotBlank()) " · $b" else "")
                TTStore.putList(host, key, items); host.showSpaceList(title, key, hint1, hint2, note)
            },
        )
        if (key == "space_maintenance") views += ui.button("Load standard template (oil, chain, tyres, brakes, service, insurance, PUC)", Ui.Btn.SECONDARY, 52) {
            val tpl = listOf("Engine oil", "Chain clean/lube", "Tyres", "Brakes", "General service", "Insurance", "PUC")
                .filter { t -> items.none { it.contains(t, true) } }
            items.addAll(tpl.map { "${today()} · $it · set last-done ODO/date + interval" })
            TTStore.putList(host, key, items); host.showSpaceList(title, key, hint1, hint2, note)
        }
        views += if (items.isEmpty()) ui.card(ui.text("Nothing yet. Add the first entry above.", 14f, Palette.MUTED))
        else ui.listCard(*items.mapIndexed { i, item ->
            ui.navRow(item, "⋯") {
                AlertDialog.Builder(host, host.dialogTheme).setTitle(title).setMessage(item)
                    .setPositiveButton("Share") { _, _ -> host.shareText(title, item) }
                    .setNeutralButton(if (item.startsWith("✓")) "Mark not done" else "Mark done") { _, _ ->
                        items[i] = if (item.startsWith("✓ ")) item.removePrefix("✓ ") else "✓ $item"
                        TTStore.putList(host, key, items); host.showSpaceList(title, key, hint1, hint2, note)
                    }
                    .setNegativeButton("Delete") { _, _ ->
                        items.removeAt(i); TTStore.putList(host, key, items)
                        host.showSpaceList(title, key, hint1, hint2, note)
                    }.show()
            }
        }.toTypedArray())
        return host.page(*views.toTypedArray())
    }
}

/** Hub linking every Space feature area. */
class SpaceHubScreen(host: MainActivity) : Screen(host) {
    override val view: View get() = build()
    private fun build(): View {
        fun row(t: String, s: String, fn: () -> Unit) = ui.navRow(t, "›") { fn() }
        return host.page(
            ui.title("ThrottleTrail Space"),
            ui.text("All Space features, on this phone. Talk via home/Explore — no floating button.", 13f, Palette.MUTED),
            ui.listCard(
                row("Live GPS ride", "") { host.showLiveGps() },
                row("Route ideas", "") { host.showSpaceList("Route Ideas", "space_route_ideas", "Title / from → to", "Planned km / notes", "Rides to do someday, newest first.") },
                row("Checklist", "") { host.showSpaceList("Checklist", "space_checklist", "Group · item (documents/gear/bike/essentials)", "Note") },
                row("Planned stops", "") { host.showSpaceList("Planned Stops", "space_stops", "Stop name · kind (fuel/food/rest/stay/sightseeing/toll)", "Planned time / ODO / note") },
                row("Reservations", "") { host.showSpaceList("Reservations", "space_reservations", "Kind · title · place", "Date/time · cost ₹ · note") },
                row("Trip log / story", "") { host.showSpaceList("Trip Log", "space_trip_logs", "Log entry / story line", "ODO / time") },
                row("Receipts & bills", "") { host.showSpaceList("Receipts", "space_receipts", "Category · vendor · amount ₹", "Bill date · note (photo stays in gallery; attach via share)", "Space blob upload = local entry + gallery photo on this phone.") },
                row("Service history", "") { host.showSpaceList("Service History", "space_service", "Date · workshop · work done", "ODO · cost ₹ · parts qty×price · labour · next due", "Invoice photo: keep in gallery, note file/date here; confirm extracted fields before saving.") },
                row("Maintenance reminders", "") { host.showSpaceList("Maintenance", "space_maintenance", "Title", "Last ODO/date · interval km/days · next due") },
                row("Emergency contacts", "") { host.showSpaceList("Emergency Contacts", "space_contacts", "Name · relation", "Phone · note", "Stored only on this phone. SOS stays TEST; contacts are never auto-notified.") },
                row("Documents (masked)", "") { host.showDocuments() },
                row("Profile", "") { host.showProfile() },
                row("Weather & petrol price", "") { host.showWeatherPetrol() },
                row("Import / merge rides", "") { host.showImportMerge() },
                row("Parking location", "") { host.showParking() },
                row("Notifications", "") { host.showSpaceList("Notifications", "space_notifications", "Ride started/finished/destination", "Note") },
                row("SOS / crash test log", "") { host.showSpaceList("SOS Test Log", "space_crash", "Test / manual SOS (TEST only)", "Message — owner only, nothing auto-sent") },
                row("Layout & tab size", "") { host.showLayout() },
                row("Talk", "") { host.showTalk() },
                row("Storm Talk (Voice/Video/Data)", "") { host.showTrailTalk() },
            ),
        )
    }
}

/** Profile (Space getprofile/saveprofile) + calibration from real fills. */
class ProfileScreen(host: MainActivity) : Screen(host) {
    override val view: View get() = build()
    private fun build(): View {
        var name = TTStore.get(host, "profile_name"); var bike = TTStore.get(host, "profile_bike", "Suzuki V-Strom SX")
        var cc = TTStore.get(host, "profile_cc", "250"); var city = TTStore.get(host, "profile_city")
        var club = TTStore.get(host, "profile_club"); var tank = TTStore.get(host, "profile_tank", "12")
        val mileage = FuelStore.mileage(host)
        val lastFill = FuelStore.refills(host).lastOrNull { (it.amount ?: 0.0) > 0 && (it.litres ?: 0.0) > 0 }
        val price = lastFill?.let { it.amount!! / it.litres!! }
        return host.page(
            ui.title("Profile"),
            ui.card(
                ui.text("Mileage calibration: ${mileage.average?.let { "%.2f km/L".format(it) } ?: "needs two full fills"}" +
                    (price?.let { " · last petrol ₹%.2f/L".format(it) } ?: ""), 14f, Palette.TEXT),
                ui.input(name, "Rider name") { name = it },
                ui.input(bike, "Motorcycle") { bike = it },
                ui.input(cc, "Engine cc", numeric = true) { cc = it },
                ui.input(city, "Home city") { city = it },
                ui.input(club, "Club") { club = it },
                ui.input(tank, "Tank litres", decimal = true) { tank = it },
                ui.button("Save profile", Ui.Btn.PRIMARY, 50) {
                    TTStore.put(host, "profile_name", name); TTStore.put(host, "profile_bike", bike)
                    TTStore.put(host, "profile_cc", cc); TTStore.put(host, "profile_city", city)
                    TTStore.put(host, "profile_club", club); TTStore.put(host, "profile_tank", tank)
                    host.toast("Profile saved on this phone")
                },
            ),
        )
    }
}

/** Bike documents: expiry + number masked to last 4, tap to reveal/edit. Local only. */
class DocumentsScreen(host: MainActivity) : Screen(host) {
    override val view: View get() = build()
    private fun build(): View {
        val docs = listOf("Driving Licence", "RC", "Third-party insurance", "Own-damage insurance", "PUC")
        val rows = docs.map { doc ->
            val key = "doc_" + doc.lowercase(Locale.US).replace(Regex("[^a-z]"), "_")
            val expiry = TTStore.get(host, key + "_expiry"); val number = TTStore.get(host, key + "_number")
            val masked = if (number.isBlank()) "number not saved" else "••••" + number.takeLast(4)
            ui.navRow(doc, if (expiry.isBlank()) "set expiry" else expiry) {
                var e = expiry; var n = number
                val form = ui.vstack(10,
                    ui.text("Number: $masked (tap Reveal to show full)", 13f, Palette.MUTED),
                    ui.input(e, "Expiry YYYY-MM-DD") { e = it },
                    ui.input("", "Number (blank keeps saved)") { n = it },
                ).apply { setPadding(ui.dp(20), ui.dp(8), ui.dp(20), 0) }
                AlertDialog.Builder(host, host.dialogTheme).setTitle(doc).setView(form)
                    .setPositiveButton("Save") { _, _ ->
                        TTStore.put(host, key + "_expiry", e)
                        if (n.isNotBlank()) TTStore.put(host, key + "_number", n)
                        host.showDocuments()
                    }
                    .setNeutralButton("Reveal") { _, _ ->
                        AlertDialog.Builder(host, host.dialogTheme).setTitle(doc)
                            .setMessage(if (number.isBlank()) "No number saved" else number)
                            .setPositiveButton("Copy") { _, _ ->
                                val cm = host.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                                cm.setPrimaryClip(android.content.ClipData.newPlainText(doc, number)); host.toast("Copied")
                            }.setNegativeButton("Close", null).show()
                    }
                    .setNegativeButton("Cancel", null).show()
            }
        }
        return host.page(ui.title("Documents"), ui.text("Owner phone only. Numbers masked; never shared.", 13f, Palette.MUTED),
            ui.listCard(*rows.toTypedArray()))
    }
}

/** Layout: tab size 80–140% persisted per phone (Space tab resize). */
class LayoutScreen(host: MainActivity) : Screen(host) {
    override val view: View get() = build()
    private fun build(): View {
        val pct = TTStore.getInt(host, "tab_scale_pct", 100)
        fun set(p: Int) { TTStore.putInt(host, "tab_scale_pct", p.coerceIn(80, 140)); host.recreate() }
        return host.page(
            ui.title("Layout"),
            ui.card(
                ui.text("Tab size: $pct% (80–140%)", 16f, Palette.TEXT, Ui.Weight.BOLD),
                ui.hstack(10,
                    ui.button("− Smaller", Ui.Btn.SECONDARY, 52) { set(pct - 10) },
                    ui.button("+ Bigger", Ui.Btn.SECONDARY, 52) { set(pct + 10) },
                    weighted = true),
                ui.button("Reset 100%", Ui.Btn.SECONDARY, 52) { set(100) },
                ui.text("Most-used actions stay on top on Rides; last ride only on home; details on tap. No floating Talk button.", 13f, Palette.MUTED),
            ),
        )
    }
}

/** Parking singleton (Space save/getparkinglocation), local. */
class ParkingScreen(host: MainActivity) : Screen(host) {
    override val view: View get() = build()
    private fun build(): View {
        val saved = TTStore.get(host, "parking")
        return host.page(
            ui.title("Parking"),
            ui.card(
                ui.text(if (saved.isBlank()) "No parking spot saved yet." else saved, 15f, Palette.TEXT),
                ui.button("Save current GPS as parking", Ui.Btn.PRIMARY, 52) {
                    val loc = lastKnown(host)
                    if (loc == null) host.toast("No GPS fix yet — open Live GPS first")
                    else {
                        val odo = FuelStore.state(host).lastOdoKm; val bars = FuelStore.state(host).gaugeBars
                        TTStore.put(host, "parking", "%.6f, %.6f · %s · ODO %s · fuel bars %s".format(
                            loc.latitude, loc.longitude, nowStamp(), odo?.toString() ?: "—", bars?.toString() ?: "—"))
                        host.showParking()
                    }
                },
                ui.button("Walk back (Maps)", Ui.Btn.SECONDARY, 52) {
                    val coords = saved.substringBefore(" ·")
                    if (coords.contains(",")) host.openUrl("https://www.google.com/maps/dir/?api=1&destination=" + coords.replace(" ", "") + "&travelmode=walking")
                    else host.toast("Save parking first")
                },
            ),
        )
    }
}

fun lastKnown(host: MainActivity): Location? {
    if (host.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) return null
    val lm = host.getSystemService(LocationManager::class.java) ?: return null
    return try {
        listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
            .mapNotNull { lm.getLastKnownLocation(it) }.maxByOrNull { it.time }
    } catch (_: Exception) { null }
}

/** Weather (Open-Meteo, no key) + petrol price (last receipt fallback, labelled). */
class WeatherPetrolScreen(host: MainActivity) : Screen(host) {
    override val view: View get() = build()
    private fun build(): View {
        val loc = lastKnown(host)
        var lat = loc?.latitude?.toString() ?: ""; var lon = loc?.longitude?.toString() ?: ""
        var city = TTStore.get(host, "profile_city")
        val out = ui.text("Tap Get weather. Petrol price below is your last fill price unless you enter today's.", 14f, Palette.MUTED)
        val lastFill = FuelStore.refills(host).lastOrNull { (it.amount ?: 0.0) > 0 && (it.litres ?: 0.0) > 0 }
        val receiptPrice = lastFill?.let { it.amount!! / it.litres!! }
        var manualPrice = TTStore.get(host, "petrol_price_manual")
        return host.page(
            ui.title("Weather & Petrol"),
            ui.card(
                ui.input(lat, "Latitude", decimal = true) { lat = it },
                ui.input(lon, "Longitude", decimal = true) { lon = it },
                ui.button("Get weather (Open-Meteo)", Ui.Btn.PRIMARY, 52) {
                    val la = lat.toDoubleOrNull(); val lo = lon.toDoubleOrNull()
                    if (la == null || lo == null) { host.toast("Enter latitude/longitude or allow location"); return@button }
                    out.text = "Fetching…"
                    Thread {
                        val txt = try {
                            val url = "https://api.open-meteo.com/v1/forecast?latitude=$la&longitude=$lo&current=temperature_2m,relative_humidity_2m,weather_code,wind_speed_10m"
                            val j = JSONObject(URL(url).readText()).getJSONObject("current")
                            "Now: ${j.optDouble("temperature_2m")}°C · humidity ${j.optInt("relative_humidity_2m")}% · wind ${j.optDouble("wind_speed_10m")} km/h · code ${j.optInt("weather_code")} (Open-Meteo, ${j.optString("time")})"
                        } catch (e: Exception) { "Weather unavailable offline: ${e.message}" }
                        host.runOnUiThread { out.text = txt }
                    }.start()
                },
                out,
            ),
            ui.card(
                ui.text("Petrol: " + (manualPrice.toDoubleOrNull()?.let { "₹%.2f/L (entered by you)".format(it) }
                    ?: receiptPrice?.let { "₹%.2f/L (last fill receipt fallback)".format(it) } ?: "no fill price yet"), 15f, Palette.TEXT),
                ui.input(city, "City for price search") { city = it },
                ui.input(manualPrice, "Today's ₹/L (optional)", decimal = true) { manualPrice = it },
                ui.button("Save price / search today's price", Ui.Btn.SECONDARY, 52) {
                    TTStore.put(host, "petrol_price_manual", manualPrice)
                    host.openUrl("https://www.google.com/search?q=" + java.net.URLEncoder.encode("petrol price today $city per litre", "UTF-8"))
                },
            ),
        )
    }
}

/** Live GPS ride: start/pause/resume/finish, segments, GPX export, recovery. */
class LiveGpsScreen(host: MainActivity) : Screen(host), LocationListener {
    override val view: View get() = build()
    private var recording = false; private var paused = false
    private var last: Location? = null; private var distKm = 0.0; private var maxKmh = 0.0
    private var movingS = 0L; private var stoppedS = 0L; private var lastAt = 0L
    private val points = ArrayList<String>() // lat,lon,epochMs,kmh,alt
    private var status: android.widget.TextView? = null
    private var destination = TTStore.get(host, "live_destination")

    private fun build(): View {
        // Recovery: restore an unfinished recording after reload/recreate.
        if (points.isEmpty()) {
            val saved = TTStore.list(host, "live_track")
            if (saved.isNotEmpty()) { points.addAll(saved); distKm = TTStore.get(host, "live_dist").toDoubleOrNull() ?: 0.0 }
        }
        val st = ui.text(statusText(), 15f, Palette.TEXT); status = st
        var dest = destination
        return host.page(
            ui.title("Live GPS Ride"),
            ui.card(
                st,
                ui.input(dest, "Destination") { dest = it },
                ui.hstack(10,
                    ui.button("Start", Ui.Btn.PRIMARY, 56) { start(dest) },
                    ui.button("Pause", Ui.Btn.SECONDARY, 56) { pause() },
                    ui.button("Resume", Ui.Btn.SECONDARY, 56) { resume() },
                    weighted = true),
                ui.button("Finish ride", Ui.Btn.DANGER, 56) { finish() },
                ui.hstack(10,
                    ui.button("Log stop", Ui.Btn.SECONDARY, 52) { logStop() },
                    ui.button("Talk", Ui.Btn.SECONDARY, 52) { host.showTalk() },
                    ui.button("SOS test", Ui.Btn.DANGER, 52) { showSosTest(host) },
                    weighted = true),
                ui.button("Export GPX (share)", Ui.Btn.SECONDARY, 52) { host.shareText("ThrottleTrail GPX", gpx()) },
                ui.button("Open destination in Maps", Ui.Btn.SECONDARY, 52) {
                    if (dest.isBlank()) host.toast("Enter destination")
                    else host.openUrl("https://www.google.com/maps/dir/?api=1&destination=" + java.net.URLEncoder.encode(dest, "UTF-8") + "&travelmode=driving")
                },
                ui.text("GPS distance is separate from dash ODO. Poor-accuracy/jump points add no distance. Talk via this button/home — no floating overlay.", 12f, Palette.MUTED),
            ),
        )
    }
    private fun statusText(): String =
        "${if (recording) if (paused) "Paused" else "Recording" else "Not recording"} · %.2f km GPS · max %.0f km/h · moving %dm · stopped %dm · %d points".format(
            distKm, maxKmh, movingS / 60, stoppedS / 60, points.size)
    private fun refresh() { status?.text = statusText() }
    private fun start(dest: String) {
        destination = dest; TTStore.put(host, "live_destination", dest)
        if (host.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            host.requestPermissions(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION), 114); host.toast("Allow location, then Start again"); return
        }
        recording = true; paused = false; last = null; lastAt = System.currentTimeMillis()
        val lm = host.getSystemService(LocationManager::class.java)
        try { lm?.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 3f, this) } catch (_: Exception) {}
        notify("Ride started"); refresh()
    }
    private fun pause() { if (recording) { paused = true; points.add("SEGMENT"); persist(); refresh() } }
    private fun resume() { if (recording) { paused = false; last = null; lastAt = System.currentTimeMillis(); refresh() } }
    private fun finish() {
        recording = false; paused = false
        try { host.getSystemService(LocationManager::class.java)?.removeUpdates(this) } catch (_: Exception) {}
        val summary = "GPS ride ${today()} · %.2f km · max %.0f km/h · to ${destination.ifBlank { "—" }}".format(distKm, maxKmh)
        val logs = TTStore.list(host, "space_trip_logs"); logs.add(0, summary); TTStore.putList(host, "space_trip_logs", logs)
        notify("Ride finished: $summary")
        // Parking on ride end.
        last?.let { TTStore.put(host, "parking", "%.6f, %.6f · %s".format(it.latitude, it.longitude, nowStamp())) }
        host.toast("Ride saved to Trip Log"); refresh()
    }
    private fun logStop() {
        val kinds = arrayOf("Fuel", "Food/tea", "Rest", "Stay", "Sightseeing", "Toll")
        AlertDialog.Builder(host, host.dialogTheme).setTitle("Live stop").setItems(kinds) { _, i ->
            val loc = last ?: lastKnown(host)
            val entry = "${nowStamp()} · ${kinds[i]}" + (loc?.let { " · %.5f,%.5f".format(it.latitude, it.longitude) } ?: "")
            val stops = TTStore.list(host, "space_stops"); stops.add(0, entry); TTStore.putList(host, "space_stops", stops)
            host.toast("Stop logged")
        }.show()
    }
    private fun notify(text: String) {
        val n = TTStore.list(host, "space_notifications"); n.add(0, "${nowStamp()} · $text"); TTStore.putList(host, "space_notifications", n)
    }
    private fun persist() { TTStore.putList(host, "live_track", points); TTStore.put(host, "live_dist", distKm.toString()) }
    override fun onLocationChanged(loc: Location) {
        if (!recording || paused) return
        val now = System.currentTimeMillis()
        val kmh = if (loc.hasSpeed()) loc.speed * 3.6 else 0.0
        if (kmh > maxKmh) maxKmh = kmh
        val prev = last
        if (prev != null && (!loc.hasAccuracy() || loc.accuracy <= 50f)) {
            val d = prev.distanceTo(loc) / 1000.0
            val dtH = (now - lastAt) / 3600000.0
            if (d < 0.5 && (dtH <= 0 || d / dtH < 200)) distKm += d // impossible jumps add nothing
        }
        val dtS = if (lastAt == 0L) 0 else (now - lastAt) / 1000
        if (kmh >= 3) movingS += dtS else stoppedS += dtS
        last = loc; lastAt = now
        points.add("${loc.latitude},${loc.longitude},$now,${"%.1f".format(kmh)},${if (loc.hasAltitude()) loc.altitude else 0.0}")
        if (points.size % 10 == 0) persist()
        refresh()
    }
    @Deprecated("deprecated") override fun onStatusChanged(p: String?, s: Int, e: android.os.Bundle?) {}
    override fun onProviderEnabled(p: String) {}
    override fun onProviderDisabled(p: String) {}
    private fun gpx(): String {
        val sb = StringBuilder("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<gpx version=\"1.1\" creator=\"StormTrail\"><trk><name>Live ride</name>")
        var segOpen = false
        for (p in points) {
            if (p == "SEGMENT") { if (segOpen) { sb.append("</trkseg>"); segOpen = false }; continue }
            val f = p.split(","); if (f.size < 5) continue
            if (!segOpen) { sb.append("<trkseg>"); segOpen = true }
            val time = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
                timeZone = java.util.TimeZone.getTimeZone("UTC")
            }.format(Date(f[2].toLongOrNull() ?: 0L))
            sb.append("<trkpt lat=\"${f[0]}\" lon=\"${f[1]}\"><ele>${f[4]}</ele><time>$time</time></trkpt>")
        }
        if (segOpen) sb.append("</trkseg>")
        return sb.append("</trk></gpx>").toString()
    }
}

/** Import centre (paste GPX/KML/CSV/JSON/Maps link, preview+dedupe) + merge preview. */
class ImportMergeScreen(host: MainActivity) : Screen(host) {
    override val view: View get() = build()
    private fun build(): View {
        var text = ""; var title = ""
        val preview = ui.text("Paste GPX/KML/CSV/JSON or a Maps link, tap Preview, then Save. Duplicates (same title) are skipped.", 13f, Palette.MUTED)
        val trips = TripStore.all(host)
        return host.page(
            ui.title("Import / Merge"),
            ui.card(
                ui.input("", "Trip title") { title = it },
                ui.input("", "Paste GPX / KML / CSV / JSON / Maps link") { text = it },
                ui.button("Preview", Ui.Btn.SECONDARY, 52) {
                    val pts = Regex("""lat="([-\d.]+)"\s+lon="([-\d.]+)"""").findAll(text).count() +
                        Regex("""<coordinates>([^<]+)</coordinates>""").findAll(text).count()
                    val lines = text.lines().count { it.isNotBlank() }
                    preview.text = "Preview: $lines lines · $pts track/coordinate points · ${text.length} chars. Nothing saved yet."
                },
                preview,
                ui.button("Save as planned ride / route idea", Ui.Btn.PRIMARY, 52) {
                    if (title.isBlank() || text.isBlank()) { host.toast("Enter title and paste data"); return@button }
                    val ideas = TTStore.list(host, "space_route_ideas")
                    if (ideas.any { it.contains(title, true) }) { host.toast("Duplicate skipped"); return@button }
                    val pts = Regex("""lat="""").findAll(text).count()
                    ideas.add(0, "${today()} · $title · imported ($pts points, ${text.length} chars)")
                    TTStore.putList(host, "space_route_ideas", ideas)
                    // Keep raw import locally for later GPX use (capped).
                    TTStore.put(host, "import_raw_" + title.lowercase(Locale.US).replace(Regex("[^a-z0-9]"), "_"), text.take(500_000))
                    host.toast("Saved planned ride")
                },
                ui.text("Backup zip import/export + Drive auto-export: Settings → Backup & Drive Export (restore preview is Android's picker; export replaces with date-named zip).", 12f, Palette.MUTED),
            ),
            ui.card(
                ui.text("Merge rides", 16f, Palette.TEXT, Ui.Weight.BOLD),
                ui.text(if (trips.size < 2) "Need at least two saved rides to merge."
                    else "Preview: merge newest into previous — ODO span ${trips[1].startOdo}→${trips[0].endOdo}, distance %.1f km. Everything moves to the earlier ride.".format(trips[0].distanceKm + trips[1].distanceKm), 13f, Palette.MUTED),
                ui.button("Merge two newest rides", Ui.Btn.SECONDARY, 52) {
                    if (trips.size < 2) { host.toast("Need two rides"); return@button }
                    AlertDialog.Builder(host, host.dialogTheme).setTitle("Merge rides?")
                        .setMessage("Merge the two newest rides into the earlier one? This removes the later entry.")
                        .setPositiveButton("Merge") { _, _ ->
                            val ok = TripStore.mergeWithNext(host, trips[1].start) != null
                            host.toast(if (ok) "Merged" else "Could not merge"); host.showImportMerge()
                        }.setNegativeButton("Cancel", null).show()
                },
            ),
        )
    }
}
