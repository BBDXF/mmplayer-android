package com.mmplayer.android.net

import android.content.Context
import android.os.Build
import com.mmplayer.android.R
import java.security.KeyStore
import java.security.cert.CertificateException
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager

/**
 * Adds bundled roots on top of the platform default trust manager. ISRG Root X1 entered the
 * Android system store only at API 25 (7.1.1) and Let's Encrypt's DST cross-sign expired
 * 2024-09-30 unrenewed, so API 23-24 devices fail every LE-served chain (netease,
 * radio-browser, lrclib APIs). Chains the delegate rejects are retried against an anchor set
 * built from the extra certs; everything else keeps the platform path.
 *
 * The Conscrypt 3-arg `checkServerTrusted(chain, authType, host)` hook is delegated
 * reflectively when the platform TM has it (OkHttp's Android note), preserving endpoint
 * identification; without it the 3-arg call falls back to the 2-arg path.
 */
class X1AugmentedTrustManager(
    private val delegate: X509TrustManager,
    private val extra: X509TrustManager,
) : X509TrustManager {

    private val hostCheck = runCatching {
        delegate.javaClass.getMethod(
            "checkServerTrusted",
            Array<X509Certificate>::class.java, String::class.java, String::class.java,
        )
    }.getOrNull()

    override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) {
        try {
            delegate.checkServerTrusted(chain, authType)
        } catch (e: CertificateException) {
            try {
                extra.checkServerTrusted(chain, authType)
            } catch (ignored: CertificateException) {
                throw e
            }
        }
    }

    override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) {
        delegate.checkClientTrusted(chain, authType)
    }

    private fun X509TrustManager.acceptedIssuers(): List<X509Certificate> =
        runCatching { getAcceptedIssuers()?.toList() }.getOrNull() ?: emptyList()

    /** Conscrypt hook (endpoint identification); same try/extra fallback as the 2-arg path. */
    @Throws(CertificateException::class)
    fun checkServerTrusted(chain: Array<X509Certificate>, authType: String, host: String) {
        val method = hostCheck
        if (method == null) {
            checkServerTrusted(chain, authType)
            return
        }
        try {
            method.invoke(delegate, chain, authType, host)
        } catch (e: java.lang.reflect.InvocationTargetException) {
            val cause = e.targetException
            if (cause is CertificateException) {
                try {
                    extra.checkServerTrusted(chain, authType)
                } catch (ignored: CertificateException) {
                    throw cause
                }
            } else throw cause
        }
    }

    override fun getAcceptedIssuers(): Array<X509Certificate> =
        (delegate.acceptedIssuers() + extra.acceptedIssuers()).toTypedArray()

    companion object {
        /**
         * The augmented TM when the platform store lacks X1 (API 23-24), null on 25+ or on
         * any construction failure — the caller then keeps the plain platform default.
         */
        fun augmented(context: Context): X509TrustManager? {
            if (Build.VERSION.SDK_INT >= 25) return null
            return runCatching {
                val systemTmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
                    .apply { init(null as KeyStore?) }
                val delegate = systemTmf.trustManagers.filterIsInstance<X509TrustManager>().first()
                val certs = context.resources.openRawResource(R.raw.isrg_root_x1).use { input ->
                    CertificateFactory.getInstance("X.509").generateCertificates(input).map { it as X509Certificate }
                }
                val ks = KeyStore.getInstance(KeyStore.getDefaultType()).apply {
                    load(null, null)
                    certs.forEachIndexed { i, c -> setCertificateEntry("bundled-$i", c) }
                }
                val extraTmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
                    .apply { init(ks) }
                val extra = extraTmf.trustManagers.filterIsInstance<X509TrustManager>().first()
                X1AugmentedTrustManager(delegate, extra)
            }.getOrNull()
        }
    }
}