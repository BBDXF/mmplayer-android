package com.mmplayer.android.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 「关于」页版本属性归一化："mpv 0.38.0" → "0.38.0"、裸版本原样、null/空白 → null。 */
class DiagnosticsTest {
    @Test
    fun `strips the mpv prefix and normalizes blanks to null`() {
        assertEquals("0.38.0", Diagnostics.stripVersionPrefix("mpv 0.38.0"))
        assertEquals("0.38.0", Diagnostics.stripVersionPrefix("  mpv 0.38.0  "))
        assertEquals("6.11", Diagnostics.stripVersionPrefix("6.11"))
        assertNull(Diagnostics.stripVersionPrefix(null))
        assertNull(Diagnostics.stripVersionPrefix(""))
        assertNull(Diagnostics.stripVersionPrefix("   "))
    }
}