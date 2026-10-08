package com.falconlabs.deviceinfo

import java.util.concurrent.Executor
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Keeps the latest [DeviceInfo] snapshot, collected in the background, so an ad request
 * never waits for system services: it reads [latest] and proceeds with whatever is there.
 *
 * Create one per process and call [refresh] whenever a fresh snapshot is useful (app start,
 * foreground, ahead of an ad slot). At most one collection runs at a time; while one is running,
 * possibly stalled inside a system call, further refreshes are skipped, so threads and
 * queued work never pile up.
 */
class DeviceInfoCollector(
    private val provider: DeviceInfoProvider,
    private val executor: Executor = Executors.newSingleThreadExecutor { task ->
        Thread(task, "device-info").apply { isDaemon = true }
    }
) {
    /** A snapshot plus when it was finished and how long collecting it took. */
    class Snapshot(val info: DeviceInfo, val collectedAtMillis: Long, val durationMillis: Long)

    @Volatile private var latest: Snapshot? = null
    private val inFlight = AtomicBoolean(false)

    /** The most recent snapshot, or null before the first one completes. Never blocks. */
    fun latest(): Snapshot? = latest

    /**
     * Starts collecting a new snapshot in the background and returns true, or returns false
     * if a collection is already running. [onDone] runs on the background thread after a
     * successful collection; a failed one keeps the previous snapshot.
     */
    fun refresh(onDone: ((Snapshot) -> Unit)? = null): Boolean {
        if (!inFlight.compareAndSet(false, true)) return false
        try {
            executor.execute {
                try {
                    val started = System.nanoTime()
                    val info = provider.getDeviceInfo()
                    val snapshot = Snapshot(
                        info = info,
                        collectedAtMillis = System.currentTimeMillis(),
                        durationMillis = (System.nanoTime() - started) / 1_000_000
                    )
                    latest = snapshot
                    onDone?.invoke(snapshot)
                } catch (_: Exception) {
                    // Keep the previous snapshot; the next refresh tries again.
                } catch (_: LinkageError) {
                    // Same; uncaught, it would crash the app from this background thread.
                } finally {
                    inFlight.set(false)
                }
            }
        } catch (e: Exception) {
            inFlight.set(false)
            return false
        }
        return true
    }
}
