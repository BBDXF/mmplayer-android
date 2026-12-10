package com.mmplayer.android.plugins.config

import okhttp3.Headers
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Request

/** Evaluates actual hosts at every network hop, including redirects/backup URLs/HLS segments. */
object PluginHttpAuth {
    private data class Original(val host: String, val headers: Headers, var lastHost: String = host, val injectedNames: MutableSet<String> = linkedSetOf())
    fun client(base: OkHttpClient, config: () -> PluginUserConfig): OkHttpClient = base.newBuilder()
        .addInterceptor(Interceptor { chain ->
            val request = chain.request()
            chain.proceed(request.newBuilder().tag(Original::class.java, Original(request.url.host, request.headers)).build())
        })
        .addNetworkInterceptor(Interceptor { chain ->
            val request = chain.request()
            val current = config()
            val original = request.tag(Original::class.java)
            original?.injectedNames?.addAll(current.headers.map { it.headerName })
            val builder = request.newBuilder()
            if (original != null && original.lastHost != request.url.host) {
                // OkHttp can retain custom headers across redirects. Restore the original plugin
                // header, not credentials injected for the previous domain; strip auth cross-host.
                for (name in original.injectedNames.distinctBy { it.lowercase() }) {
                    builder.removeHeader(name)
                    if (!name.equals("Cookie", true) && !name.equals("Authorization", true)) original.headers.values(name).forEach { builder.addHeader(name, it) }
                }
                builder.removeHeader("Cookie").removeHeader("Authorization")
            }
            val clean = builder.build()
            val merged = HeaderRules.apply(clean.url.toString(), clean.headers.names().associateWith { clean.header(it).orEmpty() }, current.headers)
            val secured = clean.newBuilder()
            for ((name, value) in merged) secured.header(name, value)
            original?.lastHost = request.url.host
            chain.proceed(secured.build())
        }).build()
}
