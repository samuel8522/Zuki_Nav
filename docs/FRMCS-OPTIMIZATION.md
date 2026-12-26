# FRMCS optimization roadmap — honest consumer-internet adaptation

Source: Sammy/employee screenshots, 26 Dec 2026. Talk today is WebRTC
peer-to-peer media + MQTT-over-WSS signaling (Talk v2, hashed topic,
AES-GCM payloads), shared with ThrottleTrail Space. There is **no IMS
core, SIP server, MCPTT application server or credentials**, and a
consumer Android app cannot access the IMS PDN, request 5QI QoS flows,
or use ProSe PC5 sidelink. Those are carrier/device-provisioned. This
app therefore implements the real equivalents below and does **not**
claim FRMCS/MCPTT certification or IMS/PC5 operation.

## 1. Session setup < 1000 ms (roadmap: SIP/IMS)
- Pre-warm: signaling connection + ICE candidate pool (8) and
  `bundlePolicy: max-bundle`, `rtcpMuxPolicy: require` so media sockets
  are pre-allocated and probing is minimized; mic acquired at join so
  PTT does not wait on `getUserMedia`.
- Implicit floor grant: when the floor is free (or priority pre-empts),
  PTT grants locally at key-down and announces it — no round trip before
  speaking (early-media equivalent).
- Compact headers: floor messages carry short-key fields
  (`f:{pt:204,a:"g",h,p,q}`) inside the existing encrypted v2 envelope;
  older Space/app peers ignore the extra field (interop kept).
- KPI: join→live time is measured and shown against the 1000 ms target.
- Not possible here: IMS registration/IPsec SAs, 5QI 65/69 flows,
  SigComp on SIP (no SIP stack running — see §4 scaffold).

## 2. Floor control < 150 ms (roadmap: RTCP APP PT=204)
- Floor request/grant/release are sent immediately on key-down/up, never
  batched behind a periodic scheduler or jitter buffer (control path is
  separate from media).
- Adaptive T100/T101-style retransmission: resend at 40 ms, then 50 ms,
  90 ms, 160 ms until the floor state settles (max 4 attempts). Peers
  treat repeats idempotently.
- DSCP EF (46 / traffic class 0xB8) is attempted on a pre-allocated UDP
  socket natively, bound directly to the active Android OS network
  handle via `Network.bindSocket` (ephemeral source port on the intended
  interface, avoiding default-routing/NAT surprises; the future PJSIP
  layer exposes the same as `SipEngine.bindNetwork`). Whether the
  carrier honours EF or maps it to 5QI 69
  is network policy and cannot be forced from the app. WebRTC media
  sockets inside the WebView cannot be DSCP-marked by the app.
- KPI: PTT key-down→floor-grant time + retry count shown vs 150 ms.

## 3. Off-network fallback (roadmap: ProSe PC5)
- `FrmcsNetworkMonitor` watches validated internet / Wi-Fi LAN /
  cellular (ConnectivityManager) and signal level (TelephonyManager,
  only if permission already granted) and tells Talk the mode:
  ONLINE → MQTT+WebRTC; LAN_ONLY → keep peer-to-peer media on the LAN,
  decentralized floor arbitration (deterministic priority/time/id rule,
  same on every phone); OFFLINE → presets queue, helmet Bluetooth route
  stays ready.
- Signal monitoring uses `TelephonyCallback` (API 31+, only when
  READ_PHONE_STATE is already granted) feeding a hysteresis state
  machine ONLINE → DEGRADED → OFF_NETWORK; OFF_NETWORK is the
  switch-to-PC5 point on a provisioned device and the LAN/offline
  fallback point here. JNI boundary: `SipEngine.onSignalStateChanged`
  / `switchToProSePc5`.
- Direct-mode config (`ProSeDirectConfig`): provisioned L2 group ID /
  multicast IPv6 fields exist but stay null — no operator profile, and
  none are invented. The LAN equivalent derives both deterministically
  from the channel-code hash (`derived-<hash>`, `ff02::<hash>` link-local
  multicast) so all riders on one code share the same local floor-
  arbitration group. JNI boundary: `SipEngine.bindProSeDirectMode`.
- Not possible here: ProSe PC5 sidelink, IMS PDN binding switch,
  TS 24.379 off-network call control on sidelink. Bluetooth in this app
  is the helmet headset audio link, not phone-to-phone mesh.

## 4. Android JNI & PJSIP layer (disabled scaffold)
`SipPjsipScaffold` holds the exact `config_site.h` flags and the JNI
boundary (`SipEngine`), disabled until a testbed exists:

```c
#define PJ_CONFIG_ANDROID 1
#define PJSIP_HAS_DIGEST_AKA_AUTH 1   /* libmilenage, ISIM/USIM AKA */
#define PJSIP_ENCODE_SHORT_HNAME 1
#define PJSIP_DONT_SWITCH_TO_TCP 1
#define PJMEDIA_AUDIO_DEV_HAS_OBOE 1  /* PJMEDIA -> Android Oboe */
```

No native PJSIP code is bundled (dual GPL/commercial licence, AKA needs
ISIM/USIM access, nothing to register to). Required before enabling:
registrar/P-CSCF, IMPU/IMPI + credentials, MCPTT server or off-network
profile, 5QI policy, licence choice. Native threads would attach via
`pj_jni_attach_jvm`; PTT key-down forwards through the zero-copy
`SipEngine.pttKeyDown()` boundary.

PTT key-down runs on a dedicated listener thread (`PttDirectPath`,
bypassing the general dispatcher; only the WebView call hops to the UI
thread) and the mic track + AudioContext are pre-warmed in standby at
page load, so key-down has no `getUserMedia`/audio warm-up. The future
JNI layer mirrors this as `SipEngine.nativeSendFloorRequest()` invoked
directly on the listener thread with `preOpenOboeStandby()` holding the
Oboe stream open.

## 5. Codec configuration (AMR-WB / EVS / Opus)
- Active on consumer internet (WebRTC): **Opus mono voice profile** —
  48 kHz, 1 channel, 32 kbps cap (sender `maxBitrate` + SDP
  `maxaveragebitrate=32000`), DTX on (`usedtx=1`), in-band FEC on
  (`useinbandfec=1`), stereo off, `ptime/maxptime 20 ms`. Opus is put
  first via `setCodecPreferences`; offer/answer SDP fmtp is munged to
  exactly this profile (`CodecConfig.applyOpusSdp`, mirrored in
  talk.html). Mic capture requests mono/48 kHz.
- Jitter: 20-60 ms low-latency window — receiver
  `jitterBufferTarget=40` / `playoutDelayHint=0.04` where the browser
  supports them; WebRTC's internal jitter buffer cannot be hard-set.
- **AMR-WB / EVS (employee spec, exact)**: AMR-WB 16 kHz,
  `octet-align=1`, `mode-set=0,1,2,3,4,5,6,7,8`, `ptime 20 ms`; EVS
  16 kHz `br=5.9-24.4;bw=nb-swb;evs-mode-switch=0`, `ptime 20 ms`.
  Declared in `CodecConfig.imsCodecPreferences` as **disabled**
  PJSIP/IMS preferences (priority 0) with full SDP lines and PJSIP
  jitter fields (`jb_init/jb_min_pre=20`, `jb_max_pre/jb_max=60` ms).
  They are never offered on WebRTC: no IMS core/registrar, no native
  AMR-WB/EVS codec bundled (EVS is licensed; PJSIP has no in-tree EVS).
- UI: Talk shows KPI line (setup/floor vs 1000/150 ms, retries, net
  mode) plus codec line (negotiated codec from getStats, profile,
  jitter window, AMR-WB/EVS disabled note, net mode); native Talk card
  repeats codec state. Floating PTT stays on every tab; hardware
  headset-hook / PTT key (229) now drives the same direct floor path
  while joined.

## Verification
KPI line in Talk shows measured setup/floor times on the phone — that
is the proof, not this document. Two-phone same-code test still decides
real latency on mobile data.

## 6. Join setup <1000ms + off-network LAN/Wi-Fi Direct + PC5 check
- Screenshot proof (Build 6): loopback setup 61ms, floor 3ms, but channel
  join KPI setup 2978ms. Cause: join awaited mic before connecting and
  tried brokers sequentially with backoff.
- Fix: Talk opened / app foreground prewarms signaling — EMQX and HiveMQ
  are raced in parallel, winner's MQTT session (DNS+TLS+CONNECT) is kept
  warm with ping keepalive; join then only subscribes. No warm socket:
  join races both brokers, first CONNACK wins. Key/topic derivation runs
  in parallel; mic/video never block live (listen-first, late mic flips
  transceiver to sendrecv). KPI line now shows join breakdown
  (key/socket-or-prewarmed/connack/mic/broker/LAN). Protocol unchanged.
- Off-network group call + emergency (consumer equivalent): the same
  encrypted v2 envelope is dual-sent over UDP multicast+broadcast
  (`LanTalkTransport`, port 47821, TTL 1, DSCP EF attempt, Wi-Fi network
  binding, multicast lock) on same Wi-Fi, hotspot, or a Wi-Fi Direct
  group (`WifiDirectHelper` create/discover/connect; Android consent
  dialog may appear). Floor, emergency, presets, hello and WebRTC
  offer/answer/ICE all ride it; receivers dedupe by message id. Photos
  stay internet-only (UDP size).
- Concrete deterministic test values (Sammy-authorized own group):
  derived from the channel topic hash, identical per code —
  L2 group `TT-L2-<12 hex>`, multicast IPv6 `ff02::<hash>`, IPv4
  multicast `239.x.x.x:47821`. Shown in Talk with a "ProSe test (LAN
  equivalent)" button reporting group, multicast, mode and send/setup/
  floor latency. Labelled test/LAN everywhere: **not carrier ProSe PC5**,
  no operator provisioning, no sidelink transmission.
- PC5 capability check (`Pc5Capability`, Talk screen button): public
  Android APIs only — device/API, telephony feature/radio/SIM/carrier,
  Wi-Fi Direct / Wi-Fi Aware / BLE features. Result states plainly that
  PC5/ProSe is not exposed to apps on the phone; modem capability is not
  guessed from chipset.

## 7. Session setup acceleration (pre-auth + pre-established media)
Goal: total setup well under 3 s cold, toward 1 s warm — the consumer
equivalent of SIP/IMS pre-registration + early media. Still **no IMS**:
no registrar, AKA, IPsec or 5QI; nothing below claims otherwise.
- Persistent warm signaling session: leaving a channel now unsubscribes
  but keeps the MQTT session (DNS+TLS+CONNECT) alive with ping
  keepalive; rejoin is subscribe-only. Talk-open/app-foreground prewarm
  (parallel EMQX/HiveMQ race, §6) covers the first join.
- Pre-authentication equivalent: channel AES-GCM key + hashed topic are
  derived before Join is tapped (while the code is typed, on Create, for
  the last code) and cached in memory only, never persisted. Join's auth
  wait is normally ~0 ms; KPI shows "auth pre-derived" vs measured ms.
- Pre-established media paths: a pool of 2 standby peer connections is
  built before any peer appears — audio transceiver, Opus preference,
  ICE candidate pre-gather already running. The first real peer adopts a
  warm transport; pool replenishes after adoption, is refreshed on
  network change, and entries older than 60 s are dropped (stale
  candidates never reused blindly).
- KPI breakdown now shows auth / key / signaling-or-prewarmed / connack /
  mic / media-standby / ICE pre-gather ms + candidate count / total vs
  3000 ms budget and 1000 ms target. `SetupBudget` (Kotlin, unit-tested)
  mirrors the cold-vs-warm estimate; `TTTalk.setupState()` exposes warm
  signaling, pre-auth cache and standby pool size for testing.
