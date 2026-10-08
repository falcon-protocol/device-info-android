package com.falconlabs.deviceinfo

import android.content.res.Configuration
import android.media.AudioDeviceInfo
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.telephony.TelephonyManager
import java.util.Locale
import java.util.TimeZone

// Pure rules, kept framework-free for unit tests.

/** `level / scale` in 0..1; null unless the scale is positive and the level lies within it. */
internal fun batteryLevel(level: Int, scale: Int): Float? =
    if (scale > 0 && level in 0..scale) level / scale.toFloat() else null

/** BatteryManager.EXTRA_STATUS as a label; null for unknown or missing. */
internal fun batteryStatus(status: Int): String? = when (status) {
    BatteryManager.BATTERY_STATUS_CHARGING -> "charging"
    BatteryManager.BATTERY_STATUS_DISCHARGING -> "discharging"
    BatteryManager.BATTERY_STATUS_NOT_CHARGING -> "not_charging"
    BatteryManager.BATTERY_STATUS_FULL -> "full"
    else -> null
}

/** BatteryManager.EXTRA_PLUGGED as a label; 0 means running on battery. */
internal fun powerSource(plugged: Int): String? = when (plugged) {
    0 -> "none"
    BatteryManager.BATTERY_PLUGGED_AC -> "ac"
    BatteryManager.BATTERY_PLUGGED_USB -> "usb"
    BatteryManager.BATTERY_PLUGGED_WIRELESS -> "wireless"
    BatteryManager.BATTERY_PLUGGED_DOCK -> "dock"
    else -> null
}

/** Connection type of a non-VPN network from its transports, in priority order. */
internal fun connectionTypeForTransports(hasTransport: (Int) -> Boolean): String? =
    PHYSICAL_TRANSPORTS.entries.firstOrNull { hasTransport(it.key) }?.value
        ?: if (hasTransport(NetworkCapabilities.TRANSPORT_VPN)) "vpn" else null

/**
 * Connection type of a VPN: the network it runs over when the VPN names exactly one transport
 * (Android 9+ copies the underlying transports onto the VPN). "vpn" when it names none, as on
 * Android 7-8 or with no upstream network, or several, e.g. Wi-Fi and cellular at once.
 */
internal fun vpnConnectionType(hasTransport: (Int) -> Boolean): String =
    PHYSICAL_TRANSPORTS.entries.filter { hasTransport(it.key) }.singleOrNull()?.value ?: "vpn"

private val PHYSICAL_TRANSPORTS = linkedMapOf(
    NetworkCapabilities.TRANSPORT_BLUETOOTH to "bluetooth",
    NetworkCapabilities.TRANSPORT_CELLULAR to "cellular",
    NetworkCapabilities.TRANSPORT_ETHERNET to "ethernet",
    NetworkCapabilities.TRANSPORT_WIFI to "wifi"
)

/** Radio generation from the NetworkInfo subtype (HSPA+ is 3G); null when unknown or IWLAN. */
@Suppress("DEPRECATION")
internal fun cellularGeneration(networkSubtype: Int): String? = when (networkSubtype) {
    TelephonyManager.NETWORK_TYPE_1xRTT,
    TelephonyManager.NETWORK_TYPE_CDMA,
    TelephonyManager.NETWORK_TYPE_EDGE,
    TelephonyManager.NETWORK_TYPE_GPRS,
    TelephonyManager.NETWORK_TYPE_GSM,
    TelephonyManager.NETWORK_TYPE_IDEN -> "2g"
    TelephonyManager.NETWORK_TYPE_EHRPD,
    TelephonyManager.NETWORK_TYPE_EVDO_0,
    TelephonyManager.NETWORK_TYPE_EVDO_A,
    TelephonyManager.NETWORK_TYPE_EVDO_B,
    TelephonyManager.NETWORK_TYPE_HSDPA,
    TelephonyManager.NETWORK_TYPE_HSPA,
    TelephonyManager.NETWORK_TYPE_HSPAP,
    TelephonyManager.NETWORK_TYPE_HSUPA,
    TelephonyManager.NETWORK_TYPE_TD_SCDMA,
    TelephonyManager.NETWORK_TYPE_UMTS -> "3g"
    TelephonyManager.NETWORK_TYPE_LTE,
    NETWORK_TYPE_LTE_CA -> "4g"
    TelephonyManager.NETWORK_TYPE_NR -> "5g"
    else -> null
}

/** Hidden TelephonyManager.NETWORK_TYPE_LTE_CA, which some vendors (e.g. Samsung) report as the subtype. */
internal const val NETWORK_TYPE_LTE_CA = 19

/** BCP 47 tags in preference order, without duplicates, joined by ";"; null if none is usable. */
internal fun localeTags(locales: List<Locale>): String? =
    locales.map { it.toLanguageTag() }
        .filter { it.isNotEmpty() && it != "und" }
        .distinct()
        .joinToString(";")
        .ifEmpty { null }

/** The locale's region (ISO 3166 code or UN M.49 number, e.g. "419"); null if it has none. */
internal fun localeRegion(locale: Locale?): String? =
    locale?.country?.takeIf { it.isNotEmpty() }?.uppercase(Locale.ROOT)

/** Offset of [zone] from UTC at [epochMillis], in minutes (daylight saving included). */
internal fun utcOffsetMinutes(zone: TimeZone, epochMillis: Long): Int = zone.getOffset(epochMillis) / 60_000

/**
 * Where audio would play, from the connected output device types: a wired, USB, Bluetooth
 * or HDMI device wins over the built-in speaker, in that order. Null if nothing is recognized.
 */
internal fun audioOutput(outputTypes: Set<Int>): String? = when {
    outputTypes.any { it in WIRED_OUTPUTS } -> "wired"
    outputTypes.any { it in USB_OUTPUTS } -> "usb"
    outputTypes.any { it in BLUETOOTH_OUTPUTS } -> "bluetooth"
    outputTypes.any { it in HDMI_OUTPUTS } -> "hdmi"
    outputTypes.any { it in BUILTIN_OUTPUTS } -> "builtin"
    else -> null
}

private val WIRED_OUTPUTS = setOf(AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_WIRED_HEADPHONES)
private val USB_OUTPUTS = setOf(
    AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_USB_ACCESSORY
)
private val BLUETOOTH_OUTPUTS = setOf(
    AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLUETOOTH_SCO, AudioDeviceInfo.TYPE_HEARING_AID,
    AudioDeviceInfo.TYPE_BLE_HEADSET, AudioDeviceInfo.TYPE_BLE_SPEAKER, AudioDeviceInfo.TYPE_BLE_BROADCAST
)
private val HDMI_OUTPUTS = setOf(
    AudioDeviceInfo.TYPE_HDMI, AudioDeviceInfo.TYPE_HDMI_ARC, AudioDeviceInfo.TYPE_HDMI_EARC
)
private val BUILTIN_OUTPUTS = setOf(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER, AudioDeviceInfo.TYPE_BUILTIN_EARPIECE)

/** Device type from `smallestScreenWidthDp`; null if undefined. */
internal fun deviceTypeForSmallestWidth(smallestScreenWidthDp: Int): String? = when {
    smallestScreenWidthDp == Configuration.SMALLEST_SCREEN_WIDTH_DP_UNDEFINED -> null
    smallestScreenWidthDp >= 600 -> "tablet"
    else -> "handset"
}

/** Fallback device type from the physical screen diagonal; null outside phone and tablet sizes. */
internal fun deviceTypeForDiagonal(diagonalInches: Double): String? = when {
    diagonalInches >= 3.0 && diagonalInches <= 6.9 -> "handset"
    diagonalInches > 6.9 && diagonalInches <= 18.0 -> "tablet"
    else -> null
}

/** Physical diagonal in inches; null unless every size and density is positive and finite. */
internal fun screenDiagonalInches(widthPx: Int, heightPx: Int, xdpi: Float, ydpi: Float): Double? {
    if (widthPx <= 0 || heightPx <= 0 || !(xdpi > 0f) || !(ydpi > 0f) || xdpi.isInfinite() || ydpi.isInfinite()) {
        return null
    }
    val widthInches = widthPx / xdpi.toDouble()
    val heightInches = heightPx / ydpi.toDouble()
    return Math.sqrt(widthInches * widthInches + heightInches * heightInches)
}

/** Screen size; null unless every input is positive and finite. */
internal fun screenSizeOf(widthPx: Int, heightPx: Int, density: Float): ScreenSize? {
    if (widthPx <= 0 || heightPx <= 0 || !(density > 0f) || density.isInfinite()) return null
    return ScreenSize(widthPx = widthPx, heightPx = heightPx, scale = density)
}

/** A Build field, or null when blank or Build.UNKNOWN ("unknown"). */
internal fun knownBuildValue(value: String?): String? =
    value?.takeIf { it.isNotBlank() && it != "unknown" }

internal fun positiveOrNull(value: Long): Long? = value.takeIf { it > 0 }

private const val BYTES_PER_MEGABYTE = 1_048_576L

/**
 * Bytes as whole megabytes (1 MB = 1,048,576 bytes), rounded to the nearest one with halves up,
 * so exact sizes cannot help fingerprint a device, e.g. 7848001536 bytes is 7484 MB.
 */
internal fun roundedMegabytes(bytes: Long): Long = (bytes + BYTES_PER_MEGABYTE / 2) / BYTES_PER_MEGABYTE

/** Available RAM, or null unless it lies within a known positive total. */
internal fun availableMemory(total: Long, available: Long): Long? =
    available.takeIf { total > 0 && it in 0..total }

/** Build fields checked by [isEmulator]. */
internal class EmulatorSignals(
    val fingerprint: String,
    val model: String,
    val manufacturer: String,
    val hardware: String,
    val product: String,
    val board: String,
    val bootloader: String,
    val brand: String,
    val device: String
)

/**
 * Known emulator Build properties (Android emulator, Genymotion, Nox, ...). These checks come from
 * react-native-device-info's isEmulator() (MIT, Copyright (c) 2015 Rebecca Hughes; see NOTICE).
 */
internal fun isEmulator(signals: EmulatorSignals): Boolean = with(signals) {
    fingerprint.startsWith("generic") ||
        fingerprint.startsWith("unknown") ||
        model.contains("google_sdk") ||
        model.lowercase(Locale.ROOT).contains("droid4x") ||
        model.contains("Emulator") ||
        model.contains("Android SDK built for x86") ||
        manufacturer.contains("Genymotion") ||
        hardware.contains("goldfish") ||
        hardware.contains("ranchu") ||
        hardware.contains("vbox86") ||
        product.contains("sdk") ||
        product.contains("google_sdk") ||
        product.contains("sdk_google") ||
        product.contains("sdk_x86") ||
        product.contains("vbox86p") ||
        product.contains("emulator") ||
        product.contains("simulator") ||
        board.lowercase(Locale.ROOT).contains("nox") ||
        bootloader.lowercase(Locale.ROOT).contains("nox") ||
        hardware.lowercase(Locale.ROOT).contains("nox") ||
        product.lowercase(Locale.ROOT).contains("nox") ||
        (brand.startsWith("generic") && device.startsWith("generic"))
}
