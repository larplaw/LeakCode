package dev.leakcode.core.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class DisplayPolicyTest {
    @Test
    fun `ui scale clamps to supported range and snaps to five percent steps`() {
        assertEquals(1.0f, DisplayPolicy.normalizeScale(1.0f), 0.0001f)
        assertEquals(1.0f, DisplayPolicy.normalizeScale(Float.NaN), 0.0001f)
        assertEquals(1.0f, DisplayPolicy.normalizeScale(Float.POSITIVE_INFINITY), 0.0001f)
        assertEquals(0.85f, DisplayPolicy.normalizeScale(0.1f), 0.0001f)
        assertEquals(1.2f, DisplayPolicy.normalizeScale(4.0f), 0.0001f)
        assertEquals(0.9f, DisplayPolicy.normalizeScale(0.88f), 0.0001f)
        assertEquals(1.05f, DisplayPolicy.normalizeScale(1.06f), 0.0001f)
        assertEquals(1.1f, DisplayPolicy.normalizeScale(1.1f), 0.0001f)
    }

    @Test
    fun `preset scales are already normalized`() {
        for (scale in DisplayPolicy.SCALES) {
            assertEquals(scale, DisplayPolicy.normalizeScale(scale), 0.0001f)
        }
    }
}
