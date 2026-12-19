# Let's-Connect Link Protocol v1

Status: **draft, phase 1** (two devices, direct IP: LAN or NetBird overlay).

## 1. Goals and non-goals

Goals
- Push-to-talk between two devices over any IP network where they can reach each other
  (same LAN, NetBird/WireGuard overlay, later a relay server).
- Bounded mouth-to-ear latency (target < 300 ms on a healthy overlay link).
- Fast, automatic recovery from network changes (Wi-Fi ↔ cellular, NetBird reconnects).
- Peers identified by cryptographic identity, never by IP address.
- Versioned, typed, forward-compatible wire format.

Non-goals for v1
- Groups (> 2 devices). The message set is designed so a relay server can arbitrate later.
- Transport encryption at the app layer. v1 relies on NetBird/WireGuard (or a trusted LAN).
  Peer *authentication* is done at the app layer (Ed25519). Noise-based encryption is planned for v2.

## 2. Architecture

```
 ┌──────────── device A ────────────┐            ┌──────────── device B ────────────┐
 │ AudioIo (AudioRecord/AudioTrack) │            │                                  │
 │ OpusCodec · JitterBuffer         │            │                                  │
 │ FloorController (state machine)  │            │                                  │
 │ LinkEngine                       │            │                                  │
 │   ├─ control: TCP :47100  ◄──────┼── frames ──┼──► one connection per peer pair  │
 │   └─ audio:   UDP :47100  ◄──────┼─ datagrams ┼──► Opus, 20 ms frames            │
 └──────────────────────────────────┘            └──────────────────────────────────┘
```

- **Control channel**: one TCP connection per peer pair. Carries handshake, keepalive, floor control, text.
- **Audio channel**: UDP datagrams. Lost packets are concealed, never retransmitted.
- Default port **47100** for both TCP and UDP. The UDP port actually used is announced in `HELLO`.

## 3. Identity and trust

- Each install generates an **Ed25519** key pair. The 32-byte public key is the device identity.
- Fingerprint: first 10 bytes of `SHA-256(publicKey)`, shown as 5 groups of 4 hex chars.
- Trust model v1: the app keeps a list of paired peers `{identityKey, name, addressHints}`.
  - A peer added by address only (no key yet) is **pinned on first successful handshake** (TOFU),
    and the user is shown the fingerprint.
  - A later handshake from that address with a different key is rejected (`UNTRUSTED_PEER`).
  - Pairing by QR code (which carries the key) avoids the TOFU window.

## 4. Control channel framing

Every frame:

```
u32  length        // bytes that follow, = 1 + payload length, big-endian, 1..65536
u8   type
...  payload       // type-specific, big-endian
```

Encodings used inside payloads: `u8/u16/u32/i64` big-endian; `bytes(n)` fixed length;
`str` = `u16 length` + UTF-8 bytes.

A frame whose length is out of range is a fatal protocol error: the connection is closed
(the stream cannot be resynchronised). Unknown `type` values are **ignored** (forward compatibility).
Known types with trailing bytes beyond what the receiver understands are accepted (fields may be appended in
later minor revisions).

### Message types

| Type | Name | Payload |
|-----:|------|---------|
| 0x01 | HELLO | `u16 protocolVersion, u16 minProtocolVersion, bytes(32) identityKey, str displayName, bytes(32) nonce, u16 udpPort, u32 audioToken, i64 capabilities` |
| 0x02 | AUTH | `bytes(64) signature` |
| 0x03 | GOODBYE | `u16 reason, str detail` |
| 0x04 | READY | (empty) |
| 0x10 | PING | `u32 id, i64 senderMonotonicNanos` |
| 0x11 | PONG | `u32 id, i64 echoedMonotonicNanos` |
| 0x20 | FLOOR_REQUEST | `u32 burstId` |
| 0x21 | FLOOR_GRANT | `u32 burstId` |
| 0x22 | FLOOR_DENY | `u32 burstId, u16 reason` |
| 0x23 | FLOOR_RELEASE | `u32 burstId` |
| 0x30 | TEXT | `i64 messageId, i64 sentAtEpochMs, str text` |
| 0x31 | TEXT_ACK | `i64 messageId` |
| 0x32 | TEXT_READ | `i64 messageId` |
| 0x33 | CONTACT_REMOVED | (empty). The sender removed the receiver from its contacts; the receiver removes the sender too. Sent just before GOODBYE, only on an authenticated session |
| 0x40 | PROFILE | `u16 avatarId`. Which built-in avatar the sender uses. Sent right after connecting and whenever it changes |

GOODBYE reasons: `0 NORMAL, 1 VERSION_MISMATCH, 2 AUTH_FAILED, 3 UNTRUSTED_PEER, 4 DUPLICATE_CONNECTION, 5 PROTOCOL_ERROR, 6 SHUTDOWN`.
FLOOR_DENY reasons: `1 BUSY, 2 COLLISION_LOST, 3 NOT_CONNECTED`.

### Avatars

The app ships a set of drawn avatars (12 in this version). After connecting, each side sends PROFILE with the index of
the one it uses, and the other phone remembers it per contact. Only a number travels; the picture is drawn locally.
A phone that has not chosen one uses an avatar derived from its identity key, and an index this version does not know
is replaced by the one derived from the contact's key, so new avatars can be added later without breaking older phones.

### Friend discovery (UDP, same port as audio)

Two small datagrams on the audio UDP port, told apart from audio by their magic number `0x4C44` (audio is `0x4C43`):

| Type | Layout |
|---|---|
| 1 PROBE | `u16 magic | u8 version=1 | u8 type=1 | u32 nonce` |
| 2 REPLY | `u16 magic | u8 version=1 | u8 type=2 | u32 nonce | u16 avatarId | u16 tcpPort | 32 B identity key | u16 nameLength | name (UTF-8, at most 64 bytes)` |

A phone that wants to find friends sends a PROBE to every peer address NetBird lists (twice, about 1.5 s apart) and
collects REPLYs with the same nonce for about 3 s. A phone answers only while "Visible to others" is on, and at most once
per 800 ms per source. A reply is a suggestion, not proof: the identity key in it is checked by the normal handshake on
the first connection, so a forged reply can only create a contact that never connects. Adding a discovered phone then
follows the usual rules (the other side sees a connection request). Older versions ignore these datagrams.

### Connection requests

An unknown device that completes the handshake (so its key is proven) is answered with
`GOODBYE(UNTRUSTED_PEER)` as before, but the receiving app is told who it was (key, name, address).
The user may accept: the device is then pinned as a contact, and its next connection attempt succeeds.
Nothing is kept in the protocol; a declined device is simply ignored for ten minutes.

## 5. Handshake

The handshake is symmetric: dialer and acceptor do the same thing.

```
A → B  HELLO(vA, keyA, nameA, nonceA, udpA, tokenA)
B → A  HELLO(vB, keyB, nameB, nonceB, udpB, tokenB)
A → B  AUTH(sign_A("LCv1-auth" ‖ nonceA ‖ nonceB ‖ keyA ‖ keyB))
B → A  AUTH(sign_B("LCv1-auth" ‖ nonceB ‖ nonceA ‖ keyB ‖ keyA))
A → B  READY        (A verified B's signature and trusts keyB)
B → A  READY        (B verified A's signature and trusts keyA)
```

A connection is established only after a side has **sent and received** READY. Without this
step the dialer could finish AUTH and believe it is connected while the acceptor is still deciding
to reject it.

- Each side sends its HELLO immediately on connect, without waiting for the peer.
- Version: the session uses `min(vA, vB)`. If that is below either side's `minProtocolVersion` → `GOODBYE(VERSION_MISMATCH)`.
- The signed transcript binds both fresh nonces and both keys, so an AUTH cannot be replayed.
- After verifying the peer's AUTH, the side checks trust (§3). On failure → `GOODBYE(UNTRUSTED_PEER)` and close;
  otherwise it sends READY.
- The whole handshake must complete within **10 s**, else the connection is closed.
- `audioToken` is a random u32 chosen by each side. UDP audio sent **to** a side must carry **that side's**
  token. Datagrams with an unknown token are dropped.

### Duplicate connections (glare)

If both sides dial at the same time, two authenticated connections exist for the same pair.
Each side keeps the connection **dialed by the peer with the lexicographically lower identity key**
and closes the other with `GOODBYE(DUPLICATE_CONNECTION)`. Both sides evaluate the same rule,
so they agree without further messages.

## 6. Liveness

- Each side sends PING every **2 s**. The peer answers with PONG echoing the timestamp, which gives RTT.
- If **no frame of any type** arrives for **15 s**, the connection is considered dead and closed.
- Monotonic clocks only. Wall-clock time is never compared across devices.

## 7. Reconnection

The side that has an address for the peer keeps dialing:

- Backoff: 0.5, 1, 2, 4, 8, 15 s (capped), each with ±20 % random jitter.
- Backoff resets after a session that lasted ≥ 10 s.
- Network change (Android `ConnectivityManager` callback) or app foreground → retry **immediately**.
- Both sides may dial. Glare resolution (§5) removes the duplicate.

## 8. Floor control (two peers)

State per side: `IDLE`, `REQUESTING(burst)`, `TALKING(burst)`, `LISTENING(burst)`.

| Event | From state | Action |
|-------|-----------|--------|
| PTT pressed | IDLE | new `burstId`, send FLOOR_REQUEST, start capturing into a pre-grant buffer → REQUESTING |
| PTT pressed | LISTENING | refuse locally (busy) |
| FLOOR_GRANT(b) | REQUESTING(b) | flush buffered audio, stream live → TALKING |
| FLOOR_DENY(b) | REQUESTING(b) | discard buffer → IDLE (or LISTENING if collision lost) |
| request timeout 6 s | REQUESTING | discard → IDLE |
| PTT released | REQUESTING/TALKING | send FLOOR_RELEASE → IDLE |
| FLOOR_REQUEST(b) | IDLE / LISTENING | send FLOOR_GRANT(b) → LISTENING(b) |
| FLOOR_REQUEST(b) | TALKING | send FLOOR_DENY(b, BUSY) |
| FLOOR_REQUEST(b) | REQUESTING(own) | **collision**: the side with the lower identity key wins. Winner: FLOOR_DENY(b, COLLISION_LOST), stays REQUESTING and waits for the peer's GRANT. Loser: FLOOR_GRANT(b), drops its own request → LISTENING(b) |
| FLOOR_RELEASE(b) | LISTENING(b) | → IDLE |
| no audio for 8 s | LISTENING | → IDLE (stale floor) |
| max talk time reached | TALKING | send FLOOR_RELEASE → IDLE |
| connection lost | any | → IDLE |

Capture starts on press, so the first syllable is not lost while waiting one RTT for the grant.
At most 1 s of audio is held in the pre-grant buffer.

## 9. Audio datagrams

```
u16  magic = 0x4C43 ("LC")
u8   version = 1
u8   type = 1 (OPUS)
u32  audioToken      // receiver's token from its HELLO
u32  burstId
u32  seq             // starts at 0 for every burst, +1 per 20 ms frame
u8   flags           // bit0 = first frame of burst, bit1 = last frame of burst, bit2 = payload encrypted
...  payload         // one 20 ms Opus frame; or, with bit2 set, the encrypted form below
```

- Codec: Opus, 16 kHz, mono, 20 ms frames, VoIP mode, ~20 kbps VBR, complexity 5.
  Loss is handled by decoder concealment (PLC); in-band FEC is reserved for a later revision.
- Audio captured while waiting for FLOOR_GRANT is held (≤ 1 s) and sent with seq 0.. once granted.
- The burst ends with one silent frame carrying the LAST flag, sent 3 times (duplicates are dropped by seq).
- The receiver drops datagrams from bursts other than the current `LISTENING` burst.

### Optional audio encryption (pre-shared passphrase)

Both users may type the same passphrase and switch encryption on. Only the audio payload is
encrypted; the control channel (including chat) is not.

- **Key:** `PBKDF2-HMAC-SHA256(passphrase, salt="LetsConnect-audio-v1", 120 000 iterations) → 32 bytes`.
- **Cipher:** ChaCha20-Poly1305. With flag bit2 set the payload is
  `u32 epoch | ciphertext | 16-byte tag`.
- **Nonce (12 bytes):** `epoch | burstId | seq`. `epoch` is chosen at random by the sender for each burst,
  so a (key, nonce) pair cannot repeat even though burst ids restart after an app restart.
- **Associated data:** the 17 header bytes (with bit2 set). They stay readable, but changing any
  of them makes the tag fail.
- **Key check code:** the first 2 bytes of `SHA-256("LCv1-check" | key)` as 4 hex characters. Owners
  compare it to confirm they typed the same passphrase.
- **Both sides must agree.** A receiver plays a datagram only if "encrypted" matches its own setting
  and the tag verifies. Anything else (peer plain, we encrypt; peer encrypts, we are plain; or a
  different key) is replaced by locally generated static so the user hears that something is wrong,
  and the app shows a warning. The flag is ignored by older builds, which will decode the
  ciphertext as noise.
- No forward secrecy: anyone who records the traffic and later learns the passphrase can decrypt it.

### Receive-side jitter buffer

- Playout starts once `target` frames are buffered (start 3 = 60 ms) or the end marker arrives.
- Missing frame with later frames present → Opus packet-loss concealment.
- Underrun: up to 5 concealed frames, then pause and re-buffer; `target` increases by 1 (max 10).
- After 250 consecutive clean frames, `target` decreases by 1 (min 2).
- More than 15 frames buffered → oldest are dropped. Latency stays bounded, never builds up.

## End-to-end encrypted chat

Chat text and the audio-key offer never travel in the clear. Right after READY each side sends
`KEY_EXCHANGE (0x50)`: `ephemeral X25519 public key (32) | Ed25519 signature (64)`. The signature covers
`"LCv1-e2e" | own identity key | peer identity key | ephemeral key`, so an offer cannot be replayed
into another conversation or signed by anyone but the contact.

Both sides compute the X25519 shared secret and hash it (SHA-256, with a label) together with both
identity keys and both ephemeral keys, ordered by identity key, into one key per direction and a
6-byte security code shown as `A3F2 91C0 77DE`. The code is the same on both phones. The key pairs
live for one connection only (forward secrecy).

`SECURE (0x51)`: `u64 counter | ChaCha20-Poly1305(frame of the inner message)`. The nonce is the counter,
the associated data is `"LCv1-msg"`. A receiver accepts only a counter higher than the last one it saw.
Only `TEXT` and `AUDIO_KEY (0x52)` are accepted inside an envelope; a plain `TEXT` or `AUDIO_KEY`
is ignored. A peer that does not send `KEY_EXCHANGE` (an older app) cannot chat.

## 10. Future: relay server

The server terminates the same control protocol (HELLO/AUTH with its own key), forwards
TEXT and audio datagrams, and becomes the floor arbiter (it answers FLOOR_REQUEST itself).
Clients need no protocol change beyond treating the server as their single peer.

## Sessions on request

Nothing connects by itself. The caller dials the contact once, the handshake runs as usual, and then the
caller sends `SESSION_REQUEST (0x60)`. All five messages have an empty payload.

| Type | Name | Sent by | Meaning |
|---|---|---|---|
| 0x60 | SESSION_REQUEST | caller | asks to open a session; the callee rings |
| 0x61 | SESSION_ACCEPT | callee | the session is open |
| 0x62 | SESSION_DECLINE | callee | refused; the connection closes |
| 0x63 | SESSION_CANCEL | caller | withdraws an unanswered request; the callee stops ringing |
| 0x64 | SESSION_END | either | closes an open session; the contact is kept |

Until the session is open only Ping/Pong, the key exchange, Profile, Goodbye and these messages are handled;
floor control, chat and the audio key are ignored. A request that is not answered within 45 s is withdrawn by
the caller. A connection that sends no request within 5 s is closed. A phone that is in a session with another
contact refuses a new connection with `DUPLICATE_CONNECTION` (shown as "busy"). If both phones call each other
at once, the surviving connection is treated as accepted on both sides. Peers that do not know 0x60-0x64
ignore them.
