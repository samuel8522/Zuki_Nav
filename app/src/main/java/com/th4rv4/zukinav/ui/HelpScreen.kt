package com.th4rv4.zukinav.ui

import android.app.AlertDialog
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView

/**
 * Help: V-Strom SX owner-manual guidance in original wording, with original
 * vector artwork drawn in code (no manual images, no embedded PDF).
 * Topics summarise the manual sections named on each card; the full manual
 * opens from the button at the top. Safety-critical work stays with a dealer.
 */
data class HelpTopic(
    val category: String, val art: String, val title: String, val summary: String,
    val checks: List<String>, val steps: List<String>, val dealer: String, val manual: String,
)

object HelpData {
    const val MANUAL_URL = "https://mc.suzuki.com.ph/wp-content/uploads/2023/11/DS250-V-Strom-250SX.pdf"
    val categories = listOf("All", "Failure", "Maintenance", "Suggestion")
    val topics = listOf(
HelpTopic("Failure","bolt","Bike won't start — no crank","Starter silent or only a click when you press the button.",listOf("Kill switch in RUN","Side stand up / neutral light on","Clutch pulled if in gear","Battery terminals tight, no white corrosion"),listOf("Turn key on and watch dash lights — dim lights mean weak battery","Try neutral + clutch + stand up together","Check main fuse near battery","Jump-start only from a 12 V source, then ride 30+ min"),"Repeated clicking, burnt smell, or fuse blows again — dealer / auto electrician.","Troubleshooting"),
HelpTopic("Failure","battery","Battery dead / weak","Slow crank, dash resets, clock losing time.",listOf("Age of battery (3–4 yrs is typical life)","Loose or corroded terminals","Accessories left on","Short trips only, never fully charging"),listOf("Clean and tighten terminals","Charge with a motorcycle smart charger, not a car fast charger","Check charging voltage ~13.5–14.5 V at 5,000 rpm if you have a meter"),"Voltage stays low while running — charging system fault, dealer.","Inspection & Maintenance — Battery"),
HelpTopic("Failure","fuel","Cranks but engine won't fire","Starter spins well, engine never catches.",listOf("Fuel in tank (bars can mislead on a slope)","Kill switch","Side-stand switch stuck with mud","Fuel pump prime sound at key-on"),listOf("Listen for 2-second pump whine at key-on","Open/close fuel cap to rule out tank vacuum","Cycle key off-on twice, then crank max 5 seconds"),"No pump sound or strong fuel smell — dealer, do not keep cranking.","Troubleshooting"),
HelpTopic("Failure","thermo","Engine overheating / temp warning","Temperature bars climb, warning light, power feels flat.",listOf("Oil level low","Oil cooler fins blocked with mud/leaves","Long idling in traffic","Wrong / old engine oil"),listOf("Stop in shade, engine off, let it cool fully","Check oil level on level ground","Clear cooler fins gently, never pressure-wash close"),"Warning returns quickly or oil looks milky — dealer before riding further.","Troubleshooting / Inspection"),
HelpTopic("Failure","gauge","FI / check-engine light on","Orange FI lamp stays on after starting.",listOf("Recent fuel fill / water in fuel","Loose battery terminal","Sensor connector disturbed during wash"),listOf("Note if bike runs normally or misfires","Restart once after 1 minute","Avoid high rpm until checked"),"Light + misfire, stalling or no-start — dealer scan tool needed. Do not ignore.","Controls & Equipment — Instruments"),
HelpTopic("Failure","brake","ABS light stays on","ABS lamp does not go out after moving off.",listOf("Wheel-speed sensor ring dirty / bent","Low battery voltage","Recent tyre change, wrong size"),listOf("Clean sensor ring and sensor tip gently","Check tyre sizes match stock","Ride slowly straight — lamp should clear"),"Lamp stays on = ABS off (normal braking remains). Dealer check soon.","Controls & Equipment — ABS"),
HelpTopic("Failure","tyre","Puncture on the road","Steering heavy, rear feels loose, visible nail.",listOf("Which wheel","How fast air is leaving","Rim damage"),listOf("Slow down gently, no sudden braking","Tubeless plug kit for tread punctures only, never sidewall","Inflate and ride slow to a tyre shop for internal patch check"),"Sidewall cut, bent rim or big tear — do not ride, call for help.","Troubleshooting — Tyres"),
HelpTopic("Failure","chain","Chain noise / jerking","Slapping sound, snatchy throttle at low speed.",listOf("Chain slack too much or tight spots","Dry / rusty links","Worn sprocket teeth (hooked)"),listOf("Lube warm chain, wipe excess","Adjust slack to manual range on side stand, check tightest point","Replace chain + both sprockets as a set when worn"),"Kinked links that won't free up — replace, a snapped chain can lock the wheel.","Inspection & Maintenance — Drive Chain"),
HelpTopic("Failure","brake","Brake lever feels spongy","Lever travels far, braking weak.",listOf("Air in line","Old brake fluid (absorbs water)","Worn pads","Fluid leak at caliper / hose"),listOf("Check fluid level and colour — dark = change","Inspect hoses and caliper for wetness","Do not ride fast until firm again"),"Any leak or lever touches grip — dealer, brake bleeding is safety work.","Inspection & Maintenance — Brakes"),
HelpTopic("Failure","wrench","Clutch slipping / hard gears","Rev rises but speed doesn't; neutral hard to find.",listOf("Clutch cable free play gone","Wrong oil (car oil with friction modifiers)","Worn clutch plates"),listOf("Set cable free play at lever per manual","Use motorcycle oil JASO MA/MA2 only","Check gear lever linkage tight"),"Slip continues after adjustment — clutch plates, dealer.","Inspection & Maintenance — Clutch"),
HelpTopic("Failure","road","Vibration at speed","Buzz in bars/pegs that grows with speed.",listOf("Tyre pressure low","Wheel balance / bent rim","Loose engine / crash-guard bolts","Chain tight spot"),listOf("Set pressures cold: 22 PSI front / 29 PSI rear (solo, per app spec — confirm sticker)","Check for lost balance weights","Torque-check visible bolts"),"Wobble (not just buzz) — stop and inspect tyre/steering before riding.","Inspection & Maintenance — Tyres"),
HelpTopic("Failure","fuel","Fuel smell / leak","Petrol smell parked, wet patch under bike.",listOf("Overflow after brim fill in sun","Cap seal","Hose / injector leak"),listOf("Park away from ignition sources","Wipe dry and watch where wetness returns","Do not start if dripping near hot engine"),"Any steady drip — dealer / tow. Fire risk first, pride later.","Safety Information — Fuel"),
HelpTopic("Failure","bolt","Headlamp / electrical dead","Lamp, horn or indicators stop working.",listOf("Fuse","Bulb/LED unit","Connector corrosion","Recent accessory wiring"),listOf("Check fuse box first, replace same rating only","Inspect connectors for green corrosion","Disconnect added accessories to isolate"),"Fuse blows repeatedly — short circuit, auto electrician.","Troubleshooting — Electrical"),
HelpTopic("Failure","gauge","Dash Bluetooth won't connect","StormTrail / Ride Connect can't see the cluster.",listOf("Bluetooth + location permission","Another phone already paired","Dash in pairing mode"),listOf("Forget old pairing on phone, re-pair fresh","Keep phone near dash, engine on","Restart phone Bluetooth"),"Connects then drops constantly — try second phone to isolate dash vs phone.","Controls & Equipment — Bluetooth"),
HelpTopic("Failure","oil","Oil leak / low oil","Spots under engine, level dropping.",listOf("Drain bolt washer","Oil filter seal","Overfilled oil foaming out breather"),listOf("Check level upright, warm engine, wait 3 min","Clean area, short ride, re-inspect source","Top up same grade only"),"Level below minimum or leak near rear tyre — do not ride, dealer.","Inspection & Maintenance — Engine Oil"),
HelpTopic("Failure","spark","Engine misfire / jerking","Cuts, pops, hesitates under throttle.",listOf("Old fuel / water","Dirty air filter","Worn spark plug","Loose plug cap"),listOf("Fresh fuel from busy pump","Inspect air filter","Check plug cap pushed fully home"),"Misfire + FI light or stalling in traffic — dealer.","Troubleshooting"),
HelpTopic("Maintenance","wrench","Service schedule","First service 1,000 km, then every 5,000 km / 6 months (confirm manual table).",listOf("ODO vs last service in Garage tab","Time since last service even if km low"),listOf("Book before long tours, not after","Keep bills — warranty and resale both like paper","Log every service in StormTrail Garage"),"Missed services can affect warranty — dealer record matters.","Inspection & Maintenance — Schedule"),
HelpTopic("Maintenance","oil","Engine oil & filter","Oil-cooled 249 cc single — oil is also coolant. Grade per manual (typically 10W-40 JASO MA).",listOf("Level between marks","Colour dark + gritty feel","Km since change"),listOf("Warm engine, drain fully, new crush washer","Replace filter at manual interval","Recheck level after short idle + settle"),"Metal flakes in drained oil — dealer inspection.","Inspection & Maintenance — Engine Oil"),
HelpTopic("Maintenance","chain","Chain clean, lube, adjust","Every ~500–1,000 km, sooner after rain/dust.",listOf("Slack at tightest point","Rust / dry rollers","Sprocket teeth shape"),listOf("Clean with chain cleaner + soft brush, no petrol soak on O-rings","Lube inner run of warm chain","Adjust both sides evenly, align marks"),"Red dust from links = internal wear, plan replacement.","Inspection & Maintenance — Drive Chain"),
HelpTopic("Maintenance","tyre","Tyre pressure & wear","Cold pressures: 22 PSI front / 29 PSI rear solo (check swingarm sticker).",listOf("Pressure weekly, cold","Tread depth + cracks","Cuts, nails, uneven wear"),listOf("Use your own gauge — pump gauges lie","Add pressure for pillion/luggage per sticker","Replace at wear bars, age-cracked tyres too"),"Bulge or sidewall damage — replace immediately.","Inspection & Maintenance — Tyres"),
HelpTopic("Maintenance","brake","Brake pads & fluid","Pads wear faster in city / hills. Fluid every ~2 years.",listOf("Pad thickness vs wear groove","Fluid level + colour","Disc scoring"),listOf("Inspect both pads, inner wears faster","DOT fluid per reservoir cap marking only","Bed new pads gently first 100 km"),"Metal-on-metal sound — stop riding, disc damage follows.","Inspection & Maintenance — Brakes"),
HelpTopic("Maintenance","spark","Air filter & spark plug","Dusty roads shorten filter life a lot.",listOf("Filter clogged / oil-soaked","Plug gap + colour (tan = healthy)"),listOf("Tap/blow filter from clean side, replace if torn","Torque plug correctly — aluminium head threads strip easily"),"Black sooty plug repeatedly — fuelling issue, dealer.","Inspection & Maintenance"),
HelpTopic("Maintenance","battery","Battery care","Keep terminals clean, charge if parked 2+ weeks.",listOf("Terminal corrosion","Resting voltage ~12.6 V full","Loose strap"),listOf("Petroleum jelly thin layer after tightening","Smart charger maintainer for storage","Disconnect negative first, reconnect last"),"Swollen case or rotten-egg smell — replace, ventilate.","Inspection & Maintenance — Battery"),
HelpTopic("Maintenance","wrench","Cables, levers, bolts","Throttle/clutch cables and fasteners loosen with vibration.",listOf("Throttle snap-back free","Clutch free play","Axle, caliper, guard bolts"),listOf("Lube cables if gritty, replace if strands fray","Grease lever pivots","Torque critical bolts to manual values"),"Throttle doesn't snap shut — do not ride until fixed.","Inspection & Maintenance"),
HelpTopic("Maintenance","shield","Washing & chain after rain","Mud hides leaks and eats chains.",listOf("Cooler fins","Chain rust starting","Connector water"),listOf("Gentle water, no pressure jet at bearings/seals","Lube chain after every wet ride","Dry brakes with light use after wash"),"Electrical faults after wash — dry connectors, check fuses.","Storage & Cleaning"),
HelpTopic("Maintenance","shield","Storage / parked long","Fuel, battery and tyres suffer first.",listOf("Fuel age (weeks)","Battery charge","Tyre flat spots"),listOf("Full tank + stabiliser if months","Battery maintainer or disconnect","Centre stand / move bike weekly, pressures up"),"Returning after months: oil, brakes, tyres check before first fast ride.","Storage Procedure"),
HelpTopic("Maintenance","road","Break-in (new engine)","First 1,600 km shape engine life.",listOf("Vary rpm, avoid lugging","No full throttle early","First service on time"),listOf("Follow manual rpm guidance per phase","Warm up gently, cool-down idle briefly","Change oil at 1,000 km service without fail"),"Skipping first service = warranty risk.","Safety / Break-in Information"),
HelpTopic("Suggestion","shield","Pre-ride 2-minute check","Tyres, brakes, chain, lights, leaks, fuel.",listOf("Pressure by thumb is not a check — gauge weekly","Lever feel","Chain slack glance"),listOf("Walk one circle: front tyre → brake → engine leaks → chain → rear tyre → lights","Fix small things at home, not on highway"),"Anything safety-related odd — delay departure, inspect.","Safety Information"),
HelpTopic("Suggestion","road","Touring spares kit","Puncture kit, mini pump, fuses, cable ties, tape, basic tools.",listOf("Plug kit strips fresh","Pump tested at home","Spare fuses correct ratings"),listOf("Pack under seat / tank bag, not deep in luggage","Carry chain lube small can on multi-day rides","Offline maps + emergency contact card"),"Kit you never tested is decoration — practise plug on old tyre.","Consumer Information"),
HelpTopic("Suggestion","fuel","Better mileage habits","Smooth throttle beats any additive.",listOf("Tyre pressure","Chain lube","Air filter","Load / windscreen drag"),listOf("Shift early, steady speed, anticipate braking","Full-to-full fills to measure real km/L in StormTrail","Busy petrol pumps, morning fills"),"Sudden mileage drop = check filter, plug, brakes dragging.","Safety / Fuel Guidelines"),
HelpTopic("Suggestion","thermo","Hot-day & traffic riding","Oil-cooled engine hates long idling.",listOf("Temp bars","Oil level before city days","Cooler fins clean"),listOf("Keep moving air flowing where safe","Switch off at long signals","Hydrate — rider overheats before bike does"),"Temp warning — stop, shade, cool fully.","Troubleshooting"),
HelpTopic("Suggestion","road","Rain riding","Grip drops, visibility drops faster.",listOf("Tyre tread","Visor clean + anti-fog","Rain gear reachable"),listOf("Slow, double following distance, gentle inputs","Avoid painted lines / metal covers leaned over","Brake earlier, mostly rear first touch"),"Standing water / aquaplaning feel — slow right down, straight line.","Safety Information — Riding"),
HelpTopic("Suggestion","bolt","Night riding","See and be seen.",listOf("Headlamp aim","Tail/indicator bulbs","Reflective gear"),listOf("Aim beam with rider weight on bike","Clean lamp lens","Aux lights aimed low, not blinding others"),"Flickering lamp — connector/fuse check before tour.","Controls & Equipment"),
HelpTopic("Suggestion","wrench","Pillion & luggage setup","Weight changes braking and steering.",listOf("Rear pressure up per sticker","Suspension preload","Load balanced, low"),listOf("Brief pillion: lean with bike, feet on pegs at stops","Heavy items low and central","Test braking distance first km"),"Wobble with load — redistribute, slow down.","Safety — Loading"),
HelpTopic("Suggestion","shield","Emergency readiness","Documents, contacts, SOS test in StormTrail.",listOf("RC, insurance, DL, PUC copies in app","Emergency contact saved","Phone charged"),listOf("Keep paper copies too — phones die","Share live location on long rides","Know nearest hospital on route"),"Crash: people first, bike later. Call 112 in India.","Consumer Information"),
HelpTopic("Suggestion","gauge","Use StormTrail data","Range, lean, thermals and fuel logs spot problems early.",listOf("Range Left vs fuel bars","Engine temp trend","Mileage drop trend"),listOf("Log every fill full-to-full","Export backup to Drive after trips","Review thermals after hill rides"),"Data disagrees with dash — trust dash, report bug.","StormTrail Help")
    )
    fun search(query: String, category: String): List<HelpTopic> {
        val q = query.trim().lowercase()
        return topics.filter { t ->
            (category == "All" || t.category == category) &&
            (q.isEmpty() || (t.title + " " + t.summary + " " + t.checks.joinToString(" ") + " " + t.steps.joinToString(" ")).lowercase().contains(q))
        }
    }
}

/** Original creative artwork per topic, drawn as vector shapes. */
class HelpArtView(ctx: Context, private val art: String, private val seed: Int) : View(ctx) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        val hues = intArrayOf(0xFFB71C1C.toInt(), 0xFF1565C0.toInt(), 0xFF2E7D32.toInt(), 0xFF6A1B9A.toInt(), 0xFFEF6C00.toInt(), 0xFF00838F.toInt())
        val base = hues[Math.abs(seed) % hues.size]
        p.style = Paint.Style.FILL; p.color = base; c.drawRoundRect(RectF(0f, 0f, w, h), 28f, 28f, p)
        p.color = Color.argb(60, 255, 255, 255)
        c.drawCircle(w * 0.85f, h * 0.15f, w * 0.35f, p); c.drawCircle(w * 0.1f, h * 0.95f, w * 0.28f, p)
        // road
        p.color = Color.argb(90, 0, 0, 0); c.drawRect(0f, h * 0.78f, w, h, p)
        p.color = Color.WHITE
        for (i in 0..4) c.drawRect(w * (0.05f + i * 0.2f), h * 0.875f, w * (0.13f + i * 0.2f), h * 0.905f, p)
        val cx = w / 2; val cy = h * 0.46f; val r = Math.min(w, h) * 0.30f
        p.style = Paint.Style.STROKE; p.strokeWidth = r * 0.16f; p.strokeCap = Paint.Cap.ROUND; p.color = Color.WHITE
        when (art) {
            "bolt" -> { p.style = Paint.Style.FILL; val path = Path(); path.moveTo(cx + r*0.25f, cy - r); path.lineTo(cx - r*0.45f, cy + r*0.15f); path.lineTo(cx - r*0.02f, cy + r*0.15f); path.lineTo(cx - r*0.25f, cy + r); path.lineTo(cx + r*0.5f, cy - r*0.2f); path.lineTo(cx + r*0.05f, cy - r*0.2f); path.close(); c.drawPath(path, p) }
            "battery" -> { c.drawRoundRect(RectF(cx-r, cy-r*0.55f, cx+r*0.8f, cy+r*0.55f), 12f, 12f, p); p.style = Paint.Style.FILL; c.drawRect(cx+r*0.8f, cy-r*0.25f, cx+r, cy+r*0.25f, p); c.drawRect(cx-r*0.75f, cy-r*0.3f, cx-r*0.05f, cy+r*0.3f, p) }
            "tyre" -> { c.drawCircle(cx, cy, r, p); c.drawCircle(cx, cy, r*0.45f, p); for (i in 0..4) { val a = i * 1.2566; c.drawLine(cx, cy, cx + (r*0.9f*Math.cos(a)).toFloat(), cy + (r*0.9f*Math.sin(a)).toFloat(), p) } }
            "chain" -> { for (i in 0..3) c.drawCircle(cx - r + i*r*0.66f, cy + if (i%2==0) -r*0.25f else r*0.25f, r*0.34f, p) }
            "brake" -> { c.drawCircle(cx, cy, r, p); p.style = Paint.Style.FILL; for (i in 0..5) { val a = i * 1.047; c.drawCircle(cx + (r*0.65f*Math.cos(a)).toFloat(), cy + (r*0.65f*Math.sin(a)).toFloat(), r*0.1f, p) }; c.drawCircle(cx, cy, r*0.22f, p) }
            "oil" -> { p.style = Paint.Style.FILL; val path = Path(); path.moveTo(cx, cy - r); path.cubicTo(cx + r*0.8f, cy, cx + r*0.65f, cy + r*0.75f, cx, cy + r*0.85f); path.cubicTo(cx - r*0.65f, cy + r*0.75f, cx - r*0.8f, cy, cx, cy - r); c.drawPath(path, p) }
            "thermo" -> { c.drawLine(cx, cy - r, cx, cy + r*0.5f, p); c.drawCircle(cx, cy + r*0.62f, r*0.38f, p); p.style = Paint.Style.FILL; c.drawCircle(cx, cy + r*0.62f, r*0.2f, p) }
            "fuel" -> { c.drawRoundRect(RectF(cx-r*0.7f, cy-r, cx+r*0.45f, cy+r), 10f, 10f, p); c.drawLine(cx+r*0.45f, cy-r*0.4f, cx+r*0.9f, cy-r*0.75f, p); c.drawLine(cx+r*0.9f, cy-r*0.75f, cx+r*0.9f, cy+r*0.3f, p) }
            "gauge" -> { c.drawArc(RectF(cx-r, cy-r, cx+r, cy+r), 150f, 240f, false, p); c.drawLine(cx, cy, cx + r*0.65f, cy - r*0.55f, p); p.style = Paint.Style.FILL; c.drawCircle(cx, cy, r*0.14f, p) }
            "shield" -> { val path = Path(); path.moveTo(cx, cy - r); path.lineTo(cx + r*0.8f, cy - r*0.65f); path.lineTo(cx + r*0.8f, cy + r*0.25f); path.cubicTo(cx + r*0.8f, cy + r*0.75f, cx + r*0.35f, cy + r*0.9f, cx, cy + r); path.cubicTo(cx - r*0.35f, cy + r*0.9f, cx - r*0.8f, cy + r*0.75f, cx - r*0.8f, cy + r*0.25f); path.lineTo(cx - r*0.8f, cy - r*0.65f); path.close(); c.drawPath(path, p); c.drawLine(cx - r*0.35f, cy, cx - r*0.05f, cy + r*0.35f, p); c.drawLine(cx - r*0.05f, cy + r*0.35f, cx + r*0.45f, cy - r*0.35f, p) }
            "spark" -> { p.style = Paint.Style.FILL; c.drawRect(cx-r*0.18f, cy-r, cx+r*0.18f, cy+r*0.35f, p); c.drawRect(cx-r*0.45f, cy+r*0.35f, cx+r*0.45f, cy+r*0.6f, p); p.style = Paint.Style.STROKE; c.drawLine(cx, cy+r*0.6f, cx+r*0.4f, cy+r*0.6f, p); c.drawLine(cx+r*0.4f, cy+r*0.6f, cx+r*0.4f, cy+r*0.85f, p) }
            "road" -> { c.drawLine(cx-r*0.7f, cy+r, cx-r*0.15f, cy-r, p); c.drawLine(cx+r*0.7f, cy+r, cx+r*0.15f, cy-r, p); for (i in 0..2) c.drawLine(cx, cy+r-i*r*0.65f, cx, cy+r*0.55f-i*r*0.65f, p) }
            else -> { c.drawCircle(cx-r*0.35f, cy-r*0.45f, r*0.42f, p); c.drawLine(cx-r*0.05f, cy-r*0.15f, cx+r*0.75f, cy+r*0.75f, p) } // wrench
        }
    }
}

class HelpScreen(host: MainActivity) : Screen(host) {
    override val view: View get() = build()
    private var query = ""
    private var category = "All"
    private lateinit var listBox: LinearLayout

    private fun refresh() {
        listBox.removeAllViews()
        val found = HelpData.search(query, category)
        listBox.addView(ui.text(found.size.toString() + " topics", 13f, Palette.MUTED))
        if (found.isEmpty()) listBox.addView(ui.card(ui.text("No match. Try: chain, battery, brake, oil, start…", 15f, Palette.TEXT)))
        found.forEachIndexed { i, t -> listBox.addView(topicCard(t, i)) }
    }

    private fun topicCard(t: HelpTopic, i: Int): View {
        val art = HelpArtView(host, t.art, i + t.title.length).apply {
            layoutParams = LinearLayout.LayoutParams(ui.dp(92), ui.dp(92))
        }
        val texts = ui.vstack(4,
            ui.pill(t.category.uppercase(), Palette.TEXT, Palette.SURFACE),
            ui.text(t.title, 17f, Palette.TEXT, Ui.Weight.BOLD),
            ui.text(t.summary, 14f, Palette.MUTED),
            ui.text("Manual: " + t.manual, 12f, Palette.MUTED),
        )
        return ui.card(ui.hstack(14, art, texts)).apply {
            isClickable = true; isFocusable = true
            setOnClickListener { showTopic(t, i) }
        }
    }

    private fun showTopic(t: HelpTopic, i: Int) {
        val art = HelpArtView(host, t.art, i + t.title.length).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ui.dp(170))
        }
        val body = ui.vstack(10,
            art,
            ui.text(t.summary, 15f, Palette.TEXT),
            ui.sectionLabel("CHECK FIRST"),
            ui.text(t.checks.joinToString("\n") { "•  " + it }, 15f, Palette.TEXT),
            ui.sectionLabel("WHAT TO DO"),
            ui.text(t.steps.mapIndexed { n, s -> (n + 1).toString() + ".  " + s }.joinToString("\n"), 15f, Palette.TEXT),
            ui.sectionLabel("WHEN TO SEE A DEALER"),
            ui.text(t.dealer, 15f, Palette.TEXT),
            ui.text("Summarised in original wording from the V-Strom SX owner's manual — " + t.manual + ". Confirm values on your bike's stickers/manual before safety work.", 12f, Palette.MUTED),
            ui.button("Open full manual PDF", Ui.Btn.SECONDARY, 48) { host.openUrl(HelpData.MANUAL_URL) },
        ).apply { setPadding(ui.dp(20), ui.dp(12), ui.dp(20), ui.dp(16)) }
        AlertDialog.Builder(host, host.dialogTheme)
            .setTitle(t.title)
            .setView(ScrollView(host).apply { addView(body) })
            .setPositiveButton("Close", null)
            .show()
    }

    private fun build(): View {
        listBox = ui.vstack(12)
        val root = host.page(
            ui.title("Help"),
            ui.text("V-Strom SX 250 · failures, maintenance & suggestions — summarised from the owner's manual, original artwork.", 13f, Palette.MUTED),
            ui.button("Open full V-Strom SX manual PDF", Ui.Btn.PRIMARY, 50) { host.openUrl(HelpData.MANUAL_URL) },
            ui.input("", "Search help — chain, battery, brake, oil…") { query = it; refresh() },
            ui.segmented(HelpData.categories, 0, fill = true) { idx -> category = HelpData.categories[idx]; refresh() },
            listBox,
        )
        refresh()
        return root
    }
}
