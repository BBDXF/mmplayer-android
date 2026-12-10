package com.mmplayer.android.plugins.config

import okhttp3.*
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.TimeUnit

/** Invokes interceptors with a fake Chain; never starts a socket or an OkHttp call. */
class PluginHttpAuthTest {
    private class Chain(private val req: Request, private val proceed: (Request) -> Response) : Interceptor.Chain {
        override fun request() = req
        override fun proceed(request: Request) = proceed.invoke(request)
        override fun connection(): Connection? = null
        override fun call(): Call = OkHttpClient().newCall(req) // construction only, no execute/enqueue
        override fun connectTimeoutMillis() = 1000
        override fun readTimeoutMillis() = 1000
        override fun writeTimeoutMillis() = 1000
        override fun withConnectTimeout(timeout: Int, unit: TimeUnit): Interceptor.Chain = this
        override fun withReadTimeout(timeout: Int, unit: TimeUnit): Interceptor.Chain = this
        override fun withWriteTimeout(timeout: Int, unit: TimeUnit): Interceptor.Chain = this
    }
    private fun reply(req: Request) = Response.Builder().request(req).protocol(Protocol.HTTP_1_1).code(200).message("fixture").body("".toResponseBody()).build()
    @Test fun redirectReevaluatesDomainsAndDoesNotForwardPreviousCredentials() {
        var config = PluginUserConfig(headers = listOf(HeaderRule("api.example.com", "Cookie", "SESSDATA=usersecret"), HeaderRule("api.example.com", "X-Session", "private-header")))
        val client = PluginHttpAuth.client(OkHttpClient()) { config }
        val network = client.networkInterceptors.last()
        val initial = Request.Builder().url("https://api.example.com/start").header("Cookie", "base=public").header("X-Session", "plugin-base").build()
        val first = client.interceptors.last().intercept(Chain(initial) { req -> network.intercept(Chain(req, ::reply)) })
        assertEquals("base=public; SESSDATA=usersecret", first.request.header("Cookie"))
        assertEquals("private-header", first.request.header("X-Session"))
        // Clear configuration mid-redirect: prior injected-name history still strips the old token.
        config = PluginUserConfig()
        val redirected = network.intercept(Chain(first.request.newBuilder().url("https://cdn.other.example/audio").build(), ::reply))
        assertNull(redirected.request.header("Cookie"))
        assertEquals("plugin-base", redirected.request.header("X-Session"))
    }
    @Test fun backupDomainUsesOnlyItsMatchingRules() {
        val config = PluginUserConfig(headers = listOf(HeaderRule("api.example.com", "Authorization", "Bearer private"), HeaderRule("backup.example.com", "X-Key", "backup-secret")))
        val client = PluginHttpAuth.client(OkHttpClient()) { config }
        val request = Request.Builder().url("https://backup.example.com/audio").build()
        val response = client.interceptors.last().intercept(Chain(request) { req -> client.networkInterceptors.last().intercept(Chain(req, ::reply)) })
        assertNull(response.request.header("Authorization"))
        assertEquals("backup-secret", response.request.header("X-Key"))
    }
}
