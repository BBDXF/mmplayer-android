package com.mmplayer.android.plugins

import org.junit.Assert.*
import org.junit.Test

class HostUtilitiesTest {
    @Test fun base64RoundTripsUtf8AndAcceptsWhitespace() {
        assertEquals("YWJj", HostUtilities.base64Encode("abc"))
        assertEquals("音乐🎵", HostUtilities.base64Decode(HostUtilities.base64Encode("音乐🎵")))
        assertEquals("abc", HostUtilities.base64Decode("YW\nJj"))
    }
    @Test fun hexEncodeAndDecodeRoundTripUtf8() {
        assertEquals("616263", HostUtilities.hexEncode("abc"))
        assertEquals("e99fb3e4b990f09f8eb5", HostUtilities.hexEncode("音乐🎵"))
        assertEquals("abc", HostUtilities.hexDecode("616263"))
        assertEquals("音乐🎵", HostUtilities.hexDecode(HostUtilities.hexEncode("音乐🎵")))
        assertEquals("abc", HostUtilities.hexDecode("616263".uppercase()))
        assertEquals("", HostUtilities.hexDecode(""))
    }
}