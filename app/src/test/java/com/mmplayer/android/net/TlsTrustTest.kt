package com.mmplayer.android.net

import com.mmplayer.android.player.MpvTlsCa
import java.io.File
import java.security.MessageDigest
import java.security.cert.CertificateException
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import javax.net.ssl.X509TrustManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * B-2 (ISRG Root X1 bundle) shape tests, pure JVM: the bundled PEM pins to the canonical
 * X1 digest, the NSC keeps cleartext + adds the raw anchor, the trust manager falls back
 * to the extra anchors when the platform delegate rejects, and the mpv tls-ca-file option
 * gates on API < 25 + file presence.
 */
class TlsTrustTest {

    private val rejecting = object : X509TrustManager {
        override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) {
            throw CertificateException("platform rejected")
        }

        override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) = Unit

        override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
    }

    private val accepting = object : X509TrustManager {
        override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) = Unit

        override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) = Unit

        override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
    }

    @Test
    fun `bundled X1 pem matches the canonical digest and NSC keeps cleartext`() {
        val pem = File("src/main/res/raw/isrg_root_x1.pem")
        assertTrue("missing res/raw/isrg_root_x1.pem", pem.isFile)
        val cert = CertificateFactory.getInstance("X.509").generateCertificate(pem.inputStream()) as X509Certificate
        // Self-signed root, CN=ISRG Root X1.
        assertEquals(cert.subjectX500Principal, cert.issuerX500Principal)
        assertTrue(cert.subjectX500Principal.name.contains("CN=ISRG Root X1"))
        val der = MessageDigest.getInstance("SHA-256").digest(cert.encoded)
        val hex = der.joinToString("") { "%02x".format(it) }
        assertEquals("96bcec06264976f37460779acf28c5a7cfe8a3c0aae11a8ffcee05c0bddf08c6", hex)

        val nsc = File("src/main/res/xml/network_security_config.xml").readText()
        assertTrue("NSC must re-permit cleartext (targetSdk 28+ default is false)", nsc.contains("cleartextTrafficPermitted=\"true\""))
        assertTrue(nsc.contains("@raw/isrg_root_x1"))
        assertTrue(nsc.contains("src=\"system\""))
        val manifest = File("src/main/AndroidManifest.xml").readText()
        assertTrue(manifest.contains("android:networkSecurityConfig=\"@xml/network_security_config\""))
    }

    @Test
    fun `trust manager falls back to extra anchors and mpv option gates on api and file`() {
        val tm = X1AugmentedTrustManager(rejecting, accepting)
        val chain = arrayOf<X509Certificate>()
        // Delegate rejects; the extra-anchor TM accepts -> passes through the fallback.
        tm.checkServerTrusted(chain, "RSA")
        // 3-arg hook without a platform method present -> same 2-arg fallback path.
        tm.checkServerTrusted(chain, "RSA", "example.com")
        // Both reject -> the delegate's exception surfaces (not the extra's).
        val tm2 = X1AugmentedTrustManager(rejecting, rejecting)
        try {
            tm2.checkServerTrusted(chain, "RSA")
            fail("expected CertificateException")
        } catch (e: CertificateException) {
            assertEquals("platform rejected", e.message)
        }

        assertEquals("tls-ca-file=/data/local/tmp/x.pem", MpvTlsCa.option(24, "/data/local/tmp/x.pem"))
        assertNull(MpvTlsCa.option(25, "/data/local/tmp/x.pem"))
        assertNull(MpvTlsCa.option(23, null))
    }
}