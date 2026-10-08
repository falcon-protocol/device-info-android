@file:Suppress("DEPRECATION") // NetworkInfo and sticky broadcasts are how Robolectric sets up these states

package com.falconlabs.deviceinfo

import android.app.ActivityManager
import android.app.LocaleManager
import android.content.BroadcastReceiver
import android.content.ContentResolver
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.content.res.Resources
import android.hardware.display.DisplayManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkInfo
import android.os.BatteryManager
import android.os.Build
import android.os.LocaleList
import android.telephony.TelephonyManager
import android.util.DisplayMetrics
import android.view.Display
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowNetwork
import org.robolectric.shadows.ShadowNetworkCapabilities
import org.robolectric.shadows.ShadowNetworkInfo
import org.robolectric.shadows.ShadowStatFs

/** Each test runs on Android 7, 9, 13 and 15 unless it names its own versions. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [24, 28, 33, 35])
class AndroidDeviceInfoProviderTest {
    private val app: Context get() = RuntimeEnvironment.getApplication()

    @Test fun `a healthy context gives a snapshot`() {
        val info = AndroidDeviceInfoProvider(app).getDeviceInfo()
        assertNotNull(info.brand)
        assertEquals(Build.VERSION.SDK_INT, info.sdkInt)
    }

    @Test fun `RAM comes from one MemoryInfo reading, rounded to the nearest megabyte`() {
        val memory = ActivityManager.MemoryInfo().apply {
            totalMem = 7_848_001_536L
            availMem = 2_912_756_000L
        }
        shadowOf(app.getSystemService(ActivityManager::class.java)).setMemoryInfo(memory)
        val info = AndroidDeviceInfoProvider(app).getDeviceInfo()
        assertEquals(7484L, info.ramTotalMB) // 7484.44 MB
        assertEquals(2778L, info.ramAvailableMB) // 2777.82 MB
    }

    @Test fun `storage comes from the app-data filesystem, rounded to the nearest megabyte`() {
        // Robolectric's StatFs uses 4096-byte blocks: 240264388608 bytes total, 98193911808 available.
        ShadowStatFs.registerStats(app.filesDir, 58_658_298, 23_973_123, 23_973_123)
        val info = AndroidDeviceInfoProvider(app).getDeviceInfo()
        assertEquals(229_134L, info.storageTotalMB) // 229133.98 MB
        assertEquals(93_645L, info.storageFreeMB) // 93645.01 MB
    }

    @Test fun `power state comes from the sticky battery broadcast`() {
        app.sendStickyBroadcast(Intent(Intent.ACTION_BATTERY_CHANGED)
            .putExtra(BatteryManager.EXTRA_LEVEL, 27)
            .putExtra(BatteryManager.EXTRA_SCALE, 100)
            .putExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_CHARGING)
            .putExtra(BatteryManager.EXTRA_PLUGGED, BatteryManager.BATTERY_PLUGGED_USB))
        val power = AndroidDeviceInfoProvider(app).getPowerState()
        assertEquals(0.27f, power.batteryLevel)
        assertEquals("charging", power.batteryStatus)
        assertEquals("usb", power.powerSource)
        assertEquals(false, power.isPowerSaveMode)
    }

    @Test fun `a battery broadcast without extras is unknown, not empty or full`() {
        app.sendStickyBroadcast(Intent(Intent.ACTION_BATTERY_CHANGED))
        val power = AndroidDeviceInfoProvider(app).getPowerState()
        assertNull(power.batteryLevel)
        assertNull(power.batteryStatus)
        assertNull(power.powerSource)
    }

    @Test fun `carrier is the registered operator name, blank is unknown`() {
        val telephony = shadowOf(app.getSystemService(TelephonyManager::class.java))
        telephony.setNetworkOperatorName("Verizon")
        assertEquals("Verizon", AndroidDeviceInfoProvider(app).getCarrier())
        telephony.setNetworkOperatorName("")
        assertNull(AndroidDeviceInfoProvider(app).getCarrier())
    }

    @Test fun `time fields describe one instant in the default zone`() {
        val previous = TimeZone.getDefault()
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("Asia/Kolkata"))
            val info = AndroidDeviceInfoProvider(app).getDeviceInfo()
            assertEquals("Asia/Kolkata", info.timezone)
            assertEquals(330, info.utcOffsetMinutes)
            val expected = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).apply {
                timeZone = TimeZone.getTimeZone("Asia/Kolkata")
            }.format(Date(info.epochMillis))
            assertEquals(expected, info.localTime)
        } finally {
            TimeZone.setDefault(previous)
        }
    }

    @Test fun `no active network is a known none`() {
        shadowOf(connectivity).setActiveNetworkInfo(null)
        assertEquals(
            NetworkState("none", null, isVpn = false, isMetered = null, isInternetValidated = false),
            AndroidDeviceInfoProvider(app).getNetworkState()
        )
    }

    @Test fun `VPN over unmetered Wi-Fi`() {
        activate(
            ConnectivityManager.TYPE_WIFI, 0,
            transports = listOf(NetworkCapabilities.TRANSPORT_WIFI, NetworkCapabilities.TRANSPORT_VPN),
            capabilities = listOfNotNull(
                NetworkCapabilities.NET_CAPABILITY_INTERNET, NetworkCapabilities.NET_CAPABILITY_VALIDATED,
                NetworkCapabilities.NET_CAPABILITY_NOT_METERED,
                NetworkCapabilities.NET_CAPABILITY_NOT_SUSPENDED.takeIf { Build.VERSION.SDK_INT >= Build.VERSION_CODES.P }
            )
        )
        assertEquals(
            NetworkState("wifi", null, isVpn = true, isMetered = false, isInternetValidated = null),
            AndroidDeviceInfoProvider(app).getNetworkState()
        )
    }

    @Test fun `a bare VPN is not attributed to the only physical network`() {
        // Android 7-8 shape, or a VPN with no upstream network: nothing ties it to the LTE network.
        shadowOf(connectivity).clearAllNetworks()
        activateLte()
        activateVpn(NetworkCapabilities.TRANSPORT_VPN)
        assertEquals(
            NetworkState("vpn", null, isVpn = true, isMetered = true, isInternetValidated = null),
            AndroidDeviceInfoProvider(app).getNetworkState()
        )
    }

    @Test fun `a VPN over Wi-Fi and cellular at once does not pick one`() {
        shadowOf(connectivity).clearAllNetworks()
        activateLte()
        activate(ConnectivityManager.TYPE_WIFI, 0,
            listOf(NetworkCapabilities.TRANSPORT_WIFI), listOf(NetworkCapabilities.NET_CAPABILITY_INTERNET))
        activateVpn(NetworkCapabilities.TRANSPORT_VPN, NetworkCapabilities.TRANSPORT_WIFI, NetworkCapabilities.TRANSPORT_CELLULAR)
        assertEquals(
            NetworkState("vpn", null, isVpn = true, isMetered = true, isInternetValidated = null),
            AndroidDeviceInfoProvider(app).getNetworkState()
        )
    }

    @Test fun `a VPN over cellular takes the generation of the only mobile network`() {
        shadowOf(connectivity).clearAllNetworks()
        activateLte()
        activateVpn(NetworkCapabilities.TRANSPORT_VPN, NetworkCapabilities.TRANSPORT_CELLULAR)
        assertEquals(
            NetworkState("cellular", "4g", isVpn = true, isMetered = true, isInternetValidated = null),
            AndroidDeviceInfoProvider(app).getNetworkState()
        )
    }

    @Test fun `a VPN over cellular has no generation when a network cannot be inspected`() {
        shadowOf(connectivity).clearAllNetworks()
        activateLte()
        val unreadable = activate(ConnectivityManager.TYPE_MOBILE, TelephonyManager.NETWORK_TYPE_NR,
            listOf(NetworkCapabilities.TRANSPORT_CELLULAR), listOf(NetworkCapabilities.NET_CAPABILITY_INTERNET))
        shadowOf(connectivity).setNetworkCapabilities(unreadable, null)
        activateVpn(NetworkCapabilities.TRANSPORT_VPN, NetworkCapabilities.TRANSPORT_CELLULAR)
        assertEquals(
            NetworkState("cellular", null, isVpn = true, isMetered = true, isInternetValidated = null),
            AndroidDeviceInfoProvider(app).getNetworkState()
        )
    }

    private fun activateLte() = activate(ConnectivityManager.TYPE_MOBILE, TelephonyManager.NETWORK_TYPE_LTE,
        listOf(NetworkCapabilities.TRANSPORT_CELLULAR), listOf(NetworkCapabilities.NET_CAPABILITY_INTERNET))

    /** A VPN network (its own NetworkInfo has no radio subtype) carrying the given transports. */
    private fun activateVpn(vararg transports: Int) = activate(
        ConnectivityManager.TYPE_VPN, 0,
        transports.toList(),
        listOf(NetworkCapabilities.NET_CAPABILITY_INTERNET, NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    )

    @Test fun `cellular generation is reported even before validation`() {
        activate(
            ConnectivityManager.TYPE_MOBILE, TelephonyManager.NETWORK_TYPE_LTE,
            transports = listOf(NetworkCapabilities.TRANSPORT_CELLULAR),
            capabilities = listOf(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        )
        assertEquals(
            NetworkState("cellular", "4g", isVpn = false, isMetered = true, isInternetValidated = false),
            AndroidDeviceInfoProvider(app).getNetworkState()
        )
    }

    @Test
    @Config(sdk = [24, 27])
    fun `before Android 9 a validated network counts as validated without NOT_SUSPENDED`() {
        activate(ConnectivityManager.TYPE_WIFI, 0, listOf(NetworkCapabilities.TRANSPORT_WIFI),
            listOf(NetworkCapabilities.NET_CAPABILITY_INTERNET, NetworkCapabilities.NET_CAPABILITY_VALIDATED))
        assertEquals(true, AndroidDeviceInfoProvider(app).getNetworkState().isInternetValidated)
    }

    @Test
    @Config(sdk = [28, 35])
    fun `from Android 9 a suspended network is not validated`() {
        activate(ConnectivityManager.TYPE_WIFI, 0, listOf(NetworkCapabilities.TRANSPORT_WIFI),
            listOf(NetworkCapabilities.NET_CAPABILITY_INTERNET, NetworkCapabilities.NET_CAPABILITY_VALIDATED))
        assertEquals(false, AndroidDeviceInfoProvider(app).getNetworkState().isInternetValidated)
    }

    @Test fun `unreadable capabilities make the network unknown`() {
        val network = activate(ConnectivityManager.TYPE_WIFI, 0, emptyList(), emptyList())
        shadowOf(connectivity).setNetworkCapabilities(network, null)
        assertEquals(NetworkState(null, null, null, null, null), AndroidDeviceInfoProvider(app).getNetworkState())
    }

    private val connectivity: ConnectivityManager get() = app.getSystemService(ConnectivityManager::class.java)!!

    /** Makes a connected network of [type] the active one, with the given capabilities. */
    private fun activate(type: Int, subtype: Int, transports: List<Int>, capabilities: List<Int>): Network {
        val info = ShadowNetworkInfo.newInstance(
            NetworkInfo.DetailedState.CONNECTED, type, subtype, true, NetworkInfo.State.CONNECTED
        )
        val network = ShadowNetwork.newInstance(type)
        val caps = ShadowNetworkCapabilities.newInstance()
        transports.forEach { shadowOf(caps).addTransportType(it) }
        capabilities.forEach { shadowOf(caps).addCapability(it) }
        shadowOf(connectivity).apply {
            addNetwork(network, info)
            setActiveNetworkInfo(info)
            setNetworkCapabilities(network, caps)
        }
        return network
    }

    @Test fun `the snapshot has the whole screen's size and scale`() {
        val metrics = DisplayMetrics()
        app.getSystemService(DisplayManager::class.java)!!.getDisplay(Display.DEFAULT_DISPLAY).getRealMetrics(metrics)
        val info = AndroidDeviceInfoProvider(app).getDeviceInfo()
        assertEquals(metrics.widthPixels, info.screenWidthPx)
        assertEquals(metrics.heightPixels, info.screenHeightPx)
        assertEquals(metrics.density, info.screenScale)
        assertEquals(ScreenSize(metrics.widthPixels, metrics.heightPixels, metrics.density),
            AndroidDeviceInfoProvider(app).getScreenSize())
    }

    @Test fun `locales are the user's system languages, not the app's own language`() {
        val appConfiguration = Configuration(app.resources.configuration).apply { setLocales(LocaleList(Locale("es"))) }
        @Suppress("DEPRECATION")
        app.resources.updateConfiguration(appConfiguration, app.resources.displayMetrics)
        val system = Resources.getSystem().configuration.locales
        val provider = AndroidDeviceInfoProvider(app)
        assertEquals(system.toLanguageTags().replace(',', ';'), provider.getLocales())
        assertEquals(system[0].country.ifEmpty { null }, provider.getLocaleRegion())
        assertNotEquals("es", provider.getLocales())
    }

    @Test
    @Config(sdk = [24, 32])
    fun `before Android 13 locales come from the system Resources`() {
        val system = Configuration(Resources.getSystem().configuration).apply {
            setLocales(LocaleList.forLanguageTags("de-AT,en-GB"))
        }
        @Suppress("DEPRECATION")
        Resources.getSystem().updateConfiguration(system, Resources.getSystem().displayMetrics)
        val info = AndroidDeviceInfoProvider(app).getDeviceInfo()
        assertEquals("de-AT;en-GB", info.locales)
        assertEquals("AT", info.localeRegion)
    }

    @Test
    @Config(sdk = [33, 35], shadows = [SystemLocalesShadow::class])
    fun `on Android 13+ locales come from LocaleManager, not the process-wide system Resources`() {
        // A per-app language reaches Resources.getSystem() through the process configuration.
        val polluted = Configuration(Resources.getSystem().configuration).apply { setLocales(LocaleList(Locale.FRANCE)) }
        Resources.getSystem().updateConfiguration(polluted, Resources.getSystem().displayMetrics)
        SystemLocalesShadow.locales = LocaleList.forLanguageTags("en-US,es-419")
        val provider = AndroidDeviceInfoProvider(app)
        assertEquals("en-US;es-419", provider.getLocales())
        assertEquals("US", provider.getLocaleRegion())
        val info = provider.getDeviceInfo()
        assertEquals("en-US;es-419", info.locales)
        assertEquals("US", info.localeRegion)
    }

    @Test
    @Config(sdk = [33, 35])
    fun `without LocaleManager on Android 13+ the locales are unknown, not the app-scoped fallback`() {
        val info = AndroidDeviceInfoProvider(NoServicesContext(app)).getDeviceInfo()
        assertNull(info.locales)
        assertNull(info.localeRegion)
    }

    @Test fun `a device without a battery has no battery level or status`() {
        app.sendStickyBroadcast(Intent(Intent.ACTION_BATTERY_CHANGED)
            .putExtra(BatteryManager.EXTRA_PRESENT, false)
            .putExtra(BatteryManager.EXTRA_LEVEL, 100)
            .putExtra(BatteryManager.EXTRA_SCALE, 100)
            .putExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_FULL)
            .putExtra(BatteryManager.EXTRA_PLUGGED, BatteryManager.BATTERY_PLUGGED_AC))
        val power = AndroidDeviceInfoProvider(app).getPowerState()
        assertNull(power.batteryLevel)
        assertNull(power.batteryStatus)
        assertEquals("ac", power.powerSource)
    }

    @Test fun `missing system services do not prevent construction or a snapshot`() {
        val info = AndroidDeviceInfoProvider(NoServicesContext(app)).getDeviceInfo()
        assertNotNull(info.brand)
        assertNull(info.isLowRamDevice)
        assertNull(info.ramTotalMB)
        assertNull(info.isPowerSaveMode)
        assertNull(info.connectionType)
    }

    @Test fun `throwing framework calls become unknown fields, not exceptions`() {
        assertEveryReadIsUnknown(ThrowingContext(app) { RuntimeException("dead system service") })
    }

    @Test fun `a framework method missing from the device's Android build becomes unknown`() {
        assertEveryReadIsUnknown(ThrowingContext(app) { NoSuchMethodError("removed by the OEM") })
    }

    @Test
    @Config(sdk = [21])
    fun `on Android 5 the provider runs and APIs it lacks are unknown`() {
        setTotalMemory()
        val info = AndroidDeviceInfoProvider(app).getDeviceInfo()
        assertEquals(21, info.sdkInt)
        assertNotNull(info.brand)
        assertNotNull(info.ramTotalMB)
        assertNull(info.locales)
        assertNull(info.connectionType)
    }

    @Test
    @Config(sdk = [23])
    fun `on Android 6 the provider runs and APIs it lacks are unknown`() {
        setTotalMemory()
        val info = AndroidDeviceInfoProvider(app).getDeviceInfo()
        assertEquals(23, info.sdkInt)
        assertNotNull(info.brand)
        assertNotNull(info.ramTotalMB)
        assertNull(info.locales)
    }

    /** By service name: getSystemService(Class) is API 23+. */
    private fun setTotalMemory() {
        val manager = app.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        shadowOf(manager).setMemoryInfo(ActivityManager.MemoryInfo().apply { totalMem = 8_000_000_000L })
    }

    private fun assertEveryReadIsUnknown(context: Context) {
        val info = AndroidDeviceInfoProvider(context).getDeviceInfo()
        assertNotNull(info.brand)
        assertNull(info.isLowRamDevice)
        assertNull(info.ramTotalMB)
        assertNull(info.storageTotalMB)
        assertNull(info.storageFreeMB)
        assertNull(info.batteryLevel)
        assertNull(info.isPowerSaveMode)
        assertNull(info.isAirplaneMode)
        assertNull(info.carrier)
        assertNull(info.audioOutput)
        assertNull(info.deviceType)
        assertNull(info.connectionType)
        assertNull(info.isVpn)
        assertNull(info.isMetered)
        assertNull(info.isInternetValidated)
        assertNull(info.screenWidthPx)
        assertNull(info.screenScale)
        // Before Android 13 locales come from Resources.getSystem(), which does not go through the context.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) assertNull(info.locales)
        assertNull(AndroidDeviceInfoProvider(context).getScreenSize())
    }

    /** LocaleManager whose system locales differ from Resources.getSystem(), as with a per-app language. */
    @Implements(LocaleManager::class)
    class SystemLocalesShadow {
        @Implementation
        fun getSystemLocales(): LocaleList = locales

        companion object {
            var locales: LocaleList = LocaleList.getEmptyLocaleList()
        }
    }

    /** Every getSystemService returns null. */
    private class NoServicesContext(base: Context) : ContextWrapper(base) {
        override fun getApplicationContext(): Context = this
        override fun getSystemService(name: String): Any? = null
    }

    /** Every framework entry point the provider uses throws. */
    private class ThrowingContext(base: Context, private val error: () -> Throwable) : ContextWrapper(base) {
        override fun getApplicationContext(): Context = this
        override fun getSystemService(name: String): Any? = fail()
        override fun registerReceiver(receiver: BroadcastReceiver?, filter: IntentFilter?): Intent? = fail()
        override fun getContentResolver(): ContentResolver = fail()
        override fun getResources(): Resources = fail()
        override fun getPackageManager(): PackageManager = fail()
        override fun getFilesDir(): File = fail()
        private fun fail(): Nothing = throw error()
    }
}
