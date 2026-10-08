package com.falconlabs.deviceinfo

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class CachedValueTest {
    @Test fun `the first non-null value is read once and kept`() {
        var reads = 0
        val cached = CachedValue { reads++; "value" }
        assertEquals("value", cached.get())
        assertEquals("value", cached.get())
        assertEquals(1, reads)
    }

    @Test fun `an unknown value is read again on the next call`() {
        val results = ArrayDeque(listOf(null, "late"))
        val cached = CachedValue { results.removeFirst() }
        assertNull(cached.get())
        assertEquals("late", cached.get())
    }
}
