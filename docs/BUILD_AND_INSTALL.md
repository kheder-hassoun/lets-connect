# Build and install with adb

How to build Let's-Connect from source on Linux (Ubuntu) and install it on a phone with `adb`.
All commands run from the repository root unless stated otherwise.

## 1. One-time setup

### JDK and tools

```bash
sudo apt update
sudo apt install -y openjdk-21-jdk unzip wget adb
javac -version          # must print a version: the JRE alone is not enough
```

### Android SDK (command-line tools)

```bash
mkdir -p ~/Android/Sdk/cmdline-tools && cd ~/Android/Sdk/cmdline-tools
wget https://dl.google.com/android/repository/commandlinetools-linux-11076708_latest.zip
unzip commandlinetools-linux-*.zip && mv cmdline-tools latest && rm commandlinetools-linux-*.zip

cat >> ~/.bashrc <<'EOF'
export ANDROID_HOME=$HOME/Android/Sdk
export PATH=$PATH:$ANDROID_HOME/cmdline-tools/latest/bin:$ANDROID_HOME/platform-tools
EOF
source ~/.bashrc

yes | sdkmanager --licenses
sdkmanager "platform-tools" "platforms;android-35" "build-tools;35.0.0"
```

### Point the project at the SDK

```bash
cd ~/Documents/lets-connect
echo "sdk.dir=$HOME/Android/Sdk" > local.properties
chmod +x gradlew
```

Never run `./gradlew` with `sudo`: it leaves root-owned files in the project and in `~/.gradle`.

## 2. Build

```bash
./gradlew assembleDebug
```

Output: `app/build/outputs/apk/debug/app-debug.apk`

The first build downloads Gradle and every dependency, which can take a while. Later builds take seconds.

Release build (minified with R8; currently signed with the **debug** key, see `app/build.gradle.kts`):

```bash
./gradlew assembleRelease
```

Output: `app/build/outputs/apk/release/app-release.apk`

Run the protocol and engine tests (JVM only, no device needed):

```bash
./gradlew :protocol:test :engine:test
```

## 3. Connect a phone

### USB

1. On the phone: **Settings → About phone** → tap **Build number** 7 times to enable Developer options.
2. **Settings → System → Developer options** → turn on **USB debugging**.
3. Plug in the cable and accept the "Allow USB debugging?" prompt on the phone.

```bash
adb devices
```

The phone must be listed as `device`. If it shows as `unauthorized`, accept the prompt on the phone.
If it shows as `no permissions`, see [Troubleshooting](#7-troubleshooting).

### Wi-Fi (Android 11+, no cable)

On the phone: **Developer options → Wireless debugging → Pair device with pairing code**. Then:

```bash
adb pair <phone-ip>:<pairing-port>      # enter the 6-digit code shown on the phone
adb connect <phone-ip>:<debug-port>     # the port shown on the Wireless debugging screen
adb devices
```

## 4. Install and launch

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell monkey -p pro.devapp.walkietalkiek -c android.intent.category.LAUNCHER 1
```

Build and install in one step:

```bash
./gradlew installDebug
```

With two phones connected, select a phone by its serial (from `adb devices`):

```bash
adb -s <serial> install -r app/build/outputs/apk/debug/app-debug.apk
```

Or install on every connected phone:

```bash
for s in $(adb devices | awk 'NR>1 && $2=="device" {print $1}'); do
  adb -s "$s" install -r app/build/outputs/apk/debug/app-debug.apk
done
```

## 5. Logs

```bash
# Link / engine log (connection, handshake, floor control):
adb logcat -s Link

# Everything from the app process:
adb logcat --pid=$(adb shell pidof -s pro.devapp.walkietalkiek)
```

The app also writes log files. Share them from **Settings → Diagnostics → Share logs**, or pull them:

```bash
adb pull /sdcard/Android/data/pro.devapp.walkietalkiek/files/logs ./device-logs
```

## 6. Test with two phones

1. Install on both phones and grant the microphone permission.
2. Make sure both phones can reach each other:
   - **Same Wi-Fi**: they just need to be on one network.
   - **Over the internet**: install NetBird on both and join the same network.
     Each phone gets a `100.x.x.x` address (marked **NetBird** on the pairing screen).
3. **Phone B**: on the pairing screen, turn on **Allow a new device**.
4. **Phone A**: enter phone B's address (its NetBird `100.x.x.x` IP over the internet) and tap **Connect**.
   Leave the port at `47100`.
5. Both phones switch to the **Talk** screen. Hold the button to talk; the other phone plays the audio.

Check that a phone can reach the other before pairing (from a computer on the same network or NetBird):

```bash
nc -vz <phone-ip> 47100
```

## 7. Troubleshooting

| Problem | Fix |
|---------|-----|
| `Toolchain ... does not provide the required capabilities: [JAVA_COMPILER]` | Install `openjdk-21-jdk`, then restart Gradle: `./gradlew --stop` |
| `./gradlew: Permission denied` / `command not found` | `chmod +x gradlew` |
| Gradle download `Read timed out` | Run the build again: downloads resume from the cache |
| `SDK location not found` | Create `local.properties` (see step 1) |
| `adb devices` shows `no permissions` | `sudo usermod -aG plugdev $USER`, log out and back in, then `adb kill-server && adb start-server` |
| `INSTALL_FAILED_UPDATE_INCOMPATIBLE` | An older build signed with another key is installed: `adb uninstall pro.devapp.walkietalkiek`, then install again |
| Phones never connect over NetBird | Check `nc -vz <ip> 47100`, and that NetBird is connected on **both** phones |
| "The other device refused the connection" | Turn on **Allow a new device** on the other phone, or forget the device there and pair again |

## Built-in NetBird setup key (optional)

To ship the app with a NetBird key so users never paste one, add this to `local.properties`
(git-ignored; never commit it):

```properties
netbird.setupKey=XXXXXXXX-XXXX-XXXX-XXXX-XXXXXXXXXXXX
# Only for a self-hosted NetBird; leave out for NetBird Cloud.
netbird.managementUrl=https://netbird.example.com:443
```

On a build server use the environment variables `NETBIRD_SETUP_KEY` and `NETBIRD_MANAGEMENT_URL`.
The values become `BuildConfig.NETBIRD_SETUP_KEY` / `NETBIRD_MANAGEMENT_URL`. A key inside an APK can be
extracted, so make it a reusable key with an expiry and usage limit, auto-assign it to a group that
an access policy limits to that group only, and revoke it in the dashboard if it leaks.
Users can still type their own key in Settings → NetBird (advanced).

## Keeping the release small

`./gradlew assembleRelease` gives `app/build/outputs/apk/release/app-release.apk` (about 19 MB).
`./gradlew bundleRelease` gives an app bundle for Google Play, which delivers an even smaller download.

What keeps it small:

- **NetBird library (the bulk):** `netbird-bridge/build.sh` builds it with `-s -w -trimpath`, which removes
  symbols and debug data (about 15 MB). If you have an older unstripped `nbbridge.aar`, strip it with
  `$ANDROID_HOME/ndk/23.1.7779620/toolchains/llvm/prebuilt/linux-x86_64/bin/llvm-strip --strip-all libgojni.so`
  inside the AAR (keep a copy of the original).
- **Compressed native libraries:** `useLegacyPackaging = true` in `app/build.gradle.kts` stores the
  library compressed in the APK. The installed app is as large as before, the download is much smaller.
- **R8 and resource shrinking** are on for release; unused BouncyCastle data files are excluded.
- **One CPU type only** (`arm64-v8a`). Adding 32-bit or x86 libraries multiplies the NetBird part.
- Keep images in the app small (the developer photo is 512 px).

Not done yet: ML Kit's bundled QR scanner (about 3 MB in the APK) could be replaced by ZXing, which the app already uses to draw QR codes.
