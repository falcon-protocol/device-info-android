package com.falconlabs.deviceinfo

/**
 * A snapshot taken by [DeviceInfoProvider.getDeviceInfo]; it does not update itself.
 *
 * `null` always means **unknown**: the value could not be read or failed validation.
 * It never means "no", "zero" or "none"; those are real values. Category strings are
 * lowercase constants listed on each field.
 *
 * RAM and storage sizes (the `MB` fields) are whole megabytes (1 MB = 1,048,576 bytes), rounded
 * to the nearest one so exact sizes cannot help fingerprint a device.
 */
data class DeviceInfo(
    // Device and system

    /** Build.BRAND, e.g. "samsung", "Redmi". */
    val brand: String?,
    /** Build.MANUFACTURER; can differ from [brand], e.g. "Xiaomi" for brand "Redmi". */
    val manufacturer: String?,
    /** Build.MODEL, e.g. "SM-A245F". A model name, not a unique device. */
    val model: String?,
    /** Build.HARDWARE, e.g. "mt6897", "qcom". Not guaranteed to name the chipset. */
    val hardware: String?,
    /** Build.BOARD, a board codename, e.g. "goldfish_x86". Not a user or device identifier. */
    val board: String?,
    /** Build.VERSION.RELEASE, the user-visible OS version, e.g. "16", "8.1.0". */
    val osVersion: String?,
    /** Build.VERSION.SDK_INT, the API level, e.g. 36. */
    val sdkInt: Int,
    /** "handset", "tablet" or "tv"; follows the current configuration, so it can change on foldables. */
    val deviceType: String?,
    /** Build-property heuristic, e.g. true on the Android emulator. A fallible signal, not an attestation. */
    val isEmulator: Boolean,
    /** ActivityManager.isLowRamDevice(): an Android Go class device. Not current memory pressure. */
    val isLowRamDevice: Boolean?,
    /** RAM available to the OS in MB (MemoryInfo.totalMem), e.g. 7484. */
    val ramTotalMB: Long?,
    /** RAM the system considers available right now in MB (MemoryInfo.availMem), e.g. 2778. */
    val ramAvailableMB: Long?,
    /** Size in MB of the filesystem that holds this app's data, e.g. 229836. */
    val storageTotalMB: Long?,
    /** Space available to this app on that filesystem in MB, e.g. 93666. */
    val storageFreeMB: Long?,

    // Power

    /** Battery charge in 0..1, e.g. 0.27 for 27%. */
    val batteryLevel: Float?,
    /** "charging", "discharging", "not_charging" or "full". */
    val batteryStatus: String?,
    /** "ac", "usb", "wireless", "dock" or "none" (on battery). */
    val powerSource: String?,
    /** Battery saver is on. */
    val isPowerSaveMode: Boolean?,
    /** Airplane mode setting is on; Wi-Fi or Bluetooth may still be enabled. */
    val isAirplaneMode: Boolean?,

    // Audio and telephony

    /** Where audio would play: "wired", "usb", "bluetooth", "hdmi" or "builtin" (device speaker). */
    val audioOutput: String?,
    /** Name of the mobile network the device is registered on, e.g. "Verizon". Not necessarily the SIM's home operator. */
    val carrier: String?,

    // Locale and time

    /**
     * The user's system languages as BCP 47 tags, most preferred first, joined by ";", e.g. "en-US;es-419".
     * Not the app's own language.
     */
    val locales: String?,
    /** Region of the most preferred locale, e.g. "US", "419". A language setting, not the device's location. */
    val localeRegion: String?,
    /** Default time zone ID, e.g. "America/New_York". */
    val timezone: String?,
    /** The moment the snapshot was taken, in milliseconds since the Unix epoch (UTC). */
    val epochMillis: Long,
    /** Offset of [timezone] from UTC at [epochMillis], in minutes, e.g. -240. */
    val utcOffsetMinutes: Int?,
    /** [epochMillis] on the user's local clock as "yyyy-MM-dd HH:mm:ss", e.g. "2026-10-06 21:31:54". */
    val localTime: String,

    // Network (one reading of the app's active network)

    /**
     * "wifi", "cellular", "ethernet", "bluetooth", "vpn" or "none" (no active network).
     * Under a VPN, the network it runs over when Android names exactly one; "vpn" otherwise
     * (Android 7-8, no upstream network, or several networks at once).
     */
    val connectionType: String?,
    /** "2g", "3g", "4g" or "5g" when on mobile data (also under a VPN) and the radio technology is known. */
    val cellularGeneration: String?,
    /** The app's active network is a VPN. */
    val isVpn: Boolean?,
    /** The active network is metered (e.g. mobile data). Under a VPN, as the VPN app declares it. */
    val isMetered: Boolean?,
    /** Android validated internet access on the active network and it is not suspended; unknown under a VPN. */
    val isInternetValidated: Boolean?,

    // Screen (the whole default display, including system bars, in its current orientation)

    /** Screen width in physical pixels, e.g. 1224. */
    val screenWidthPx: Int?,
    /** Screen height in physical pixels, e.g. 2720. */
    val screenHeightPx: Int?,
    /** Physical pixels per density-independent pixel (dp), e.g. 3.4. Follows the "display size" setting. */
    val screenScale: Float?
)

/** Battery and power-saving state; see the same-named [DeviceInfo] fields. */
data class PowerState(
    val batteryLevel: Float?,
    val batteryStatus: String?,
    val powerSource: String?,
    val isPowerSaveMode: Boolean?
)

/** One reading of the app's active network; see the same-named [DeviceInfo] fields. */
data class NetworkState(
    val connectionType: String?,
    val cellularGeneration: String?,
    val isVpn: Boolean?,
    val isMetered: Boolean?,
    val isInternetValidated: Boolean?
)

/** Size of the whole screen; see the screen fields of [DeviceInfo]. Only built from valid, positive values. */
data class ScreenSize(
    /** Width in physical pixels, e.g. 1224. */
    val widthPx: Int,
    /** Height in physical pixels, e.g. 2720. */
    val heightPx: Int,
    /** Physical pixels per density-independent pixel (dp), e.g. 3.4. */
    val scale: Float
)
