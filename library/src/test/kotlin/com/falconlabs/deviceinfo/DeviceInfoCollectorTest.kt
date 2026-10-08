package com.falconlabs.deviceinfo

import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class DeviceInfoCollectorTest {
    private val real = AndroidDeviceInfoProvider(RuntimeEnvironment.getApplication())

    @Test fun `a stalled refresh blocks nobody and is not duplicated`() {
        val release = CountDownLatch(1)
        val provider = SlowProvider(real, release)
        val collector = DeviceInfoCollector(provider)

        assertTrue(collector.refresh())
        assertFalse(collector.refresh())
        assertFalse(collector.refresh())
        assertNull(collector.latest())

        release.countDown()
        waitUntil { collector.latest() != null }
        assertEquals(1, provider.calls.get())
        waitUntil { collector.refresh() }
    }

    @Test fun `a refresh stores a snapshot with its timing`() {
        val collector = DeviceInfoCollector(real)
        val done = CountDownLatch(1)
        assertTrue(collector.refresh { done.countDown() })
        assertTrue(done.await(5, TimeUnit.SECONDS))
        assertEquals(real.getModel(), collector.latest()?.info?.model)
        assertTrue(collector.latest()!!.durationMillis >= 0)
    }

    @Test fun `a failing refresh keeps the previous snapshot and allows the next one`() {
        val provider = FailingAfterFirstProvider(real)
        val collector = DeviceInfoCollector(provider)
        awaitSnapshot(collector, CountDownLatch(1))
        val first = collector.latest()

        val attempted = CountDownLatch(1)
        provider.onFailure = { attempted.countDown() }
        assertTrue(collector.refresh())
        assertTrue(attempted.await(5, TimeUnit.SECONDS))
        waitUntil { collector.refresh() }
        assertSame(first, collector.latest())
    }

    @Test fun `a missing framework method fails the refresh, not the app`() {
        val provider = FailingAfterFirstProvider(real) { NoSuchMethodError("removed by the OEM") }
        // On a device, anything escaping the worker thread kills the app; record it instead.
        val escaped = AtomicReference<Throwable?>()
        val worker = Executors.newSingleThreadExecutor { task ->
            Thread(task).apply { setUncaughtExceptionHandler { _, e -> escaped.set(e) } }
        }
        val collector = DeviceInfoCollector(provider, worker)
        awaitSnapshot(collector, CountDownLatch(1))
        val first = collector.latest()

        val attempted = CountDownLatch(1)
        provider.onFailure = { attempted.countDown() }
        assertTrue(collector.refresh())
        assertTrue(attempted.await(5, TimeUnit.SECONDS))
        waitUntil { collector.refresh() }
        assertSame(first, collector.latest())
        assertNull(escaped.get())
    }

    private fun awaitSnapshot(collector: DeviceInfoCollector, done: CountDownLatch) {
        waitUntil { collector.refresh { done.countDown() } }
        assertTrue(done.await(5, TimeUnit.SECONDS))
    }

    private fun waitUntil(condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 5_000
        while (!condition()) {
            check(System.currentTimeMillis() < deadline) { "condition not met in time" }
            Thread.sleep(5)
        }
    }

    private class SlowProvider(real: DeviceInfoProvider, private val release: CountDownLatch) :
        DeviceInfoProvider by real {
        private val delegate = real
        val calls = AtomicInteger()
        override fun getDeviceInfo(): DeviceInfo {
            calls.incrementAndGet()
            release.await()
            return delegate.getDeviceInfo()
        }
    }

    private class FailingAfterFirstProvider(
        real: DeviceInfoProvider,
        private val error: () -> Throwable = { IllegalStateException("broken provider") }
    ) : DeviceInfoProvider by real {
        private val delegate = real
        private var calls = 0
        @Volatile var onFailure: () -> Unit = {}
        override fun getDeviceInfo(): DeviceInfo {
            if (calls++ == 0) return delegate.getDeviceInfo()
            onFailure()
            throw error()
        }
    }
}
