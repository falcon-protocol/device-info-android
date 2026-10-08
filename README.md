# Android Device Info — Kotlin / Gradle

A Kotlin library that reads device, system, locale, network and screen
information on Android, for use as ad-ranking model features. It started from
[react-native-device-info](https://github.com/react-native-device-info/react-native-device-info)
but does not keep its names or semantics: every field measures exactly what
its name says, and `null` means unknown.

The project has two modules:

- `library/` — the **device-info library**. It produces a regular JAR with
  Kotlin classes, to be consumed by an Android application.
- `sample/` — a small Android app that shows every snapshot field, for
  testing the library on a real device.

## Getting started

All commands below run from the project's root directory (the one that
contains `gradlew`). On Windows, use `gradlew.bat` instead of `./gradlew`
(in PowerShell: `.\gradlew`).

### 1. One-time setup

1. **Install JDK 17 or newer.** Check with `java -version`.
   - Ubuntu/Debian: `sudo apt install openjdk-17-jdk`
   - macOS / Windows: install a JDK from [Adoptium](https://adoptium.net/).

   Gradle itself is not needed: the included wrapper (`gradlew`) downloads
   Gradle 8.14.2 on first use.
2. **Install the Android SDK.** The easiest way is to install
   [Android Studio](https://developer.android.com/studio) and open it once; it
   downloads the SDK to:
   - Linux: `~/Android/Sdk`
   - macOS: `~/Library/Android/sdk`
   - Windows: `%LOCALAPPDATA%\Android\Sdk`
3. **Tell Gradle where the SDK is.** Create a file named `local.properties` in
   the project root (it is not committed to git) with one line:

   ```properties
   # Linux example; use your own path
   sdk.dir=/home/your-user/Android/Sdk
   ```

   On Windows, escape the path: `sdk.dir=C\:\\Users\\you\\AppData\\Local\\Android\\Sdk`.
   Alternatively, set the `ANDROID_HOME` environment variable to the SDK path.
4. **Linux/macOS only:** if `./gradlew` says "Permission denied", run
   `chmod +x gradlew` once.

The first build downloads Gradle, the Android build tools and the library's
dependencies (several hundred MB), so it takes a few minutes. Later builds are
fast.

### 2. Clean everything

```sh
./gradlew clean
```

Deletes the `build/` output of both modules. For a full reset (also stops
Gradle's background processes and deletes its local caches for this project):

```sh
./gradlew --stop
rm -rf .gradle .kotlin build library/build sample/build
```

### 3. Build everything

```sh
./gradlew build
```

Compiles the library, runs its unit tests, builds the sample app, and
creates:

```text
library/build/libs/device-info-android-1.0.0.jar           ← the library
library/build/libs/device-info-android-1.0.0-sources.jar   ← its sources
sample/build/outputs/apk/debug/sample-debug.apk            ← the sample app
```

To build only one part:

| Goal | Command |
|---|---|
| Only the sample app's APK | `./gradlew :sample:assembleDebug` |
| Only the library (no Android SDK needed) | `./gradlew :library:build` |
| Only run the unit tests | `./gradlew :library:test` |
| Publish the library to your local Maven repository (`~/.m2`) | `./gradlew :library:publishToMavenLocal` |

The library compiles against `org.robolectric:android-all` (a compile-time copy
of the Android API), so it needs no Android SDK. The resulting JAR contains only
this library's code; Android supplies framework classes at runtime.

### 4. Install the sample app on an Android device

**Prepare the phone (once):**

1. Open Settings → About phone and tap **Build number** seven times until it
   says you are a developer. (On Xiaomi it is **MIUI/OS version**; on Samsung,
   Settings → About phone → Software information.)
2. Open Settings → System → **Developer options** and turn on
   **USB debugging**.
3. Connect the phone with a USB cable. On the phone, accept **Allow USB
   debugging?** and tick **Always allow from this computer**.

**Check that the computer sees the phone.** `adb` is in the SDK's
`platform-tools` folder (e.g. `~/Android/Sdk/platform-tools/adb`):

```sh
adb devices
```

The phone must be listed with the status `device`.

**Install and start the app:**

```sh
./gradlew :sample:installDebug
adb shell am start -n com.falconlabs.deviceinfo.sample/.MainActivity
```

`installDebug` builds the app if needed and installs it on every connected
device. You can also just open **Device Info Sample** on the phone.

Other device commands:

| Goal | Command |
|---|---|
| Install an APK that is already built | `adb install -r sample/build/outputs/apk/debug/sample-debug.apk` |
| Uninstall the app | `./gradlew :sample:uninstallDebug` |
| Read the values without looking at the phone | `adb logcat -s DeviceInfoSample` |
| Fake a battery level (real devices too) | `adb shell dumpsys battery set level 42` |
| Undo the fake battery level | `adb shell dumpsys battery reset` |

To check the dynamic values, plug in or pair headphones, or change the battery
level with the commands above, then tap **Refresh**. The screen also shows how
long the collection took (`durationMillis`).

**If something goes wrong:**

| Problem | Fix |
|---|---|
| `adb devices` shows `unauthorized` | Unplug and replug the cable, then accept the prompt on the phone. |
| `adb devices` shows `no permissions` (Linux) | `sudo apt install android-sdk-platform-tools-common`, then replug. |
| The phone is not listed at all | Switch the phone's USB mode from "Charging only" to **File transfer**, or try another cable. |
| Xiaomi refuses the install | In Developer options, also turn on **Install via USB** and **USB debugging (Security settings)**. |
| `INSTALL_FAILED_UPDATE_INCOMPATIBLE` | The app was installed from another computer. Run `./gradlew :sample:uninstallDebug` first. |
| `SDK location not found` | Create `local.properties` as in step 1.3. |

## Use in your Android app

Runtime requirements: **Android 7.0 / API 24+** and Kotlin. On older Android
(API 21-23) the library still runs and never throws, but values that version
cannot report are `null` (locales on API 21-23, network state and audio output on
API 21-22).
Use a recent Android compile SDK (35 is sufficient). No runtime permission
request is needed. The app manifest must declare
`<uses-permission android:name="android.permission.ACCESS_NETWORK_STATE" />`
for the network fields; a JAR cannot merge it in for you. Without it, the
network fields are `null`.

Install the artifact into your local Maven repository:

```sh
./gradlew :library:publishToMavenLocal
```

In the consuming Android application's Gradle repository configuration
(usually `settings.gradle.kts`):

```kotlin
dependencyResolutionManagement {
    repositories {
        mavenLocal()
        google()
        mavenCentral()
    }
}
```

In the application module's `build.gradle.kts`:

```kotlin
android {
    compileSdk = 35
    defaultConfig { minSdk = 24 }
}

dependencies {
    implementation("com.falconlabs:device-info-android:1.0.0")
}
```

Use the Maven artifact rather than copying the JAR: Gradle then resolves one
Kotlin standard library for the whole app. The library has no other runtime
dependencies. Never add or package `android-all` in the consuming application.

## Usage

Reading device information calls Android system services, and a stalled
service can block the caller. There are two ways to use the library:

- **Asynchronous, with `DeviceInfoCollector` (recommended for ads).** The
  collector reads in its own background thread; the ad request takes the
  latest finished snapshot and never waits.
- **Synchronous, calling `AndroidDeviceInfoProvider` directly.** Each call reads
  the system right then and returns when done, so the calling thread waits.

### Asynchronous: background collector (recommended)

The collector is used at three moments:

**1. At app start**, e.g. in `Application.onCreate` (after any required consent).
Create one collector for the whole process and collect once, so a snapshot is
ready before the first ad request:

```kotlin
import com.falconlabs.deviceinfo.AndroidDeviceInfoProvider
import com.falconlabs.deviceinfo.DeviceInfoCollector

val collector = DeviceInfoCollector(AndroidDeviceInfoProvider(applicationContext))
collector.refresh()  // returns at once; collection runs in the background
```

**2. Ahead of each ad slot**, so dynamic values such as battery and network are
recent rather than left over from app start:

```kotlin
collector.refresh()  // returns at once; skipped (returns false) if a collection is already running
```

**3. In the ad request.** Read the last finished snapshot; this never waits:

```kotlin
val snapshot = collector.latest()  // the last finished collection; null until the first one finishes
if (snapshot == null) {
    // Nothing collected yet (app just started): send the ad request without device features.
} else {
    val info = snapshot.info  // DeviceInfo; any field can be null = unknown

    // Every field as an ad request parameter. Unknown (null) values are left out, never sent as 0 or false.
    val features = mapOf(
        // Static: fixed while the app runs
        "brand" to info.brand,                             // consumer brand, e.g. "Infinix"
        "manufacturer" to info.manufacturer,               // company that made the device, e.g. "INFINIX"
        "model" to info.model,                             // model name, e.g. "Infinix X6873"
        "hardware" to info.hardware,                       // chipset/hardware name, e.g. "mt6897"
        "board" to info.board,                             // circuit board name, shared by every unit of a model, e.g. "Infinix-X6873"
        "osVersion" to info.osVersion,                     // Android version, e.g. "16"
        "sdkInt" to info.sdkInt,                           // Android API level, e.g. 36
        "isEmulator" to info.isEmulator,                   // runs on a known emulator, e.g. false
        "isLowRamDevice" to info.isLowRamDevice,           // Android classifies the device as low-RAM, e.g. false
        "ramTotalMB" to info.ramTotalMB,                   // total RAM in MB, e.g. 7484
        "storageTotalMB" to info.storageTotalMB,           // size of the storage holding app data, in MB, e.g. 229134

        // Dynamic: as they were when the snapshot was collected
        "deviceType" to info.deviceType,                   // "handset", "tablet" or "tv", e.g. "handset"
        "ramAvailableMB" to info.ramAvailableMB,           // RAM available, in MB, e.g. 1611
        "storageFreeMB" to info.storageFreeMB,             // free space on the app-data storage, in MB, e.g. 95503
        "batteryLevel" to info.batteryLevel,               // charge from 0 to 1, e.g. 0.87
        "batteryStatus" to info.batteryStatus,             // "charging", "discharging", "not_charging" or "full", e.g. "charging"
        "powerSource" to info.powerSource,                 // "none" (on battery), "ac", "usb", "wireless" or "dock", e.g. "usb"
        "isPowerSaveMode" to info.isPowerSaveMode,         // battery saver is on, e.g. false
        "isAirplaneMode" to info.isAirplaneMode,           // airplane mode is on, e.g. false
        "audioOutput" to info.audioOutput,                 // "wired", "usb", "bluetooth", "hdmi" or "builtin", e.g. "builtin"
        "carrier" to info.carrier,                         // mobile network the phone is on, e.g. "Verizon"
        "locales" to info.locales,                         // system languages, most preferred first, e.g. "en-US;es-419"
        "localeRegion" to info.localeRegion,               // region of the first language, e.g. "US"
        "timezone" to info.timezone,                       // time zone ID, e.g. "America/New_York"
        "epochMillis" to info.epochMillis,                 // when the values were read, ms since 1970 UTC, e.g. 1791361154744
        "utcOffsetMinutes" to info.utcOffsetMinutes,       // local offset from UTC, e.g. -240
        "localTime" to info.localTime,                     // local wall-clock time, e.g. "2026-10-07 04:19:14"
        "connectionType" to info.connectionType,           // "wifi", "cellular", "ethernet", "bluetooth", "vpn" or "none", e.g. "wifi"
        "cellularGeneration" to info.cellularGeneration,   // "2g", "3g", "4g" or "5g" on mobile data, e.g. "4g"
        "isVpn" to info.isVpn,                             // traffic goes through a VPN, e.g. true
        "isMetered" to info.isMetered,                     // connection may cost money per megabyte, e.g. false
        "isInternetValidated" to info.isInternetValidated, // Android confirmed it reaches the internet, e.g. true
        "screenWidthPx" to info.screenWidthPx,             // screen width in pixels, e.g. 1224
        "screenHeightPx" to info.screenHeightPx,           // screen height in pixels, e.g. 2720
        "screenScale" to info.screenScale                  // pixels per dp, e.g. 3.4
    ).filterValues { it != null }
}
```

At most one collection runs at a time on one background thread. If a system
call stalls, further `refresh()` calls return `false` instead of queuing work,
and `latest()` keeps returning the previous snapshot. A collection that fails
keeps the previous snapshot too.

So a snapshot can be old, and nothing warns you. If a call never returns, every
later `refresh()` returns `false` and `latest()` serves the same snapshot for
the rest of the process. `snapshot.collectedAtMillis` says when the snapshot
finished. Check its age in the ad request and decide what to do with old
dynamic values:

```kotlin
val ageMillis = System.currentTimeMillis() - snapshot.collectedAtMillis
if (ageMillis > 10 * 60 * 1000) {
    // Older than 10 minutes, although refresh() runs ahead of every ad slot: a collection
    // is likely stuck. Log it, and consider sending only the static fields.
}
```

The server can see the same thing: `epochMillis` (when the values were read)
is sent with every ad request.

### Synchronous: direct calls

Call `AndroidDeviceInfoProvider` yourself when you want values right now and
can wait for them. Calls block the calling thread, usually for milliseconds but
longer if a system service stalls, so make them from your own background thread,
not the main (UI) thread. No method throws; `null` means unknown.

#### Everything at once

`getDeviceInfo` returns one `DeviceInfo` with all 35 fields, the same fields as
in the ad-request map above:

```kotlin
val provider = AndroidDeviceInfoProvider(applicationContext)  // one per process

// On your background thread: returns when every value has been read.
val info = provider.getDeviceInfo()

// `info` is the same DeviceInfo as `snapshot.info` in the asynchronous example above,
// so read its fields the same way: info.brand, info.manufacturer, info.model, and so on.
// The full list of 35 fields, with meanings and examples, is in that example's mapOf(...)
// and is not repeated here.
```

#### By parts

Each getter reads only its own value, so this is cheaper when you need just a
few. The time fields (`epochMillis`, `utcOffsetMinutes`, `localTime`) have no
getter; they come only from `getDeviceInfo`. Example values are from an
Infinix X6873.

```kotlin
// Static: read once, then cached for the life of the process
provider.getBrand()                // consumer brand, e.g. "Infinix"
provider.getManufacturer()         // company that made the device, e.g. "INFINIX"
provider.getModel()                // model name, e.g. "Infinix X6873"
provider.getHardware()             // chipset/hardware name, e.g. "mt6897"
provider.getBoard()                // circuit board name, shared by every unit of a model, e.g. "Infinix-X6873"
provider.getOsVersion()            // Android version, e.g. "16"
provider.getSdkInt()               // Android API level, e.g. 36
provider.isEmulator()              // runs on a known emulator, e.g. false
provider.isLowRamDevice()          // Android classifies the device as low-RAM, e.g. false
provider.getTotalMemoryMB()        // total RAM in MB, e.g. 7484
provider.getTotalDiskCapacityMB()  // size of the storage holding app data, in MB, e.g. 229134

// Dynamic: read from the system on every call
provider.getDeviceType()           // "handset", "tablet" or "tv", e.g. "handset"
provider.getAvailableMemoryMB()    // RAM available right now, in MB, e.g. 1611
provider.getFreeDiskStorageMB()    // free space on the app-data storage, in MB, e.g. 95503
provider.isAirplaneMode()          // airplane mode is on, e.g. false
provider.getAudioOutput()          // "wired", "usb", "bluetooth", "hdmi" or "builtin", e.g. "builtin"
provider.getCarrier()              // mobile network the phone is on now, e.g. "Verizon"
provider.getLocales()              // system languages, most preferred first, e.g. "en-US;es-419"
provider.getLocaleRegion()         // region of the first language, e.g. "US"
provider.getTimeZone()             // time zone ID, e.g. "America/New_York"

val power = provider.getPowerState()      // one reading of battery and power
power.batteryLevel               // charge from 0 to 1, e.g. 0.87
power.batteryStatus              // "charging", "discharging", "not_charging" or "full", e.g. "charging"
power.powerSource                // "none" (on battery), "ac", "usb", "wireless" or "dock", e.g. "usb"
power.isPowerSaveMode            // battery saver is on, e.g. false

val network = provider.getNetworkState()  // one reading of the active network
network.connectionType           // "wifi", "cellular", "ethernet", "bluetooth", "vpn" or "none", e.g. "wifi"
network.cellularGeneration       // "2g", "3g", "4g" or "5g" on mobile data, e.g. "4g"
network.isVpn                    // traffic goes through a VPN, e.g. true
network.isMetered                // connection may cost money per megabyte, e.g. false
network.isInternetValidated      // Android confirmed it reaches the internet, e.g. true

val screen = provider.getScreenSize()  // whole display incl. system bars, in its current orientation
screen?.widthPx                  // width in physical pixels, e.g. 1224
screen?.heightPx                 // height in physical pixels, e.g. 2720
screen?.scale                    // pixels per dp, e.g. 3.4
```

### Unknown values

**`null` always means unknown**: the value could not be read, or the reading
failed validation. It never stands for "no", zero or "none"; those are real
values. When serializing for a model, encode `null` as a missing value, not as
`0` or `false`.

Which fields are cached (static) and which are re-read on every collection
(dynamic) is listed under [Fields](#fields).

## Fields

The 35 fields fall into two groups:

- **Static (11 fields):** fixed for the life of the app process (they change only
  with an OS update or new hardware, which restarts the app). Read once and cached.
- **Dynamic (24 fields):** can change while the app runs. Read again on every
  collection.

Every field can be `null` (unknown) unless its row says "always known". A static
field that is unknown is read again on the next collection.

RAM and storage sizes (`ramTotalMB`, `ramAvailableMB`, `storageTotalMB`,
`storageFreeMB`) are whole megabytes, where 1 MB = 1,048,576 bytes (2^20). The
byte count is rounded to the nearest megabyte, not truncated; exactly half a
megabyte rounds up. For example, 7,848,001,536 bytes (7,484.44 MB) is reported
as `7484`, and 240,264,388,608 bytes (229,133.98 MB) as `229134`. Exact byte
counts differ from device to device and would help fingerprint one; megabytes
keep the values useful as features without that.

### Static fields (read once, cached)

| Field | Type, example | What it means | Android source |
|---|---|---|---|
| `brand` | text, `"samsung"`, `"Redmi"` | The consumer brand printed on the device. | `Build.BRAND` |
| `manufacturer` | text, `"Xiaomi"` | The company that made the device; can differ from the brand (Redmi is made by Xiaomi). | `Build.MANUFACTURER` |
| `model` | text, `"SM-A245F"` | The model name. Many people own the same model; it does not identify a device. | `Build.MODEL` |
| `hardware` | text, `"mt6897"`, `"qcom"` | The hardware platform name; often the chipset, but on some vendors only a family name. | `Build.HARDWARE` |
| `board` | text, `"Infinix-X6873"` | The circuit board's codename. Not a device identifier. | `Build.BOARD` |
| `osVersion` | text, `"16"`, `"8.1.0"` | The Android version the user sees in Settings. | `Build.VERSION.RELEASE` |
| `sdkInt` | number, `36` | The Android API level; use this, not `osVersion`, for version comparisons. Always known. | `Build.VERSION.SDK_INT` |
| `isEmulator` | `true` / `false` | Whether the device looks like an emulator. A best guess from build properties, not proof. Always known. | `Build` property checks |
| `isLowRamDevice` | `true` / `false` | Whether this is an entry-level (Android Go class) device. It is a fixed device class, not "memory is low right now". | `ActivityManager.isLowRamDevice()` |
| `ramTotalMB` | MB, `7484` | Total RAM of the device available to Android (slightly below the advertised size). | `ActivityManager.MemoryInfo.totalMem` |
| `storageTotalMB` | MB, `229134` | Size of the storage area where apps keep their data (the user-visible "internal storage"). | `StatFs` of the app's files directory |

### Dynamic fields (read on every collection)

#### Device and memory

| Field | Type, example | What it means | Android source |
|---|---|---|---|
| `deviceType` | `"handset"`, `"tablet"`, `"tv"` | What kind of device this is. Based on the current screen configuration, so an unfolded foldable reports `"tablet"`. | Fire TV feature or TV UI mode; else smallest screen width ≥ 600 dp; else the physical screen diagonal |
| `ramAvailableMB` | MB, `1828` | RAM the system could use right now without slowing down. A device-wide value, not this app's usage. | `ActivityManager.MemoryInfo.availMem` |
| `storageFreeMB` | MB, `93371` | Free space that apps can use in the storage area where they keep their data (see `storageTotalMB`). | `StatFs` of the app's files directory, available space |

#### Power

| Field | Type, example | What it means | Android source |
|---|---|---|---|
| `batteryLevel` | number 0..1, `0.3` (= 30 %) | Battery charge. Unknown when the device has no battery or reports nonsense. | battery broadcast: level ÷ scale |
| `batteryStatus` | `"charging"`, `"discharging"`, `"not_charging"`, `"full"` | What the battery is doing. `"not_charging"` means plugged in but not charging (e.g. too hot). | battery broadcast `EXTRA_STATUS` |
| `powerSource` | `"ac"`, `"usb"`, `"wireless"`, `"dock"`, `"none"` | What the device is plugged into; `"none"` means it runs on battery. | battery broadcast `EXTRA_PLUGGED` |
| `isPowerSaveMode` | `true` / `false` | Whether the user (or the system) turned on Battery Saver. | `PowerManager.isPowerSaveMode` |

#### Connectivity and audio

| Field | Type, example | What it means | Android source |
|---|---|---|---|
| `isAirplaneMode` | `true` / `false` | Whether airplane mode is on. Wi-Fi and Bluetooth can still be on in airplane mode. | `Settings.Global.AIRPLANE_MODE_ON` |
| `carrier` | text, `"Verizon"`, `"Vodafone"` | The mobile network the phone is connected to right now. When roaming, this is the visited network, not the SIM's home operator. Unknown without a SIM or signal. | `TelephonyManager.networkOperatorName` |
| `connectionType` | `"wifi"`, `"cellular"`, `"ethernet"`, `"bluetooth"`, `"vpn"`, `"none"` | How the app is connected to the internet right now; `"none"` means offline. Under a VPN, the network the VPN runs over when Android names exactly one; otherwise `"vpn"`: on Android 7–8, when the VPN has no upstream network, or when it runs over several (e.g. Wi-Fi and mobile data at once). | transports of the app's active network |
| `cellularGeneration` | `"2g"`, `"3g"`, `"4g"`, `"5g"` | Mobile network generation when the app uses mobile data. HSPA+ counts as 3G; some 5G networks report 4G. Unknown on Wi-Fi, and under a VPN unless exactly one mobile network is connected. | radio type of the mobile network |
| `isVpn` | `true` / `false` | Whether the app's traffic goes through a VPN. Apps excluded from a split-tunnel VPN see `false`. | VPN transport on the active network |
| `isMetered` | `true` / `false` | Whether the connection may cost the user money per megabyte: usually `true` on mobile data and hotspots, `false` on home Wi-Fi. Under a VPN, this is what the VPN app declares (Android 7–8 mark every VPN as metered). | `NET_CAPABILITY_NOT_METERED` |
| `isInternetValidated` | `true` / `false` | Whether Android checked that this connection actually reaches the internet (it is `false` on a captive-portal Wi-Fi before login). It does not guarantee that a specific server answers. Unknown under a VPN, because Android marks VPNs as checked without checking them. | `NET_CAPABILITY_VALIDATED` (and not suspended) |
| `audioOutput` | `"wired"`, `"usb"`, `"bluetooth"`, `"hdmi"`, `"builtin"` | Where sound would play: wired headphones, a USB headset, a Bluetooth device (headphones, speaker or car), HDMI, or the phone's own speaker. | connected audio output devices |

#### Language and time

| Field | Type, example | What it means | Android source |
|---|---|---|---|
| `locales` | text, `"en-US;es-419"` | The languages the user chose in system settings, most preferred first, as standard language tags separated by `;`. An app's own language picker does not change it. | `LocaleManager.systemLocales` (Android 13+), `Resources.getSystem()` locale list before |
| `localeRegion` | text, `"US"`, `"419"` | The region part of the first language (`"419"` = Latin America). A language preference, not where the device is; unknown if the language has no region. | first system locale |
| `timezone` | text, `"America/New_York"` | The device's time zone setting. | `TimeZone.getDefault()` |
| `epochMillis` | number, `1791329890060` | When the snapshot was taken: milliseconds since 1 January 1970 UTC. Use it to join with other events. Always known. | device clock |
| `utcOffsetMinutes` | number, `-240` | How far the device's local time is ahead of UTC (positive) or behind it (negative) at that moment, daylight saving included (`-240` = UTC−4, New York in summer). | time zone at `epochMillis` |
| `localTime` | text, `"2026-10-06 19:38:10"` | The same moment on the user's local clock, e.g. to tell night from day. Always known. | `epochMillis` in the device time zone |

#### Screen

| Field | Type, example | What it means | Android source |
|---|---|---|---|
| `screenWidthPx` | number, `1224` | Width of the whole screen in physical pixels, including the status and navigation bars, in the current orientation (width and height swap when the screen rotates). | `Display.getRealMetrics` |
| `screenHeightPx` | number, `2720` | Height of the whole screen in physical pixels, likewise. | `Display.getRealMetrics` |
| `screenScale` | number, `3.4` | Physical pixels per density-independent pixel (dp). Higher means a sharper screen; it also changes with the "display size" setting. | `DisplayMetrics.density` of the screen |

These fields are contextual model inputs. Do not hash or combine them into a
device or user identifier.

## Tests

`./gradlew :library:test` runs two kinds of tests:

- Pure rule tests (JUnit 5): battery validation, status and power source,
  audio output, device type, emulator heuristic, locale tags and region, UTC
  offset, connection type and generation, screen size validation, rounding
  of RAM and storage sizes to megabytes.
- Provider and collector tests (JUnit 4 on Robolectric): missing or
  throwing system services, sticky battery broadcasts, network states, screen
  size, time fields, and the collector's one-in-flight behaviour. Provider tests
  run on Android 7, 9, 13 and 15; version-specific paths (locales before and
  after Android 13, network validation before and after Android 9) run on both
  sides of the cutoff. One test also runs on Android 5.0 and 6.0 to check the
  provider never throws below API 24.

`./gradlew :library:build` also runs an API check: Android Lint cannot check a
JVM module, so [Animal Sniffer](https://www.mojohaus.org/animal-sniffer/) checks
the compiled library against the Android 7.0 (API 24) API and fails on any newer
call. A newer API that is behind a version check goes in its own method marked
`@IgnoreJRERequirement`.

Robolectric and Animal Sniffer are build-only dependencies; the published
artifact still depends only on the Kotlin standard library. Real OEM behaviour still needs devices:
use the sample app.

## References

- [AudioManager](https://developer.android.com/reference/android/media/AudioManager)
- [TelephonyManager](https://developer.android.com/reference/android/telephony/TelephonyManager)
- [ConnectivityManager](https://developer.android.com/reference/android/net/ConnectivityManager)
- [Kotlin Gradle configuration](https://kotlinlang.org/docs/gradle-configure-project.html)
- [Compile-time Android artifact](https://central.sonatype.com/artifact/org.robolectric/android-all/15-robolectric-12650502)

## License

Licensed under the [Apache License, Version 2.0](LICENSE). You may use, modify
and distribute it freely, including in commercial apps.

The emulator heuristic (`isEmulator`) is adapted from
[react-native-device-info](https://github.com/react-native-device-info/react-native-device-info),
Copyright (c) 2015 Rebecca Hughes, under the MIT License. Its notice is in
[NOTICE](NOTICE), which the library JAR also carries in `META-INF/`. Keep it when
you redistribute the library.
