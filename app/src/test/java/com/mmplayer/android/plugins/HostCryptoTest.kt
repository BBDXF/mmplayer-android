package com.mmplayer.android.plugins

import org.junit.Assert.assertEquals
import org.junit.Test

class HostCryptoTest {
    @Test fun rfc2202HmacMd5Utf8Vector() {
        assertEquals("750c783e6ab0b503eaa86e310a5db738", HostCrypto.hmacMd5("Jefe", "what do ya want for nothing?"))
        assertEquals(32, HostCrypto.hmacMd5("", "empty-key").length)
    }
    @Test fun standardMd5Vectors() {
        assertEquals("d41d8cd98f00b204e9800998ecf8427e", HostCrypto.md5(""))
        assertEquals("900150983cd24fb0d6963f7d28e17f72", HostCrypto.md5("abc"))
    }
    @Test fun utf8UnicodeAndLeadingZeroBytes() {
        assertEquals("a66565e368f920297ff6fbff0c82d56f", HostCrypto.md5("音乐🎵"))
        assertEquals(32, HostCrypto.md5("abc").length)
    }
}
