package com.falconlabs.deviceinfo

/**
 * Caches the first non-null result of [read]; while the value is unknown, every [get] reads again.
 * No lock: two threads may both read the first time, which is harmless for idempotent reads
 * and means a stalled read never blocks other callers.
 */
internal class CachedValue<T : Any>(private val read: () -> T?) {
    @Volatile private var value: T? = null

    fun get(): T? = value ?: read()?.also { value = it }
}
