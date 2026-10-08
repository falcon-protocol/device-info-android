package com.falconlabs.deviceinfo

/**
 * Reads device information. No method throws; `null` means unknown. RAM and storage sizes
 * are whole megabytes (1 MB = 1,048,576 bytes), rounded to the nearest one.
 * Methods can block on system services, so call them off the main thread
 * (see [DeviceInfoCollector]).
 */
interface DeviceInfoProvider {
    /** Cached static values plus a fresh reading of every dynamic one. */
    fun getDeviceInfo(): DeviceInfo

    // Fixed for the life of the process: read once, then cached
    fun getBrand(): String?
    fun getManufacturer(): String?
    fun getModel(): String?
    fun getHardware(): String?
    fun getBoard(): String?
    fun getOsVersion(): String?
    fun getSdkInt(): Int
    fun isEmulator(): Boolean
    fun isLowRamDevice(): Boolean?
    fun getTotalMemoryMB(): Long?
    fun getTotalDiskCapacityMB(): Long?

    // Can change while the app runs: read on every call
    fun getDeviceType(): String?
    fun getAvailableMemoryMB(): Long?
    fun getFreeDiskStorageMB(): Long?
    fun getPowerState(): PowerState
    fun isAirplaneMode(): Boolean?
    fun getAudioOutput(): String?
    fun getCarrier(): String?
    fun getLocales(): String?
    fun getLocaleRegion(): String?
    fun getTimeZone(): String?
    fun getNetworkState(): NetworkState

    /** The whole default display, including system bars, in its current orientation. */
    fun getScreenSize(): ScreenSize?
}
