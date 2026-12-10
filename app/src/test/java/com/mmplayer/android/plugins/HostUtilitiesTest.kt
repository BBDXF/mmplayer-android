package com.mmplayer.android.plugins

import org.junit.Assert.*
import org.junit.Test

class HostUtilitiesTest {
    @Test fun base64RoundTripsUtf8AndAcceptsWhitespace() {
        assertEquals("YWJj", HostUtilities.base64Encode("abc"))
        assertEquals("音乐🎵", HostUtilities.base64Decode(HostUtilities.base64Encode("音乐🎵")))
        assertEquals("abc", HostUtilities.base64Decode("YW\nJj"))
    }
    @Test fun invalidBase64FailsWithoutExecutingAnything() {
        assertTrue(runCatching { HostUtilities.base64Decode("not*base64") }.isFailure)
    }
}
