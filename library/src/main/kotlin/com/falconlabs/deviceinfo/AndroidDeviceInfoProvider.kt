package com.falconlabs.deviceinfo

import android.app.ActivityManager
import android.app.LocaleManager
import android.app.UiModeManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.content.res.Resources
import android.hardware.display.DisplayManager
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Build
import android.os.LocaleList
import android.os.PowerManager
import android.os.StatFs
import android.provider.Settings
import android.telephony.TelephonyManager
import android.util.DisplayMetrics
import android.view.Display
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import org.codehaus.mojo.animal_sniffer.IgnoreJRERequirement

/**
 * Supported on Android API 24+. Create one instance per process (e.g. in the Application) and reuse it.
 *
 * Neither the constructor nor any method throws: a missing system service or a failing call
 * makes only the affected values `null` (unknown). On older Android versions the same holds, and
 * values that Android version cannot report are `null`. Values that cannot change while the process lives are cached
 * once known; everything else is read from the system on every call. RAM and storage sizes are
 * whole megabytes (1 MB = 1,048,576 bytes), rounded so exact sizes cannot help fingerprint a device.
 *
 * [getNetworkState] needs the ACCESS_NETWORK_STATE permission in the app manifest.
 */
class AndroidDeviceInfoProvider(context: Context) : DeviceInfoProvider {
    private val appContext: Context = context.applicationContext ?: context

    private val cachedEmulator by lazy { detectEmulator() }
    private val cachedLowRamDevice = CachedValue {
        readOrNull { service<ActivityManager>(Context.ACTIVITY_SERVICE)?.isLowRamDevice }
    }
    private val cachedTotalMemoryMB = CachedValue {
        memoryInfo()?.totalMem?.let(::positiveOrNull)?.let(::roundedMegabytes)
    }
    private val cachedTotalDiskCapacityMB = CachedValue {
        readOrNull { appDataFileSystem().totalBytes }?.let(::roundedMegabytes)
    }

    override fun getDeviceInfo(): DeviceInfo {
        val network = getNetworkState()
        val screen = getScreenSize()
        val power = getPowerState()
        val now = System.currentTimeMillis()
        val zone = readOrNull { TimeZone.getDefault() }
        val systemLocales = readOrNull { systemLocales() }
        return DeviceInfo(
            brand = getBrand(),
            manufacturer = getManufacturer(),
            model = getModel(),
            hardware = getHardware(),
            board = getBoard(),
            osVersion = getOsVersion(),
            sdkInt = getSdkInt(),
            deviceType = getDeviceType(),
            isEmulator = isEmulator(),
            isLowRamDevice = isLowRamDevice(),
            ramTotalMB = getTotalMemoryMB(),
            ramAvailableMB = getAvailableMemoryMB(),
            storageTotalMB = getTotalDiskCapacityMB(),
            storageFreeMB = getFreeDiskStorageMB(),
            batteryLevel = power.batteryLevel,
            batteryStatus = power.batteryStatus,
            powerSource = power.powerSource,
            isPowerSaveMode = power.isPowerSaveMode,
            isAirplaneMode = isAirplaneMode(),
            audioOutput = getAudioOutput(),
            carrier = getCarrier(),
            locales = systemLocales?.let(::localeTags),
            localeRegion = systemLocales?.let { localeRegion(it.firstOrNull()) },
            timezone = zone?.id,
            epochMillis = now,
            utcOffsetMinutes = zone?.let { utcOffsetMinutes(it, now) },
            localTime = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
                .apply { zone?.let { timeZone = it } }
                .format(Date(now)),
            connectionType = network.connectionType,
            cellularGeneration = network.cellularGeneration,
            isVpn = network.isVpn,
            isMetered = network.isMetered,
            isInternetValidated = network.isInternetValidated,
            screenWidthPx = screen?.widthPx,
            screenHeightPx = screen?.heightPx,
            screenScale = screen?.scale
        )
    }

    // Fixed for the life of the process; Build fields are already constants

    override fun getBrand(): String? = knownBuildValue(Build.BRAND)
    override fun getManufacturer(): String? = knownBuildValue(Build.MANUFACTURER)
    override fun getModel(): String? = knownBuildValue(Build.MODEL)
    override fun getHardware(): String? = knownBuildValue(Build.HARDWARE)
    override fun getBoard(): String? = knownBuildValue(Build.BOARD)
    override fun getOsVersion(): String? = knownBuildValue(Build.VERSION.RELEASE)
    override fun getSdkInt(): Int = Build.VERSION.SDK_INT
    override fun isEmulator(): Boolean = cachedEmulator
    override fun isLowRamDevice(): Boolean? = cachedLowRamDevice.get()
    override fun getTotalMemoryMB(): Long? = cachedTotalMemoryMB.get()
    override fun getTotalDiskCapacityMB(): Long? = cachedTotalDiskCapacityMB.get()

    // Can change while the app runs; read on every call

    /** Each source is tried in turn; one that fails or has no answer falls through to the next. */
    override fun getDeviceType(): String? {
        val isFireTv = readOrNull { appContext.packageManager.hasSystemFeature("amazon.hardware.fire_tv") }
        val isTelevision = readOrNull {
            service<UiModeManager>(Context.UI_MODE_SERVICE)?.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION
        }
        if (isFireTv == true || isTelevision == true) return "tv"
        readOrNull { deviceTypeForSmallestWidth(appContext.resources.configuration.smallestScreenWidthDp) }
            ?.let { return it }
        return readOrNull {
            val display = service<DisplayManager>(Context.DISPLAY_SERVICE)?.getDisplay(Display.DEFAULT_DISPLAY)
            val metrics = DisplayMetrics()
            @Suppress("DEPRECATION")
            display?.getRealMetrics(metrics) ?: return@readOrNull null
            screenDiagonalInches(metrics.widthPixels, metrics.heightPixels, metrics.xdpi, metrics.ydpi)
                ?.let(::deviceTypeForDiagonal)
        }
    }

    /** A Build field missing on a broken ROM counts as empty, so it cannot fail the snapshot. */
    private fun detectEmulator(): Boolean = isEmulator(
        EmulatorSignals(
            fingerprint = Build.FINGERPRINT.orEmpty(),
            model = Build.MODEL.orEmpty(),
            manufacturer = Build.MANUFACTURER.orEmpty(),
            hardware = Build.HARDWARE.orEmpty(),
            product = Build.PRODUCT.orEmpty(),
            board = Build.BOARD.orEmpty(),
            bootloader = Build.BOOTLOADER.orEmpty(),
            brand = Build.BRAND.orEmpty(),
            device = Build.DEVICE.orEmpty()
        )
    )

    /** One read of the sticky battery broadcast (no receiver stays registered). */
    override fun getPowerState(): PowerState {
        val intent = readOrNull {
            appContext.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        }
        // Devices without a battery (TV boxes, kiosks) report a fake level and charger.
        val battery = intent?.takeIf { readOrNull { it.getBooleanExtra(BatteryManager.EXTRA_PRESENT, true) } == true }
        return PowerState(
            batteryLevel = readOrNull {
                battery?.let {
                    batteryLevel(it.getIntExtra(BatteryManager.EXTRA_LEVEL, -1), it.getIntExtra(BatteryManager.EXTRA_SCALE, -1))
                }
            },
            batteryStatus = readOrNull { battery?.let { batteryStatus(it.getIntExtra(BatteryManager.EXTRA_STATUS, -1)) } },
            powerSource = readOrNull { intent?.let { powerSource(it.getIntExtra(BatteryManager.EXTRA_PLUGGED, -1)) } },
            isPowerSaveMode = readOrNull { service<PowerManager>(Context.POWER_SERVICE)?.isPowerSaveMode }
        )
    }

    override fun isAirplaneMode(): Boolean? = readOrNull {
        Settings.Global.getInt(appContext.contentResolver, Settings.Global.AIRPLANE_MODE_ON) != 0
    }

    override fun getAudioOutput(): String? = readOrNull {
        val devices = service<AudioManager>(Context.AUDIO_SERVICE)?.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        devices?.let { list -> audioOutput(list.mapTo(HashSet()) { it.type }) }
    }

    override fun getCarrier(): String? = readOrNull {
        service<TelephonyManager>(Context.TELEPHONY_SERVICE)?.networkOperatorName?.ifBlank { null }
    }

    override fun getFreeDiskStorageMB(): Long? =
        readOrNull { appDataFileSystem().availableBytes }?.let(::roundedMegabytes)

    override fun getAvailableMemoryMB(): Long? =
        memoryInfo()?.let { availableMemory(it.totalMem, it.availMem) }?.let(::roundedMegabytes)

    // Locale and time

    override fun getLocales(): String? = readOrNull { systemLocales()?.let(::localeTags) }

    override fun getLocaleRegion(): String? = readOrNull { systemLocales()?.let { localeRegion(it.firstOrNull()) } }

    override fun getTimeZone(): String? = readOrNull { TimeZone.getDefault().id }

    // Network

    /**
     * One reading of the active network: every field describes the same moment. Under a VPN,
     * the type and generation describe the network the VPN runs over only when Android names
     * exactly one, and isInternetValidated is unknown: Android marks VPNs validated without checking them.
     */
    override fun getNetworkState(): NetworkState = readOrNull {
        val manager = service<ConnectivityManager>(Context.CONNECTIVITY_SERVICE) ?: return@readOrNull null
        val network = manager.activeNetwork ?: return@readOrNull NO_NETWORK
        val capabilities = manager.getNetworkCapabilities(network) ?: return@readOrNull null
        val isVpn = capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
        val type = if (isVpn) {
            vpnConnectionType(capabilities::hasTransport)
        } else {
            connectionTypeForTransports(capabilities::hasTransport)
        }
        @Suppress("DEPRECATION")
        val generation = if (type == "cellular") {
            readOrNull { manager.getNetworkInfo(network)?.subtype?.let(::cellularGeneration) }
                ?: if (isVpn) mobileSubtypes(manager)?.singleOrNull()?.let(::cellularGeneration) else null
        } else {
            null
        }
        NetworkState(
            connectionType = type,
            cellularGeneration = generation,
            isVpn = isVpn,
            isMetered = !capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED),
            isInternetValidated = if (isVpn) {
                null
            } else {
                capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                    capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) &&
                    (Build.VERSION.SDK_INT < Build.VERSION_CODES.P ||
                        capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_SUSPENDED))
            }
        )
    } ?: UNKNOWN_NETWORK

    /**
     * Radio subtypes of the connected non-VPN mobile networks with internet, which a VPN over
     * cellular can run over. Null if any network cannot be inspected: the list may be incomplete.
     */
    @Suppress("DEPRECATION")
    private fun mobileSubtypes(manager: ConnectivityManager): List<Int>? = readOrNull {
        manager.allNetworks.mapNotNull { network ->
            val capabilities = manager.getNetworkCapabilities(network) ?: return@readOrNull null
            if (!capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) ||
                capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN) ||
                !capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            ) {
                return@mapNotNull null
            }
            val info = manager.getNetworkInfo(network) ?: return@readOrNull null
            info.subtype.takeIf { info.isConnected }
        }
    }

    // Screen

    override fun getScreenSize(): ScreenSize? = readOrNull {
        val display = service<DisplayManager>(Context.DISPLAY_SERVICE)?.getDisplay(Display.DEFAULT_DISPLAY)
            ?: return@readOrNull null
        val metrics = DisplayMetrics()
        @Suppress("DEPRECATION")
        display.getRealMetrics(metrics)
        screenSizeOf(metrics.widthPixels, metrics.heightPixels, metrics.density)
    }

    /** The filesystem that holds this app's data, i.e. the space the app can actually use. */
    private fun appDataFileSystem() = StatFs(appContext.filesDir.absolutePath)

    private fun memoryInfo(): ActivityManager.MemoryInfo? = readOrNull {
        val manager = service<ActivityManager>(Context.ACTIVITY_SERVICE) ?: return@readOrNull null
        ActivityManager.MemoryInfo().also { manager.getMemoryInfo(it) }
    }

    /**
     * The user's language list from system settings, most preferred first: the one source for every
     * locale field. Not the app's own language: on Android 13+ a per-app language also reaches
     * Resources.getSystem(), so only LocaleManager tells them apart there. Null if that service is missing.
     */
    private fun systemLocales(): List<Locale>? {
        val localeList = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            localeManagerLocales() ?: return null
        } else {
            Resources.getSystem().configuration.locales
        }
        return List(localeList.size()) { localeList[it] }.filterNotNull()
    }

    /** Android 13+ only: the API 24 signature check skips this method because LocaleManager is newer. */
    @IgnoreJRERequirement
    private fun localeManagerLocales(): LocaleList? = service<LocaleManager>(Context.LOCALE_SERVICE)?.systemLocales

    private inline fun <reified T> service(name: String): T? = appContext.getSystemService(name) as? T

    /**
     * The one guard around every framework read: an ordinary failure, or a framework method or
     * class missing from this device's Android build (LinkageError), becomes unknown.
     */
    private inline fun <T> readOrNull(block: () -> T?): T? = try {
        block()
    } catch (_: Exception) {
        null
    } catch (_: LinkageError) {
        null
    }

    private companion object {
        val UNKNOWN_NETWORK = NetworkState(null, null, null, null, null)
        val NO_NETWORK = NetworkState("none", null, isVpn = false, isMetered = null, isInternetValidated = false)
    }
}
