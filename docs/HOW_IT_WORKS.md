# How Let's-Connect works

A plain-language tour of how two phones find each other, prove who they are, and carry
voice and chat. The exact byte-level rules are in [`protocol-v1.md`](protocol-v1.md); this
document explains the *why*.

## 1. The big picture

```
  Phone A                                                    Phone B
 ┌───────────────┐        same Wi-Fi, or NetBird VPN        ┌───────────────┐
 │ Let's-Connect │◄────────── TCP :47100  (control) ───────►│ Let's-Connect │
 │               │◄────────── UDP :47100  (voice)   ───────►│               │
 └───────────────┘                                          └───────────────┘
```

- **No server.** The phones talk directly to each other.
- **The network only has to deliver packets between two IP addresses.** On one Wi-Fi network
  that's automatic. Over the internet, NetBird gives each phone a stable private address
  (`100.x.x.x`) and handles NAT traversal and encryption (WireGuard). The app sees what
  looks like one flat network.
- Two channels, each picked for its job:
  - **TCP (control):** pairing, keepalive, who may talk, and chat. These messages must
    arrive, and in order.
  - **UDP (voice):** audio frames. Late audio is useless, so a lost packet is never resent.
    It is concealed and playback moves on.

## 2. Identity: why a fingerprint when we already have the IP?

**The IP address says *where* a phone is. The identity key says *who* it is.** You need both.

On first launch, each phone creates a cryptographic key pair (Ed25519):

- The **private key** never leaves the phone. It is stored encrypted with a key held in the
  Android Keystore.
- The **public key** (32 bytes) *is* the phone's identity.
- The **fingerprint** is a short, readable summary of the public key (the first bytes of its
  SHA-256 hash), e.g. `3f2a 91c0 77de 0b1e 55aa`. It exists only so a human can compare it.

### Why the IP alone is not enough

| Situation | IP-only app | With identity keys |
|-----------|-------------|--------------------|
| Your friend's phone gets a new IP from the Wi-Fi router, and another phone gets the old one | You start talking to a stranger | The stranger can't prove the key, so the connection is refused |
| Someone on the same café Wi-Fi connects to port 47100 | Accepted | Refused: unknown key |
| Your friend's IP changes (new network, VPN reconnect) | Connection breaks for good | The friend dials *you*, proves the same key, and you accept |
| A future relay server sits in the middle | Every peer looks like the server's IP | Each peer is still identified by its key |

### How pairing uses it ("trust on first use")

1. You give the app only an IP. On the first successful connection, each phone **pins** the
   other's public key and saves it next to the address.
2. From then on, every connection must prove that pinned key (see the handshake below). The
   IP becomes just a hint for where to dial.
3. **The fingerprint is how you check that first pairing.** Your own fingerprint is on the
   pairing screen and in Settings. The paired phone's fingerprint is on the Talk screen and
   in Settings. If the two phones show matching fingerprints for each other, nobody was in
   the middle during pairing.
   You don't have to compare them. On your own NetBird network the risk is small. But it is
   the only way to be *certain*.

## 3. Connecting: the handshake

Each phone listens on port 47100. A phone with a saved peer address keeps dialing it until it
connects. The handshake is symmetric: both sides do exactly the same steps.

```
 A                                                  B
 │── HELLO (version, A's public key, name, random nonceA) ─►│
 │◄─ HELLO (version, B's public key, name, random nonceB) ──│
 │── AUTH  (A signs nonceA+nonceB+both keys) ───────────────►│  B checks A's signature
 │◄─ AUTH  (B signs nonceB+nonceA+both keys) ────────────────│  A checks B's signature
 │        each side: "is this key the one I trust?"          │
 │── READY ─────────────────────────────────────────────────►│
 │◄─ READY ──────────────────────────────────────────────────│
 │                        connected                          │
```

- **The random nonces** make every handshake unique, so a recorded old handshake can't be
  replayed.
- **The signature** proves the other side holds the private key for the public key it claims.
  Claiming someone else's key is easy; signing with it is impossible without their phone.
- **READY** means "I checked you and I accept you". A phone counts the connection as up only
  once it has *received* READY. Without this step, a dialer could think it was connected
  just before the other side rejected it.
- If the key doesn't match the pinned one, or the phone isn't in pairing mode for an unknown
  device, it sends `GOODBYE(UNTRUSTED_PEER)` and hangs up. The other phone shows "The other
  device refused the connection".
- **Both phones dialing at the same moment** gives two connections. Both phones apply the
  same fixed rule (keep the one dialed by the phone with the lower key) and close the other,
  without needing to talk about it.

## 4. Staying connected

- **Keepalive:** each side sends `PING` every 2 s, and the reply `PONG` gives the round-trip
  time shown on the Talk screen ("Connected · 42 ms").
- **Dead link detection:** if nothing at all arrives for 15 s, the connection is closed.
- **Reconnect:** the dialer retries after 0.5, 1, 2, 4, 8, then every 15 s (with a little
  randomness so two phones don't retry in lockstep). Both phones know each other's address
  after pairing, so whichever comes back first reconnects.
- **Network changes:** when Android reports a change (Wi-Fi ↔ mobile data, VPN up), the app
  immediately pings the peer and retries dialing, instead of waiting for timeouts.
  NetBird keeps the `100.x` address the same, so often the link survives the switch without
  reconnecting at all.
- **Background:** a foreground service (the notification), a wake lock and a low-latency
  Wi-Fi lock keep the link alive with the screen off.

## 5. Talking: floor control

Only one person can talk at a time. That's the "floor". Each phone is in one of four states:

```
            press                      GRANT
  IDLE ───────────────► REQUESTING ──────────────► TALKING
   ▲  ▲                     │ DENY / 6 s timeout      │ release / max talk time
   │  └─────────────────────┘                         │
   │                                                  │
   └────────────── RELEASE / 8 s without audio ◄── LISTENING ◄── peer's REQUEST
```

What happens when you hold the button:

1. Your phone sends `FLOOR_REQUEST` **and starts recording at once**. Audio is buffered, so
   your first word isn't cut off while waiting for an answer.
2. The other phone, if idle, answers `FLOOR_GRANT` and gets ready to play.
3. On the grant you hear the short "talk permit" beep. Buffered audio is sent, then live audio.
4. When you let go, your phone sends `FLOOR_RELEASE` and an end marker in the audio stream.
   The other phone plays what's left, then the "roger" beep.

Special cases:

- **The other side is talking:** your button is disabled. A request that arrives anyway is
  answered `FLOOR_DENY(BUSY)`.
- **Both press at the same instant:** both requests cross on the wire. The phone with the
  lower key wins and the other phone becomes the listener. Both phones apply the same rule, so
  they always agree. The loser sees "You both pressed at once".
- **No answer within 6 s:** the request is dropped ("The other device didn't answer").
- **Max talk time** (Settings, 5–120 s) stops the transmission automatically.
- **Connection lost mid-talk:** both sides reset to idle.

## 6. Voice: from microphone to speaker

```
 mic ─► AudioRecord ─► 20 ms frames ─► Opus encoder ─► UDP packet ──► network
        (echo cancel,    320 samples     ~20 kbps        token, burst,
         noise suppr.)   at 16 kHz                       seq number
                                                                         │
 speaker ◄─ AudioTrack ◄─ Opus decoder ◄─ jitter buffer ◄── UDP packet ◄─┘
                          (or loss        (reorders, waits
                           concealment)    60 ms, drops late)
```

- **Opus** is the codec used by WhatsApp, Discord and WebRTC. At about 20 kbps it sounds
  clearly better than the old app's raw audio, which used 256 kbps (more than 10× the data).
- **Every packet carries:**
  - an **audio token**: a random number the receiver gave out in its HELLO, so stray or
    spoofed packets are dropped
  - a **burst id**, one per press of the button
  - a **sequence number**, so the receiver can put packets back in order and spot gaps
- **The jitter buffer** smooths out uneven network timing:
  - Playback starts once about 60 ms of audio has arrived.
  - A missing packet is replaced by Opus "packet loss concealment", which is barely audible
    for one or two packets.
  - On a shaky network the buffer grows (up to 200 ms). On a steady one it shrinks back.
  - If audio piles up, the oldest is dropped, so **delay can never build up**. That was the
    main problem with sending audio over TCP.
- **Audio routing:** while audio flows, the phone switches to voice-call mode (which enables
  the echo canceller). Sound goes to a headset if one is connected, otherwise to the speaker
  or earpiece (toggle on the Talk screen).

## 7. Chat

Text messages go over the TCP control channel. The receiver answers each message with
`TEXT_ACK`, which turns the clock icon into the "delivered" double tick. A message still
unacknowledged when the link drops is marked "Not delivered". Chat history currently lives
in memory only, so it's cleared when the app process ends.

## 8. Security: what is and isn't protected (v1)

| Threat | Protected? | How |
|--------|-----------|-----|
| Stranger connecting to your phone | Yes | Unknown keys are refused unless you turned on "Allow a new device" |
| Someone pretending to be your paired phone | Yes | They can't sign with its private key |
| Eavesdropping over the internet | Yes, via NetBird | WireGuard encrypts everything between the phones |
| Eavesdropping on the same Wi-Fi without NetBird | **Audio only, if you turn it on** | Settings → Encryption: both phones use the same passphrase, and the voice is encrypted (ChaCha20-Poly1305). Chat is not encrypted at the app layer |
| Man in the middle during the *first* pairing | Only if you compare fingerprints | Trust on first use |

**Recommendation:** use NetBird even when both phones are on the same Wi-Fi.

### Audio encryption in practice

1. On both phones: Settings → Encryption. Type the same passphrase (or press **Generate** on one
   phone, copy it, and type it on the other), press **Save**, then turn on **Encrypt audio**.
2. Compare the 4-character **key check code** shown on both phones. If it differs, a passphrase has a typo.
3. If one phone has encryption off, or the passphrase differs, the other phone hears static instead
   of speech and shows a red open-lock warning on the main screen.

## 9. Key numbers

| What | Value |
|------|-------|
| Port (TCP and UDP) | 47100 |
| Handshake timeout | 10 s |
| Keepalive / dead link | ping every 2 s / closed after 15 s of silence |
| Reconnect backoff | 0.5 → 1 → 2 → 4 → 8 → 15 s (±20 %) |
| Floor request timeout | 6 s |
| Audio | Opus, 16 kHz mono, 20 ms frames, ~20 kbps |
| Jitter buffer | starts at 60 ms, adapts between 40 and 200 ms, hard cap 300 ms |
| Pre-grant audio buffer | up to 1 s |
| Data use while talking | roughly 40–50 kbps including packet headers and WireGuard |

## 10. Where the code is

| Module | What it contains | Runs on |
|--------|------------------|---------|
| `protocol/` | Message formats (`FrameCodec`, `AudioPacket`), identity and signatures (`Identity`), floor control state machine (`FloorController`), `JitterBuffer` | Plain JVM, unit-tested |
| `engine/` | `LinkEngine`: sockets, handshake, reconnect, keepalive, audio send/receive, Opus codec | Plain JVM, tested with two engines over real sockets |
| `link-android/` | Android pieces: microphone and speaker (`AndroidAudioIo`), audio routing, beeps, Keystore-protected identity, saved peer, network change monitor, `LinkRepository` (what the UI talks to) | Android |
| `app/` | Foreground service (`LinkService`), notification, Compose screens: Pair, Talk, Chat, Settings, About | Android |

The design keeps all protocol logic out of Android code, so it can be tested on a computer
in seconds, and a future server can reuse the same `protocol` module.

## 11. What comes next

- **Groups and a relay server:** the server speaks the same protocol and becomes the
  arbiter for floor requests. The phones treat it as their single peer.
- **Pairing by QR code:** carries the key too, so there's no trust-on-first-use window.
- **App-layer encryption (v2):** for use without NetBird.
- **Hardware PTT buttons and Bluetooth headset buttons.**
