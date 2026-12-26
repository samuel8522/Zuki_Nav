# StormTrail directory and communications architecture (development)

- MCPTT voice: separate room namespace and audio-only group transmission. MCVideo: independent room and explicit push-video camera session, muted/stopped when released; MCData: separate message/receipt channel, no microphone or camera. Consumer MCX-inspired services, not FRMCS compliant.
- Shared directory: one private workspace ID and four-digit PIN for initial sign-in; per-install encrypted session. Separate rider call signs. Group metadata must persist and synchronize between devices; no raw media in Google Drive or database. Auth PIN verification has a persistent attempt limit, and an unguessable workspace ID. Private store or database, authenticated API, HTTPS, compare-and-update for concurrent group operations.
- Nearby: no cloud sign-in; use separate short pairing PIN on an already shared hotspot/Wi-Fi Direct link, with ECDH and in-person safety code verification. Random room code exchanged behind the scenes. No carrier PC5 claim.
- Top bar: measured per-link WebRTC RTT and packet loss where available, otherwise unavailable. No fabricated radio signal or one-way delay.
- A foreground communication service for Android is a distinct engineering milestone, with user-visible notification, hold-to-talk key action where supported, explicit stop, and no background camera. WebView lifecycle alone cannot guarantee screen-off audio. Real hardware, cross-carrier and locked-screen tests required before calling the feature working.
- A managed TURN service (time-limited credentials) is required for reliable media through restrictive carrier NAT/firewalls. Direct ICE alone is not sufficient; directory hosting cannot relay RTP.

## Directory deployment
Private Vercel Hobby project stormtrail-group-directory, dedicated private Blob store. The source endpoint implements HMAC-authenticated expiring sessions, workspace ID and four-digit PIN with persistent five-attempt lockout, client AES-GCM encrypted directory, revision compare-and-swap. Deployment has been tested with two independent sessions and temporary synthetic data, then cleared. No production credentials are kept in this repository. The workspace ID/PIN are sent only to the owner. A full multi-user membership service and TURN media relay are not part of this API.

Tests: `node tests/directory.test.js` (local storage mock). Android client mock tests live in the parent tests directory.
