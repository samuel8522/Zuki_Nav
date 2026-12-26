# StormTrail Android alpha — private build

StormTrail is an independent, MIT-licensed derivative of **Zuki Nav** (upstream
https://github.com/th4rv4/Zuki_Nav, source commit
`d045037d5d5ba95c19544afda61765ad71b633d8`). The original author and license
are retained. Not affiliated with Suzuki, Google, 3GPP, UIC or a railway operator.

## 0.5.1 Alpha — SOS with coordinates, rider position beacons, voice history, hardened voice service

- Live SOS: an always-visible Emergency section sends the chosen SOS message
  plus the phone's latest GPS fix to the joined channel as a structured,
  encrypted `sos` message. Every rider gets a vibrating, prioritized banner
  with the coordinates and an Open map button. Works over Internet and
  Nearby mode. Riders only: no emergency services or emergency contacts are
  contacted.
- Rider positions: while "Share my position with the group while riding" is
  on (Talk settings, on by default), each joined phone beacons its GPS
  position every 10 seconds inside the same encrypted signaling channel.
  The connected-riders list shows each rider's distance and compass
  direction from you, with an Open map button. Positions are never stored
  on any server; beaconing stops the moment Talk is left, the switch is
  turned off, or the screen goes off. Receiving riders need the same build
  to see positions.
- Voice history: each outgoing group PTT transmission is recorded locally
  (Opus/WebM, device storage only) and listed under "Voice history · this
  phone" with instant replay and per-clip delete. Newest 50 kept, nothing
  uploaded, other riders cannot see it. Records only this phone's own
  outgoing floor time, not other riders' audio.
- Voice service hardening: the experimental foreground session now holds a
  partial wake lock, media audio focus and a MediaSession, so paired
  headset/media buttons can drive PTT through the media-button path while
  the screen is off. Screen-off PTT and background audio delivery still
  require verification on physical devices (A73/Infinix). The wake lock
  holds up to 4 hours per session.
- Storage rules unit-tested (name validation, timestamp parse, 50-clip
  retention, size caps). No new permissions: uses existing fine location
  and wake lock grants. Position and SOS messages share the existing
  end-to-end encrypted signaling envelope.

## 0.5.0 Alpha — private synced channels and dedicated services
- Three independently scoped group types: **Voice (MCPTT-inspired)**, **Video
  (MCVideo-inspired)**, and **Data (MCData-inspired)**. Each has a separate
  channel namespace and filtered group list. Voice group negotiates audio only;
  video group negotiates video only and opens the camera while the video button
  is held, then stops capture on release. Private audio calls remain duplex.
  Data uses short messages and delivery receipts without camera or microphone.
- Shared directory hosted on the user's Hobby Vercel project, with private
  Blob store and an authenticated API at
  https://stormtrail-group-directory.vercel.app/api/directory.
  The workspace ID and four-digit PIN are provided separately; no credentials
  are included in source or APK. Sign in once on both phones, choose different
  call signs, and use Sync now. Client encrypts group names/keys before storage;
  revision conflict detection prevents silent stale overwrites. Saved session is
  encrypted using Android Keystore. Existing local groups appear after first
  sign-in merge; use Sync now or wait up to one minute while Talk is open.
  The workspace is shared by devices with its ID/PIN; it is not a multi-tenant
  membership/role/revocation system. Group codes remain copyable privately.
- Offline PIN rendezvous is available in Nearby mode on a manually shared
  hotspot/Wi-Fi Direct network; both phones must choose the same service tab
  and mode. Short PIN is a discovery label, not an encryption key. ECDH and
  comparison of both displayed safety codes are still required.
- Original red/black comms UI with Voice/Video/Data tabs, light/dark/system
  settings, measured WebRTC round-trip latency and quality where available.
  MCData reports measured signaling RTT instead. Unknown shows a dash; no
  fabricated radio strength. Source reference: [RideCrew quick status]
  (https://ridecrew.app/features/) and [Zello Android guide]
  (https://zello.com/resources/guide/getting-started-with-zello-on-android).
- Large Data status presets: coffee, fuel, puncture, mechanical trouble,
  rest, arrival, regroup, back on road and hazard. Use only while parked.
- Experimental voice foreground service with ongoing notification and End
  control. Voice WebView remains alive when switching away if the service
  successfully starts. Group mic releases on hide; video is not kept active.
  Real Android background/locked-screen audio and headset key delivery
  **are not verified**; voice service stops on Activity destruction. Switching
  Voice/Video/Data groups currently changes the active channel, not concurrent
  service monitoring. No guaranteed background invite or push notification.
- Live production API check: unauthorized read rejected, two independent
  successful sign-ins, encrypted synthetic catalog synchronized between
  sessions, stale revision rejected, synthetic group cleared afterward.
  Mock client tests: split services, hold video/release, data preset receipt,
  nearby/internet PIN handshake, private duplex, encrypted directory syncing,
  hardware PTT. APK signature verified separately. Physical A73/Infinix testing
  remains necessary; no TURN relay is deployed, no certified 3GPP MCX/FRMCS,
  no ProSe or network QoS, and no complete Zello parity.

## 0.4.0 Alpha — streamlined Talk and hardware PTT
- Original StormTrail cockpit styling inspired by the familiar PTT, channels,
  contacts and call controls described in [Zello's Android guide](https://zello.com/resources/guide/getting-started-with-zello-on-android).
  Large circular PTT, distinct online/media counts, collapsed connection setup,
  copy group invite, concise live status, advanced settings and Help.
- Incoming private invitation stays visible above the page, vibrates where
  supported and is retried every two seconds until answered or timed out (120 s).
  The accepted call uses an invitation-specific rendezvous and the existing
  two-sided safety comparison. Full-duplex voice uses an open mic only after
  accepted, verified private room and media connection; mute and end controls.
  Remote hangup returns the other rider to the group. Group PTT remains half duplex.
- Hardware PTT assignment: Talk settings > Assign button; press a supported
  volume, wired/Bluetooth media or accessory key that Android delivers to the
  foreground activity. Clear restores normal handling. Release on focus loss,
  screen change, key-up or transmit timeout. Android-reserved keys and accessories
  that do not deliver down/up events to the app are not supported. No screen-off
  hardware PTT, background capture or automatic carrier network fallbacks.
- Direct peer signaling retries an unanswered SDP and candidates; reconnect with
  zero peers rejoins the same group. No TURN server is provisioned: Internet
  connections on restrictive carrier NATs may still need a managed relay. Both
  phones must use the identical private room code and transport, not just name.
- Mock tests validate lost-invite retry, two-confirmation pairing, group share,
  duplex mute, remote hangup, hardware press/release and prior PTT/data/media logic.
  Real Android mic/video, accessory event delivery and V-Strom features still need
  parked device testing; not a certified MCX or FRMCS terminal.

## 0.3.0 Alpha — named MCX-inspired communications
- Named talkgroups, create/save/remove and one-tap join/switch. Room codes are
  stored locally in an Android Keystore AES-GCM vault; removal is local, not a
  server-side group deletion or revocation. Invite riders using the private code.
- Private Internet call: select a connected rider, accept or decline an encrypted
  group invitation, compare the PIN safety check on both phones, then enter a fresh
  separate two-rider room. Voice/video/data stay within that private room. Return
  to the original group afterward. No simultaneous group monitoring in this alpha.
- Group and private voice, opt-in camera, short text and hazard messages with
  peer acknowledgments. Floor priorities and timeout are best effort, not
  network-enforced pre-emption or emergency dispatch.
- Auto mic and auto camera preferences on each device; first Android runtime
  permission is granted to the pending WebView request without a second tap.
  Mic track is disabled until PTT. Camera auto-start is opt-in only; local
  preview shows it, Stop camera disables auto camera, and capture is not started
  when a connected dash reports moving. Do not use video while riding.
- Leaving Talk stops all media; returning to it rejoins the last active group
  and restores the opted-in media. Peer session ID changes on every join,
  prevent floor acquisition with zero connected peers, and show live peer count.
- Only the designated offerer creates transceivers. The answerer attaches local
  mic and camera to the actual negotiated transceivers derived from the remote
  offer instead of potentially unnegotiated pre-created senders. This is intended
  to correct intermittent one-way audio/video. Both physical devices must retest.
- Mock tests exercise encrypted signaling, PTT/ICE/playback, negotiated answerer
  tracks, group save, private invite/accept and distinct room, return to group,
  text receipt, automatic restoration and no PTT without a media peer.
  Android Keystore, runtime permissions and real media remain device-test items.

### Standards boundary / deployment gap
This prototype borrows user-facing MCX patterns. It is not a standards-conformant
MCX client or FRMCS terminal. The 3GPP [SA6 service overview](https://www.3gpp.org/ftp/Information/presentations/Presentations_2024/04_SA6_past-present-future_v20.pdf#page=6)
covers authentication, affiliation, group/private voice and video, priority,
floor/transmission control, short data, file distribution and disposition.
UIC's [FRMCS SRS](https://dev1.uic.org/sites/default/files/spip/documents/uic_frmcs_srs_at-7800_v2.1_0.pdf#page=31)
specifies transport services and a mission-critical service layer including SIP.
A production implementation needs authorized MCX application servers, managed
identities/profiles, group management/affiliation, standards signaling,
authoritative floor and priority/pre-emption, authenticated media, dispatcher
and recording/audit as applicable, MCData file/location services, network
QoS/5QI, carrier provisioning, fallback and conformance/interoperability tests.
Native ongoing work needs Android foreground communication lifecycle, device
testing and user-visible privacy controls; this alpha does not run Talk in the
background or guarantee automatic handover, ProSe/PC5, emergency availability,
data delivery persistence, or railway safety operation. No certification claimed.

## 0.2.4 Alpha — Android audio and remote video
Added missing Android MODIFY_AUDIO_SETTINGS permission, required by Chromium's
Android WebRTC audio-device setup alongside RECORD_AUDIO. Default-mic fallback
retries NotReadableError and constraint failures but cannot bypass another call
holding the microphone, phone privacy controls, or device hardware. The user
must grant microphone permission and end conflicting calls.
Remote video is no longer hidden solely because its track reports muted; it has
a separate muted video player (voice remains on the audio player) and a labelled
remote camera state. Transient AbortError playback restarts on metadata/canplay/
unmute, and manual Enable playback remains available. Reconnect media triggers
direct ICE restart; disconnected/failed state gets one automatic retry. Detailed
audio/video RTP send/receive counts are in Help. No TURN relay is configured.
Mock regression tests cover default mic retry, remote-video visibility/AbortError,
ICE restart, PTT and private pairing. A real Chromium synthetic-media test script
is supplied, but the local Chromium executable was unavailable; it was not
executed successfully. Actual A73/Infinix two-way media needs a parked test.

## 0.2.3 Alpha — parked lean calibration
In the Motion page > Motion Settings > Parked calibration, tap Calibrate Lean /
Gyro Zero while the bike is safely parked, engine off and phone fixed. Over
4.3 seconds the app samples the phone gyro and accelerometer and rejects motion,
noisy data and insufficient readings. The stable phone-axis gyro bias is stored
locally and applied at the beginning of the next motion-recording session.
Automatic residual gyro drift correction still runs at stops; Reset manual zero
removes the saved seed. Previous ride history is unchanged. This is not a direct
measurement of the bike's static lean or a cosmetic angle offset: the existing
moving lean estimator uses speed and world-vertical turning plus lateral force.
No estimate below 15 km/h or without valid data. Physical sensor calibration
remains to be tested on the user's phone.

## 0.2.2 Alpha — media and quick pairing
Rider Talk has a compact screen, with explanations moved to Help. Mic and camera
show real capture/track-attachment status; failures do not silently leave PTT
disabled. Hold-to-talk works even if pointer capture fails and an explicitly
activated tap-to-talk backup is available, with a 30-second timeout. Camera local
preview and a user-triggered playback button help distinguish capture, transport,
and receiving playback. One-tap native clipboard copies the PIN or private code.

Internet PIN pairing uses a public 4-digit rendezvous label on MQTT for 90 seconds.
An ephemeral P-256 ECDH exchange derives a key and an eight-hex-digit safety check.
Both riders compare the check in person and explicitly approve matching checks.
Only then is a fresh 128-bit private room secret encrypted and transferred. A PIN
alone is never used as a room encryption key; unverified strangers must not be
approved. Public relay metadata/denial-of-service risks remain. Nearby still uses the
private room code and shared Wi-Fi group. For group additions, share the private
room code with verified riders; the PIN creates one two-phone private room.
The mocked MQTT/WebRTC tests verify both confirmations, room-key isolation, clipboard
invocation and the PTT regression. Real audio, opposite-direction video, camera,
microphone permission and nearby media must be tested on the two Android phones.

## 0.2.1 Alpha — nearby signaling fix
The local multicast socket now binds to port 47821 during construction rather
than setting options on an unbound socket. The app checks for an active local
IPv4 Wi-Fi interface first and reports the exact stage if setup fails.
The host-side socket test is in tests/NearbySocketTest.java. Samsung-specific
multicast, peer discovery and live media still need real-device verification.

## What is included
- Independent Android package `app.throttletrail.rider`; StormTrail's supplied
  red S-bolt icon and red cockpit accent. Original Zuki source stays separate.
- Upstream Google Maps notification-to-Suzuki dash navigation, BLE telemetry,
  ride recording, past trips and offline route charts, fuel/service records,
  parking, motion/lean/temperature, papers and recaps. A parked cluster test is
  still needed on the owner's V-Strom SX. Unsupported dash readings are not fabricated.
- Settings > Backup & Restore retains the upstream Storage Access Framework
  folder option and backup after trip. Choose a private Drive folder if available
  in the Android system file picker. No separate Space importer is connected.
- A new foreground-only Rider Talk tab: private high-entropy room code,
  encrypted AES-GCM signaling, WebRTC audio/video, user-initiated microphone and
  camera, a best-effort distributed hold-to-talk floor and timeout, text and hazard
  message, peers and measured local setup/floor timing. Internet mode uses the
  public EMQX MQTT broker and a Google STUN service; relay sees connection metadata
  and encrypted signaling. Nearby mode is experimental encrypted signaling over
  multicast on a shared Wi-Fi/hotspot/Wi-Fi Direct interface; local WebRTC host
  candidates are used. It is a separate alpha protocol (v3), not compatible with
  the user's existing Muse v2 until actual source and interoperability are verified.
- No external sharing of GPS, ride history, contact details or payment records by Talk.
  Camera/mic remain off until explicitly enabled. Leave the Talk screen to disconnect.

## Honest limitations
Not a finished implementation of the 26 December specification. It does not claim
3GPP FRMCS/MCX, IMS, carrier QoS or ProSe/PC5 certification. No carrier IMS or PC5
provisioning is present; phone-to-phone Bluetooth mesh is not implemented. Android
Wi-Fi Direct group creation/join must be done separately in Settings, and multicast
or WebRTC can fail on an OEM network. No TURN failover, no background PTT, no private
calls, no group video guarantee, no Internet-off device test, no automatic emergency
dispatch, no Space synchronization, no Siri/iOS app. Do not use it for emergency
communications; use normal calling / rider safety arrangements. Never use camera,
settings, or phone controls while riding.

## First parked validation
1. Install only if Android/Play Protect permits it. Keep the existing app installed;
   this package is separate. Close other Suzuki dash apps before connecting.
2. Ignition on, engine off, bike parked. Compare ODO, fuel and zero speed with the
   cluster, then test a Google Maps turn while parked. Confirm stale/reset behavior.
3. Two parked phones: open Talk, generate one strong code, join both in Internet
   mode. Enable mic explicitly; hold Talk and test both directions. Verify release
   and the 30 second timeout; test camera and messages only when parked.
4. Test nearby signaling separately on a shared hotspot or established Wi-Fi Direct
   group with mobile data off. If either Android interface or media link fails, do not
   assume it supports off-network voice. Record actual outcomes.
5. Do not enable or rely on automatic call handling unless you intentionally choose
   that option; preserve other apps' data and export a private backup before restoring.

## Build
Standard GitHub clone + Gradle Android project, min SDK 29, target 35. Upstream
workflow files are retained for reference; no GitHub tags, deployment or pushes were
performed. For production, select an independent private release signing key and
provision authenticated transport, security review and real-device tests first.

## Local engineering checks
The Kotlin sources compiled against Android API 35 using Kotlin 2.0.21.
`node tests/talk-signaling.test.cjs` exercises synthetic bridge/WebRTC peers:
room separation, authenticated AES-GCM signaling, text and local floor claim.
These checks do **not** establish actual microphone/audio, video, carrier
performance, or Wi-Fi Direct behavior.
## Merged into samuel8522/Zuki_Nav (StormTrail 0.5.0 base + ThrottleTrail)
StormTrail 0.5.0 is now the base. Ported/kept from ThrottleTrail master
6bbadd1: 5 tabs Rides/Previous/Live/Explore/Garage, Live Talk v2
(WebRTC+MQTT+LAN AES-GCM, MCPTT/MCVideo/MCData equivalents, floating PTT,
26 preset messages, FRMCS KPI/Opus codec config), Wi-Fi Direct group creation
with displayed DIRECT-TT SSID/passphrase + NEARBY_WIFI_DEVICES runtime fix,
Drive SAF auto-export with retry, lean+altitude series, range fix (same-ODO
dedupe, full-fill range), Group/invite deep link, helmet voice, AI assistant,
Explore/Garage screens. StormTrail Talk (Voice/Video/Data tabs, directory
sync, private duplex calls, hardware PTT, voice foreground service, parked
gyro calibration) is reachable from Explore > Storm Talk. Both Talk engines
coexist; they are separate protocols and do not interoperate with each other.
Not phone-verified; parked two-phone test still required.

## ThrottleTrail Space features in Android (local equivalents)
Spec: throttletrail-space-complete.md (v57). EXCEPTION honoured: NO
bottom-right floating Talk/PTT button or overlay anywhere (v53 revert);
Talk via home Talk tile, Explore Talk/Storm Talk, Live GPS Talk button,
and Talk-screen PTT/presets only. Emergency preset banner remains.
Covered on-device: 5 tabs + tab resize 80-140%; home range/bars/ODO/
mileage/petrol-per-km/totals/last ride/Start GPS/Talk/SOS/Drive card/
Upload-Export-Merge-AddFuel; Previous + trip detail (route/speed/lean/
temp/altitude series in backup), merge, import centre (GPX/KML/CSV/JSON/
Maps link paste preview+dedupe); Live GPS start/pause/resume/finish,
segments, recovery, destination, live stops, GPX export, parking;
Explore (Talk/Storm Talk/Space/Live GPS/Cluster/Plan/SOS/nearby/Expenses/
Speedo/Group/Memories/AI/Helmet/Music/route ideas/weather/petrol price);
Garage fuel/service/maintenance template/documents masked last-4/
emergency contacts/profile/thermals/motion/papers; Talk v2 + Storm Talk
Voice/Video/Data, presets 26, floor/priority/private/emergency, KPI/Opus;
backup zip import/export + Drive SAF auto-export/retry; SOS TEST log;
notifications, checklist, reservations, receipts, trip log/story.
Space-only server features that cannot run inside Android, with local
equivalent: durable DB/blob storage -> TTStore/TripStore/FuelStore/files;
90 server actions -> on-device CRUD screens; same-origin Talk relay +
voice rooms/seats/signals -> MQTT/WebRTC Talk v2 + Storm directory sync;
owner-email crash alerts -> TEST log + share sheet, contacts never
auto-notified; Drive event webhook/Zapier pull -> Drive SAF folder
auto-export + manual Refresh/export (no public webhook in app);
shared-viewer access routing/document redaction -> single-owner phone,
documents masked locally, nothing shared; AI web-search assistant ->
in-app AI screen (honest offline limits); fuel/invoice photo extraction
-> manual confirm-before-save entry with gallery photo kept on phone;
petrol-price web lookup -> last-receipt fallback + labelled web search.
Not phone-verified; parked two-phone Talk + GPS test still required.
