# ThrottleTrail + Suzuki V-Strom Instrument Cluster — Complete Build Specification

> **One file, two products, built together:**
> 1. **ThrottleTrail** — a motorcycle ride-tracking app / space.
> 2. **Suzuki Cluster Dash** — a Bluetooth instrument-cluster companion for the Suzuki V-Strom SX 250.
>
> Give this whole file to any AI builder. It contains every requirement the owner gave, including corrections made during a real 660 km night ride. Do not drop items because they look small — the small items are the ones that were asked for twice.

---

## 0. Copy-paste master prompt (start here)

```text
Build TWO connected products from the specification in this file, in one
deliverable, and do not skip any numbered requirement:

1) ThrottleTrail — a motorcycle-only (never bicycling) ride tracker app/space
   with exactly five bottom icons: Rides, Explore, a red Live button in the
   centre, Speedo, Garage. Plus a Dash entry for the Suzuki cluster.
   iPhone-style glassy/glossy UI, Day/Night/System, selectable themes,
   widget dashboard, digital + realistic analog speedometer themes,
   heading-up Live map (about half the screen), Apple Maps-style directions
   banner at the TOP, lean angle with calibration, crash-detection SOS in
   TEST mode (email to owner only), fuel economy/range with photo receipts,
   Garage service log with photo/PDF invoices, GPX import/export, group live
   tracking, memories, expenses, in-app AI assistant, fullscreen, widgets.

2) Suzuki Cluster Dash — a Web Bluetooth page (Android Chrome) that connects
   to a Suzuki V-Strom SX instrument cluster (device name SBM01, service
   fff0, characteristics fff1/fff2, 30-byte frames), reads speed, fuel bars,
   engine temperature, odometer, Trip A/B, and SENDS turn-by-turn direction
   frames and notification indicators (call / WhatsApp / SMS / missed call /
   Clear) to the physical cluster at about 5 Hz. Include all Zuki Nav /
   Suzuki Ride Connect features plus premium OEM features (BMW, Triumph,
   Yamaha, Kawasaki, high-end Suzuki), five dash themes (Digital, Analog,
   Sport, Minimal, Adventure), phone-sensor lean angle, estimated gear
   (labelled estimated — the cluster sends NO gear and NO RPM, never fake
   them), previous rides, parking location, ignition on/off diary, fuel-bar
   learning, service reminders, ride analytics, and a parked Dash Test.

Hard rules: never invent bike data; label every estimate as an estimate;
never create duplicate trips (one ride = one record, all expenses together);
a browser cannot read real incoming calls/WhatsApp — say so honestly;
only ONE app can talk to the cluster at a time (close Suzuki/Zuki first);
safety first — nothing eye-catching or tappable-heavy while riding.
Finish with the acceptance tests in Section 12 and report pass/fail for each.
```

---

## 1. Owner, bike, and context

- Owner: **Sammy**. He is not a coding person — setup steps must be plain,
  press-play, one tap at a time. Prices in **Indian rupees (₹)**, distances
  in **km**, speed in **km/h**, fuel in **litres**.
- Bike: **Suzuki V-Strom SX 250** (249 cc, 12-litre tank). Cold tyre
  pressures: **22 PSI front / 29 PSI rear**. Inbuilt USB-A charging port at
  the front near the headlamp; owner wants a USB-A → USB-C extension to the
  handlebar (note it in Garage accessories).
- Phone reality: ThrottleTrail is used on **iPhone**; the cluster Bluetooth
  page needs **Android Chrome** (Web Bluetooth is not available inside the
  Muse app or iOS Safari). Design both for phone width first.
- Reference apps to study and match or beat: **Wheelsafar, Rideit, The Good
  Biker, Wanderlog, Rydyt** (owner used Rydyt — HUD, Add Destination,
  Invite Friend, End Ride, weather/speed/altitude, nearby petrol/service,
  Help, Hide HUD, landscape), **Zuki Nav, Suzuki Ride Connect**, and
  premium OEM apps: **BMW Motorrad, Triumph, Yamaha, Kawasaki** and
  high-end Suzuki models.
- Name: **ThrottleTrail** (unique name was requested; keep it). Proper
  motorcycle/rider icon, not a bicycle.

---

## 2. Global UI rules (owner corrections — do not regress)

- **Exactly five bottom icons, never six:** `Rides | Explore | 🔴 Live
  (red, centre) | Speedo | Garage`. Profile is a top-right avatar.
  A **Dash** entry (Suzuki cluster) is reached from a quick tile, Garage,
  and Live/HUD — it must not become a sixth bottom icon.
- Bottom bar: floating glass pill, **pinned at the very bottom**, never
  floating in the middle, never overlapping content (add page padding so
  cards scroll clear). **No bell / notifications icon** (owner gets none).
- **iPhone glassy/glossy theme**, unique graphics and buttons, polished
  like premium riding apps. **Day / Night / System** modes plus selectable
  themes: Sunset Ride, Liquid Glass, Midnight Neon, Forest Trail, Graphite.
  Remember the chosen theme.
- **Main windows: icons and numbers, very little text.** Details only on
  tap / inside tabs. No supplementary wording under options.
- **Fullscreen option** (header, Live, Speedo): hides the bottom bar and
  keeps the screen awake while riding.
- **Plan-trip start/end dates and times must never overlap** — stack them
  full-width.
- Finished rides show **Completed**, never still "Live".
- iPhone **home-screen shortcut for Start Ride**; home-screen **widget**
  if the platform allows (speed / live ride / next service).
- Riding safety: big glove-friendly targets, nothing eye-catching while
  moving, no reading lists while riding. Voice-style quick actions should
  feel **duplex and fast**, not slow half-duplex turn-taking.

## 3. ThrottleTrail — Rides, Plan, Explore

- **Rides home:** widget-style dashboard — live/last ride card, speed
  widget, distance, fuel range, next service, recent rides, quick tiles
  (including Cluster/Dash). An **eight-option grid** holds secondary
  features; **Music lives inside that grid, not on the main page**.
- **Plan a trip:** origin, destination, ordered stops (chai / fuel / food /
  rest / toll), dates and start/end times (no overlap), route map, day
  plan, reservations, packing/ride checklist, group riders, expense split.
- **Route handoff:** open the full multi-stop route in Google Maps or
  Apple Maps. Show each app's **own icon** (Google Maps multicolour pin
  tile, Apple Maps blue arrow tile) — **not the words** "Google Maps" /
  "Apple Maps" (name only in the accessible label).
- **Stops stay in road order.** Already-passed stops are excluded from
  remaining distance, next stop, and map links. A stop that would add a
  large loop is skipped for distance/ETA. (Bug seen live: out-of-order
  stops showed 755 km remaining instead of ~586 km.)
- Skip/remove a stop mid-ride ("skip this stop, I already stopped here")
  and instantly regenerate the route to the next stop.
- **Explore:** route ideas, nearby petrol/service/food, Create Ride and
  Invite Friend cards, discover routes with map-icon links.
- **Import previous rides/routes** with preview before saving;
  **GPX import and export**; copy link for a ride.
- **Memories:** photo/video memories per ride, receipts vault.

## 4. ThrottleTrail — Live recording and HUD

- Big **Start Ride**; real phone GPS while the app is open: speed,
  distance, elapsed / moving / stopped time, max and average speed,
  heading, GPS accuracy, last-update time, drawn GPS trail, planned stops,
  next-stop distance. Pause / Resume / Finish. Interrupted-ride recovery
  and queued unsynced points. GPS distance saved separately from odometer.
- **Honest limits, shown in-app:** screen off or switching apps pauses GPS
  and leaves a gap — mark the gap, never fill it in. Tell the rider to
  keep the screen on at low brightness, charging from the bike.
- **Refresh like Google Maps:** update on every high-accuracy GPS callback,
  no cached fixes, watchdog restarts GPS after ~5 s without an update and
  on return from Google Maps. The map must **never blink/refresh every
  second** (gave the owner a headache) and **never stick on an old
  location**: marker glides between fixes, view recentres smoothly
  (~every 350 m, or after 45 s slow, or when Follow is re-enabled).
  Speed on screen must match real speed — no lagging/wrong speed.
- **Map size:** about **half the screen** (roughly 30–40% controls).
  Buttons smaller and moved to the bottom. It was only ~20% — too small.
- **Heading-up map** like Google Maps: route runs **vertical,
  bottom-to-top**, in the direction of travel — never horizontal
  left-to-right. Compass toggle to north-up.
- **Directions at the TOP, Apple Maps style:** large turn arrow, distance
  to turn, instruction ("take left / take right"), road name, following-
  turn strip; below it ETA, km left, next stop. Same banner leads Live.
- **No on-map destination chip** ("Pedamuttevi · 10 km left") — distance
  is already at the bottom; remove the chip.
- **No big yellow "Navigate in Google Maps" button** — too eye-catching
  while riding. Use a small, quiet navigation icon (small white circle,
  blue arrow) plus the Google/Apple map icons.
- **Back / minimise from Live keeps recording.** From Live the rider must
  be able to log **food, petrol, rest and expenses** without stopping
  recording (quick Log: Stop / Fuel / Food / Expense).
- **Auto-capture stops:** when stationary ~2.5 minutes, auto-mark a
  tentative **"Stop"** (never "Rest") with arrival/departure times, then
  ask why he stopped (Rest / Fuel / Food / Tea / Toll / Other) — shown
  only while stopped/paused, because he may forget to log the reason.
- **Rydyt-style HUD** (portrait + landscape): live map/trail, Add
  Destination, Invite Friend, End Ride, Dashboard / Navigation / SOS /
  Help / Hide HUD bar, weather, speed, altitude, travel time, nearby
  petrol/service help, pause/resume. Ongoing Ride card on home.
- **One trip, no duplicates — hard rule:** copying a route/plan into a
  ride must match/merge into the **single** existing trip. Food, fuel and
  all expenses stay together in that one record. Renaming rides must be
  easy (e.g. "Test Ride" vs "Pedamuttevi Ride").
- Fuel-price awareness: remind the rider at the **last petrol bunk in
  Karnataka** to fill a full tank before pricier Andhra fuel (generalise:
  state-border / price-change fuel reminders on route).

## 5. Speedo, lean angle, music

- **Speedo is its own bottom tab** for quick access without scrolling in
  Live. Digital **and** analog, switchable, multiple themes (Digital,
  Analog, Sport, Minimal, Adventure), remembered.
- **Realistic analog meter:** chrome bezel, 0–180 ticks and numerals, red
  zone, needle and hub, odometer window, km/h. Unique graphics.
- **Interactive speed graph:** drag a dot to see time / speed / spot.
- **Lean angle** from phone sensors with **calibration** (Enable →
  Calibrate zero, phone in fixed mount). Before start: clear calibration
  card. **After the ride starts: only a small round icon with a status
  dot** — no big calibration button. Live lean value + lean icon visible
  while riding; max left/right captured; calibration persists and
  auto-resumes. If lean reads ~0 while riding, say it needs recalibration.
- **Music** inside the eight-option grid and in Live/HUD: glove-friendly
  mini-player, track change, deep links to Spotify / Apple Music /
  Amazon Music / YouTube Music. Not on the main page.

## 6. Fuel, expenses, Garage, service

- **Fuel economy built for the V-Strom 250:** estimate by riding speed
  using internet references **plus the owner's own inputs/feedback**;
  show estimated consumption, fuel remaining and **range in km** (like
  newer bikes showing e.g. "200 km range"), gauge, low-fuel warning,
  refill suggestion. Petrol price from the internet by location/route
  city, with source and date shown.
- **Fuel logging inside Garage, not on the front page:** litres filled +
  odometer reading; GPS-based consumption estimate between fills.
  **Quick photo capture** of the fuel receipt/pump display and the bike
  meter — read litres and odometer automatically, confirm/edit, or
  save-for-later — so the rider is not diverted while riding.
- **Expenses per trip:** categories (fuel, food, chai, toll, stay, other),
  split among riders, receipts/bills import, running total always visible
  on request ("show all expenses for this trip").
- **Garage:** V-Strom 250 bike card like the Rideit app (249 cc, 12 L,
  mileage bands, odometer, fuel range, next service, insurance/PUC/RC
  expiry, bike photo, tyre pressures 22/29 PSI, USB-A port + handlebar
  extension note). **Never show chassis/engine/registration numbers.**
- **Service log:** add date, odometer, cost, workshop, work done, next
  due; **photo/PDF invoice upload** — read parts changed, each part price,
  labour and total for confirm/edit; track service spend; service
  reminders by odometer/date. Scanned PDFs with no text layer attach as
  copies and are honestly marked "not auto-read".
- Seed history the owner provided: **six Suzuki service visits**, latest
  **6 Aug 2026 at 21,558 km, ₹3,950.07, Bhojanna Suzuki**. A Nov 2026
  service still needs adding (invoice may not exist — allow manual entry).

## 7. SOS, crash detection, group live, AI

- **SOS redesign:** big button, cancel countdown, ready-to-send message
  with rider name, bike (Suzuki V-Strom 250), live-location link, nearest
  town, speed, time, battery; one-tap WhatsApp / SMS / call to the saved
  primary emergency contact **Manisha** (store the number in-app only —
  never print it in documents), plus **112**.
- **Crash detection (TEST mode first):** during live recording with screen
  on, combine sudden GPS speed drop + accelerometer impact/jerk +
  bike-down lean. Normal stops, potholes, parked phone handling and GPS
  gaps must not trigger alone. On detection: full-screen **30-second SOS
  countdown** with big **"I'm OK"** cancel, "Send test SOS now", vibration,
  Call 112, auto-cancel if riding resumes. **For testing, send only to the
  owner's own email — never to the emergency contact.** Configure the
  emergency contact only after the test succeeds. Include a
  **"Simulate crash test"** button that really shows the I'm OK screen
  (a verbal walk-through does not count) and can send/show the test mail
  with time, location, speed, lean, impact and trip details.
- **Group live tracking (shareable web app in parallel):** private room
  code (never publish the code), live map of all riders, distance/speed/
  last-updated, roles, meet point, group chat, quick alerts/SOS, stops,
  Day/Night. Honest note: browser GPS works only while open/screen on,
  and a room code is not real authentication. Two-phone sync must be
  tested before claiming it works.
- **In-app AI assistant:** search bike topics, plan rides, fuel stops,
  weather, bike care, bike search, riding tips — using the owner's
  rides/fuel/Garage records, web search for live topics, and a
  "Copy for Ben" fallback. Answers short while riding.

## 8. Suzuki Cluster Dash — connection and protocol

- Purpose: connect by **Bluetooth to the V-Strom instrument cluster like
  the Suzuki/Zuki app**, interpret its data in the app, and show
  **directions, notifications and calls on the physical cluster**.
- **Platform truth:** Web Bluetooth needs **Android Chrome**. It does not
  work inside Muse or on iPhone — detect and say so plainly, with the
  Chrome route offered. The standalone Chrome page runs only on the
  owner's phone; nobody else can see it live.
- **Device/protocol (public Zuki Nav / StromX protocol):** device name
  **SBM01**, service **fff0**, characteristics **fff1 / fff2**,
  **30-byte frames**. Bike telemetry arrives about **every 5 seconds** —
  update the page when it arrives and label stale data as stale.
  Direction frames are pushed to the cluster at about **5 Hz** during
  live guidance.
- **Read from cluster:** actual **speed** (integrate into ThrottleTrail's
  own speedometer as the primary speed, labelled GPS as fallback when
  cluster data is stale), **fuel bars / fuel economy**, **engine
  temperature**, **odometer**, **Trip A / Trip B** (Trip 1). Show
  last-updated time for every value.
- **Send to cluster:** turn-by-turn direction frames (left/right/straight,
  distance), and notification indicators: **incoming call, WhatsApp,
  SMS, missed call, and Clear**.
- **Verified on the real bike (20 Dec 2026, parked):** connection works
  in Chrome; themes display; **Dash Test Left showed correctly on the
  physical cluster**; **test call indicator came**. **Not yet working /
  being fixed:** WhatsApp test, SMS test, missed-call indicator, and the
  **Clear indicator**. Right and live navigation display still to confirm.
  Fix these four; do not claim them until seen on the cluster.
- **One app only:** the cluster talks to **one app at a time**. Setup must
  tell the owner to **close Suzuki Ride Connect and Zuki Nav** before
  connecting, keep ignition and Bluetooth on, and not pair the bike in
  the phone's Bluetooth settings. (Zuki Nav notes: lists V-Strom SX as
  supported, tested mainly on Gixxer SF 250; needs Nearby Devices +
  Notification Access; its trip recording is automatic per
  ignition-on→off, splitting long rides at fuel/food stops.)
- **Raw frame log:** show/log raw received and sent frames for debugging,
  with copy/export. This is how the WhatsApp/SMS/Clear frames get fixed.
- **Sync to ThrottleTrail:** cluster speed/temperature/telemetry should
  sync back so ThrottleTrail (and the assistant) can access it, with
  stale labelling. Honest limit: a standalone Chrome page cannot POST
  cross-origin into ThrottleTrail without a proper endpoint — build the
  endpoint or state the limit; never claim sync that is not happening.
  Tell the owner when sync is actually accessible.

## 9. Cluster notifications — the WhatsApp / SMS / missed / Clear fix

Latest improvement (20 Dec 2026) — implement exactly this, then retest
parked. Status: **Left direction and test call verified working** on the
real cluster; **WhatsApp, SMS, missed call and Clear fix built, retest
pending** — do not mark them working until seen on the cluster.

- **Serialized BLE write queue:** all writes to the cluster go through one
  queue, one frame at a time, in order — direction frames, alert frames
  and Clear frames must never collide, interleave or drop each other.
  (Unserialized concurrent writes were the suspected cause of the missing
  WhatsApp/SMS/missed/Clear indicators.)
- **Alert tests repeat:** each Dash Test alert (WhatsApp, SMS, missed
  call, call) **repeats its frame at 5 Hz for 12 seconds**, with
  **navigation frames paused** during the alert so the arrow screen does
  not overwrite the indicator. Resume navigation afterwards.
- **Clear repeats:** the Clear frame **repeats at 5 Hz for 2 seconds**
  so the cluster reliably removes the indicator.
- **Frame layouts per the Zuki protocol:** build every frame byte-for-byte
  to the public Zuki Nav / StromX protocol layouts (30-byte frames,
  fff0 service, fff1/fff2 characteristics) — no guessed bytes. Log each
  sent frame in the raw frame log with timestamp and type.
- **Dash behaviour:** the physical dash **hides message icons on the
  arrow/navigation screen** — so while testing alerts, pause navigation
  (above) and check the indicator on the correct cluster screen; tell
  the owner this in the Dash Test instructions so a hidden icon is not
  mistaken for a failed send.
- **Browser limit, stated honestly:** a web page **cannot read real
  incoming calls or WhatsApp messages**. Test indicators can be sent,
  but real call/WhatsApp/SMS alerts still need the native Suzuki Ride
  Connect or Zuki app with Notification Access. Never promise otherwise.
  (For Zuki directions: Suzuki app closed, Zuki connected, Google Maps
  navigation running, notification access allowed.)

## 10. Cluster dash — themes, premium features, analytics

- **All Zuki / Suzuki Ride Connect features, plus premium OEM features**
  redesigned for this Suzuki: study BMW Motorrad, Triumph, Yamaha,
  Kawasaki and high-end Suzuki apps; track **speed, lean angle and
  whatever can be tracked**; confirm to the owner when every requested
  activity is done — item by item, not a blanket "done".
- **Five selectable dash themes, remembered:** **Digital, Analog, Sport,
  Minimal, Adventure** (digital + analog were explicitly requested).
- **Phone-sensor lean angle** in the cluster experience, with calibration
  (small icon after start, live value, max L/R — same rules as §5).
- **Estimated gear + speed log:** the cluster sends **no gear and no
  RPM** — estimate gear from speed + acceleration against V-Strom SX gear
  spacing, **labelled "estimated" with a confidence level**, with a
  gear-and-speed log, usage statistics and parked calibration.
  **Never fake RPM, gear or throttle** as real data.
- **Previous rides + ignition diary:** every ignition-on → ignition-off
  period logged (like Zuki), viewable as previous rides; **opt-in auto
  trip** start on ignition on / finish on ignition off.
- **Parking location:** save bike parking location automatically on
  ignition off; show it on a map with walk-back directions.
- **Fuel-bar learning:** learn km-per-bar from real riding; detect
  refills from bar jumps; show estimated litres remaining and range;
  refill detection feeds the Garage fuel log.
- **Engine temperature:** live value with **warmed-up / hot** states and
  temperature alerts.
- **Service reminders** from odometer (and date), tied to the Garage
  service log.
- **Ride analytics:** G-force, cornering, **ride score**, phone-estimated
  **ride mode** (labelled estimate), top/average speed, lean peaks, and
  a shareable **ride poster** summary.
- **Setup checklist** in-app, press-play style: ignition on → close
  Suzuki/Zuki → Bluetooth on → open in Android Chrome → connect SBM01 →
  run parked Dash Test. Back button from the cluster view to the live
  ride must always be visible.

## 11. Current ride context (seed data — one trip, all together)

The ride these requirements came from. Seed it as **one** trip record;
never split or duplicate it.

- **Bengaluru → Pedamuttevi, ~660 km, night ride, started late
  19 Dec 2026** via Tirupati–Ongole–Chirala. Owner knows this route.
  First short segment was a verification **"Test Ride"** (ended at a fuel
  stop); the real ride is **"Pedamuttevi Ride"** — keep the names clear.
- Planned stops in road order: Mulbagal (fuel, last Karnataka side) →
  Palamaner → Chittoor → Tirupati → Nellore → Ongole → Chirala → Bapatla
  → Repalle → Avanigadda → Vuyyuru → Pedamuttevi. Chai/fuel/food/rest
  breaks copied from the earlier plan. Kolar stop removed en route;
  Chittoor skipped after already stopping there.
- **Latest position instruction:** reached **Tirupati, will not go into
  the city** — bypass Tirupati, **next stop Nellore**. Route updates must
  support "skip city, go to next stop" in one action.
- Fuel/expenses already logged on this single trip:
  - Petrol Bengaluru **₹1,330** (~11.9 L at ~₹111.68/L, near-full 12 L
    tank; odometer ~26,017 at first segment end).
  - Petrol near Mulbagal **₹330, 2.96 L normal petrol, odometer 26,112**
    (full tank, Karnataka side before Andhra prices).
  - Zepto order night before: **1 balaclava, 2 chocolates, 1 biscuit
    packet — ₹246** ride expense.
  - Coffee **₹30**, chai **₹20**. Trip total so far **₹1,956**.
  - Both fuel fills (₹1,330 + ₹330) stay in the **same** ride record.
- Cluster readings seen live: **5 fuel bars, odometer 26,217, Trip 1
  199.8** when first connected in Chrome.
- Ride stats example to reproduce: GPS km vs odometer km, moving time,
  average/top speed, max lean L/R, km remaining, border-crossing time
  (Karnataka→Andhra, just after the Mulbagal fill), current trip
  statistics on demand.
- Nearby-petrol listings can be wrong (listed-open bunks were closed at
  night near Tin Factory/Old Madras Road) — show "verify" honesty, prefer
  the rider's reported reality over listings.

## 12. Acceptance tests (parked unless stated — report pass/fail each)

**ThrottleTrail**
1. Bottom bar shows exactly Rides, Explore, red Live, Speedo, Garage;
   pinned at bottom, no overlap, no bell icon.
2. Live: heading-up vertical route, map ~half screen, Apple-style
   directions banner on top, no destination chip, no big yellow button,
   Google/Apple icons (not names) open the full multi-stop route.
3. Live map/speed refresh with GPS — no 1-second blinking, no stuck
   marker, correct speed; back/minimise keeps recording; quick-log food,
   fuel, rest, expense from Live; auto "Stop" capture asks the reason.
4. Lean: calibrate before start; after start only a small icon; live
   lean value visible; max L/R recorded.
5. Speedo tab: digital + realistic analog + themes switch instantly.
6. Crash test: Simulate shows full-screen countdown with I'm OK; cancel
   sends nothing; no-response sends test email to owner only.
7. Fuel: photo receipt reads litres/odometer for confirm; range km and
   economy estimate update; service invoice photo/PDF reads parts/prices.
8. One-trip rule: copying a plan into a ride creates no duplicate;
   expenses total correctly in the single record. GPX export/import works.
9. Plan dates/times do not overlap; finished ride shows Completed;
   fullscreen hides bottom bar; Day/Night/System + themes persist.

**Suzuki Cluster Dash (parked, ignition on, Suzuki/Zuki closed)**
10. Android Chrome connects to SBM01; speed, fuel bars, engine temp,
    odometer, Trip A/B appear and refresh ~every 5 s with stale labels.
11. Dash Test **Left** and **Right** show on the physical cluster;
    **Clear** removes them (5 Hz × 2 s). Left already verified — re-verify.
12. Dash Test **call** (verified), **WhatsApp, SMS, missed call** each
    show on the cluster (5 Hz × 12 s, navigation paused, serialized
    queue); Clear removes each. Note: dash hides message icons on the
    arrow screen — test on the right screen.
13. Live turn-by-turn directions stream to the cluster at ~5 Hz and
    match the phone banner.
14. Themes Digital/Analog/Sport/Minimal/Adventure switch and persist;
    lean shows from phone; estimated gear is labelled estimated with
    confidence; no fake RPM/gear/throttle anywhere.
15. Ignition off saves parking location + diary entry; ignition on
    triggers the dash/auto-trip (opt-in); previous rides list correctly.
16. Raw frame log records sent/received frames; sync to ThrottleTrail
    either demonstrably works or its limit is stated in-app.

## 13. Privacy and honesty rules

- No personal phone numbers, room codes, passwords, chassis/engine/
  registration numbers in any document, screen or export. Emergency
  contact number lives only in the owner's app settings.
- Never claim a feature works until it is seen working on the owner's
  phone/cluster. Label estimates (gear, ride mode, fuel range, economy)
  as estimates. Mark stale cluster data as stale. Mark GPS gaps as gaps.
- Confirm with the owner before anything is booked, paid or sent.
  Crash-SOS stays in test mode (owner email only) until he approves
  configuring the emergency contact.

---

## Update — 22 Dec 2026

- Zello-style Talk inside ThrottleTrail: Channels / Riders / Messages / History / More, public + private channels (6-letter code), Available/Busy presence, 1-to-1 direct talk, hold-to-talk with channel-busy, beeps, open mic, mute, call alerts, text/photo messages, opt-in location, voice history, TURN fallback, guest join auto-retry. No Zello branding.
- Guest blank-page fix: instant "Opening ThrottleTrail Talk…" + Reload; owner check falls through to Talk.
- Collaborator access: samuel.f4p@gmail.com — Talk only; trips/GPS/expenses/contacts/SOS owner-only (review clear 22 Dec). Access level edit/use as last set by Sammy.
- Rider Talk separate space was found deleted 22 Dec; rebuild decision pending.
- 5 Google Maps Timeline motorcycle trips imported 22 Dec (8 trips total): Anantapur→Bengaluru 18 Aug 2024 263km, Bengaluru→Shivamogga 23 Aug 2024 246km, Bengaluru→Mysuru 20 Oct 2024 117km, Mysuru→Bengaluru 20 Oct 2024 145km, Chirala→Kadapa 16 Aug 2026 192km.
- Premium renders + no-overlap fixes 22 Dec night (Garage/Talk/trip cards, tabs, bottom bar, HUD, lean gauge). Owner-screen phone check pending.
- Real two-phone voice still unconfirmed — parked test pending. SOS TEST mode only.
