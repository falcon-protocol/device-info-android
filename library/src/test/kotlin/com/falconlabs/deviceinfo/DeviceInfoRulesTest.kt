package com.falconlabs.deviceinfo

import android.content.res.Configuration
import android.media.AudioDeviceInfo
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.telephony.TelephonyManager
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.util.Locale
import java.util.TimeZone

/** Pure rules only: these tests do not boot Android or invoke framework methods. */
@Suppress("DEPRECATION")
class DeviceInfoRulesTest {
    @Test fun `battery is level divided by scale`() {
        assertEquals(0.4f, batteryLevel(80, 200))
        assertEquals(1f, batteryLevel(100, 100))
        assertEquals(0f, batteryLevel(0, 100))
    }
    @Test fun `invalid battery readings are unknown`() {
        assertNull(batteryLevel(-1, -1))
        assertNull(batteryLevel(0, 0))
        assertNull(batteryLevel(50, 0))
        assertNull(batteryLevel(150, 100))
        assertNull(batteryLevel(-1, 100))
    }
    @Test fun `battery status maps every documented value`() {
        assertEquals("charging", batteryStatus(BatteryManager.BATTERY_STATUS_CHARGING))
        assertEquals("discharging", batteryStatus(BatteryManager.BATTERY_STATUS_DISCHARGING))
        assertEquals("not_charging", batteryStatus(BatteryManager.BATTERY_STATUS_NOT_CHARGING))
        assertEquals("full", batteryStatus(BatteryManager.BATTERY_STATUS_FULL))
        assertNull(batteryStatus(BatteryManager.BATTERY_STATUS_UNKNOWN))
        assertNull(batteryStatus(-1))
    }
    @Test fun `power source maps plugged values`() {
        assertEquals("none", powerSource(0))
        assertEquals("ac", powerSource(BatteryManager.BATTERY_PLUGGED_AC))
        assertEquals("usb", powerSource(BatteryManager.BATTERY_PLUGGED_USB))
        assertEquals("wireless", powerSource(BatteryManager.BATTERY_PLUGGED_WIRELESS))
        assertEquals("dock", powerSource(BatteryManager.BATTERY_PLUGGED_DOCK))
        assertNull(powerSource(-1))
    }
    @Test fun `transport priority picks bluetooth, cellular, ethernet, wifi, then vpn`() {
        val wifiAndVpn = setOf(NetworkCapabilities.TRANSPORT_WIFI, NetworkCapabilities.TRANSPORT_VPN)
        assertEquals("wifi", connectionTypeForTransports { it in wifiAndVpn })
        assertEquals("cellular", connectionTypeForTransports { it == NetworkCapabilities.TRANSPORT_CELLULAR })
        assertNull(connectionTypeForTransports { false })
    }
    @Test fun `device type uses smallest width, then diagonal`() {
        assertEquals("handset", deviceTypeForSmallestWidth(360))
        assertEquals("tablet", deviceTypeForSmallestWidth(600))
        assertNull(deviceTypeForSmallestWidth(Configuration.SMALLEST_SCREEN_WIDTH_DP_UNDEFINED))
        assertEquals("handset", deviceTypeForDiagonal(6.9))
        assertEquals("tablet", deviceTypeForDiagonal(10.1))
        assertNull(deviceTypeForDiagonal(2.0))
    }
    @Test fun `screen diagonal needs positive sizes and densities`() {
        assertEquals(5.0, screenDiagonalInches(300, 400, 100f, 100f)!!, 1e-9)
        assertNull(screenDiagonalInches(1080, 2400, 0f, 400f))
        assertNull(screenDiagonalInches(1080, 2400, Float.NaN, 400f))
        assertNull(screenDiagonalInches(0, 2400, 400f, 400f))
    }
    @Test fun `emulator signals are detected`() {
        val phone = EmulatorSignals(
            fingerprint = "Infinix/X6873/Infinix-X6873:16/release-keys", model = "Infinix X6873",
            manufacturer = "INFINIX", hardware = "mt6897", product = "X6873-OP", board = "Infinix-X6873",
            bootloader = "unknown", brand = "Infinix", device = "Infinix-X6873"
        )
        assertFalse(isEmulator(phone))
        assertTrue(isEmulator(EmulatorSignals("google/sdk_gphone64/emu64a", "sdk_gphone64", "Google",
            "ranchu", "sdk_gphone64_arm64", "goldfish_arm64", "unknown", "google", "emu64a")))
        assertTrue(isEmulator(EmulatorSignals("x/y/z", "SM-G9", "samsung", "qcom", "beyond",
            "NOX", "unknown", "samsung", "beyond")))
    }
    @Test fun `unset Build values are unknown`() {
        assertEquals("samsung", knownBuildValue("samsung"))
        assertNull(knownBuildValue("unknown"))
        assertNull(knownBuildValue(" "))
        assertNull(knownBuildValue(null))
    }
    @Test fun `available memory must fit inside a known total`() {
        assertEquals(2_000L, availableMemory(8_000L, 2_000L))
        assertNull(availableMemory(0L, 0L))
        assertNull(availableMemory(8_000L, -1L))
        assertNull(availableMemory(8_000L, 9_000L))
        assertEquals(8_000L, positiveOrNull(8_000L))
        assertNull(positiveOrNull(0L))
    }
    @Test fun `bytes round to the nearest 1048576-byte megabyte, halves up`() {
        assertEquals(7484L, roundedMegabytes(7_848_001_536L))
        assertEquals(7484L, roundedMegabytes(7484L * 1_048_576 + 524_287))
        assertEquals(7485L, roundedMegabytes(7484L * 1_048_576 + 524_288))
        assertEquals(7485L, roundedMegabytes(7485L * 1_048_576 - 1))
        assertEquals(1L, roundedMegabytes(1_048_576L))
        assertEquals(1L, roundedMegabytes(524_288L))
        assertEquals(0L, roundedMegabytes(524_287L))
        assertEquals(0L, roundedMegabytes(0L))
    }
    @Test fun `audio output prefers the most personal connected device`() {
        val speaker = AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
        assertEquals("builtin", audioOutput(setOf(speaker, AudioDeviceInfo.TYPE_BUILTIN_EARPIECE)))
        assertEquals("wired", audioOutput(setOf(speaker, AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_BLUETOOTH_A2DP)))
        assertEquals("usb", audioOutput(setOf(speaker, AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_BLUETOOTH_A2DP)))
        assertEquals("bluetooth", audioOutput(setOf(speaker, AudioDeviceInfo.TYPE_BLE_HEADSET)))
        assertEquals("bluetooth", audioOutput(setOf(speaker, AudioDeviceInfo.TYPE_HEARING_AID)))
        assertEquals("hdmi", audioOutput(setOf(AudioDeviceInfo.TYPE_HDMI)))
    }
    @Test fun `no recognizable audio output is unknown`() {
        assertNull(audioOutput(emptySet()))
        assertNull(audioOutput(setOf(AudioDeviceInfo.TYPE_TELEPHONY)))
    }
    @Test fun `locales keep order, use BCP 47 tags and drop duplicates`() {
        val list = listOf("en-US", "es-419", "zh-Hans-CN", "en-US", "sr-Latn").map(Locale::forLanguageTag)
        assertEquals("en-US;es-419;zh-Hans-CN;sr-Latn", localeTags(list))
        assertEquals("he-IL", localeTags(listOf(Locale("iw", "IL"))))
    }
    @Test fun `no usable locale is unknown`() {
        assertNull(localeTags(emptyList()))
        assertNull(localeTags(listOf(Locale.ROOT)))
    }
    @Test fun `locale region is never guessed`() {
        assertEquals("US", localeRegion(Locale.forLanguageTag("en-us")))
        assertEquals("419", localeRegion(Locale.forLanguageTag("es-419")))
        assertNull(localeRegion(Locale.forLanguageTag("en")))
        assertNull(localeRegion(null))
    }
    @Test fun `UTC offset is in minutes at the given instant`() {
        val newYork = TimeZone.getTimeZone("America/New_York")
        assertEquals(-240, utcOffsetMinutes(newYork, 1_783_000_000_000L)) // July 2026, EDT
        assertEquals(-300, utcOffsetMinutes(newYork, 1_767_000_000_000L)) // December 2025, EST
        assertEquals(330, utcOffsetMinutes(TimeZone.getTimeZone("Asia/Kolkata"), 0L))
    }
    @Test fun `cellular subtypes map to radio generations`() {
        assertEquals("2g", cellularGeneration(TelephonyManager.NETWORK_TYPE_EDGE))
        assertEquals("3g", cellularGeneration(TelephonyManager.NETWORK_TYPE_HSPA))
        assertEquals("3g", cellularGeneration(TelephonyManager.NETWORK_TYPE_HSPAP))
        assertEquals("4g", cellularGeneration(TelephonyManager.NETWORK_TYPE_LTE))
        assertEquals("5g", cellularGeneration(TelephonyManager.NETWORK_TYPE_NR))
        assertNull(cellularGeneration(TelephonyManager.NETWORK_TYPE_UNKNOWN))
    }
    @Test fun `GSM, TD-SCDMA and LTE carrier aggregation have generations, IWLAN does not`() {
        assertEquals("2g", cellularGeneration(TelephonyManager.NETWORK_TYPE_GSM))
        assertEquals("3g", cellularGeneration(TelephonyManager.NETWORK_TYPE_TD_SCDMA))
        assertEquals("4g", cellularGeneration(NETWORK_TYPE_LTE_CA))
        assertNull(cellularGeneration(TelephonyManager.NETWORK_TYPE_IWLAN))
    }
    @Test fun `a VPN that names one transport reports it`() {
        val wifiAndVpn = setOf(NetworkCapabilities.TRANSPORT_WIFI, NetworkCapabilities.TRANSPORT_VPN)
        assertEquals("wifi", vpnConnectionType { it in wifiAndVpn })
        val cellularAndVpn = setOf(NetworkCapabilities.TRANSPORT_CELLULAR, NetworkCapabilities.TRANSPORT_VPN)
        assertEquals("cellular", vpnConnectionType { it in cellularAndVpn })
    }
    @Test fun `a VPN over several transports or none stays vpn`() {
        val both = setOf(
            NetworkCapabilities.TRANSPORT_WIFI, NetworkCapabilities.TRANSPORT_CELLULAR, NetworkCapabilities.TRANSPORT_VPN
        )
        assertEquals("vpn", vpnConnectionType { it in both })
        assertEquals("vpn", vpnConnectionType { it == NetworkCapabilities.TRANSPORT_VPN })
    }
    @Test fun `screen size is built only from positive finite values`() {
        assertEquals(ScreenSize(1080, 2400, 3f), screenSizeOf(1080, 2400, 3f))
        assertNull(screenSizeOf(0, 2400, 3f))
        assertNull(screenSizeOf(1080, -1, 3f))
        assertNull(screenSizeOf(1080, 2400, 0f))
        assertNull(screenSizeOf(1080, 2400, Float.NaN))
        assertNull(screenSizeOf(1080, 2400, Float.POSITIVE_INFINITY))
    }
}
