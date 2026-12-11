# Built-in NetBird

The app can carry its link through a NetBird network of its own, so the NetBird app is not
needed on the phone. It uses NetBird's embeddable Go client in userspace mode: no VPN
permission prompt, no root, and only this app's traffic goes through the tunnel.

## Using it

1. In the NetBird dashboard, create a **setup key** (Setup Keys).
2. App → Settings → **NetBird** → turn on *Built-in NetBird* → paste the key →
   *Register and connect*.
3. The key is used once and is not stored. NetBird then keeps this phone's own keys in the
   app's private storage, and later starts need nothing.
4. The master **Connection** switch (Talk and Pair screens) starts and stops the tunnel and the
   link together. The Pair screen shows this phone's NetBird address (`100.x.x.x`) to give to
   the other phone.

*Remove this phone from NetBird* (Settings) deletes the identity and turns the connection off;
joining again needs a new key. Also delete the device in the dashboard.

The other phone must also be on NetBird, built-in or the NetBird app: both speak the same
protocol on port 47100.

## How it is built

- `netbird-bridge/`: Go module wrapping NetBird's `client/embed` for gomobile.
  `./netbird-bridge/build.sh` produces `app/libs/nbbridge.aar` (not committed, ~24 MB packed).
  Needs Go 1.26+, gomobile, NDK 23.1.7779620.
- `engine/Transport.kt`: the engine's TCP/UDP sit behind an interface. `SocketTransport` uses the
  phone's network; `app/.../netbird/NetBirdTransport.kt` uses the tunnel.
- `NetBirdManager` owns registration and lifecycle; `LinkService` brings the tunnel up first,
  then the link, and retries with 5/10/20/30 s pauses if NetBird is unreachable.

## Lessons from testing on a device

- The embed API demands a credential on **every** start, even when registered. For a
  registered phone the bridge passes the phone's own saved private key.
- NetBird uses *lazy connections*: peers show `Idle` until traffic first goes to them, then a
  tunnel is set up on demand (a few seconds). The first dial to a peer is slower for that reason.
- Cold start with a saved identity: ~9 s to online. Tunnels to some peers were **relayed**, not
  direct, which adds latency.

## Not verified yet

- Registering with a brand-new key through the Settings screen on a clean install.
- Switching between Wi-Fi and mobile data; the embedded client has no network-change monitor.
- Long background periods (Doze) and battery use.
- Release APK size (arm64 only; the library alone is ~24 MB packed, 54 MB native).
- minSdk is 26 (NetBird's library requires it).
