package app.ember.tv.player.nuvio

import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.okhttp.OkHttpDataSource
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.Dns
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import app.ember.tv.data.HttpIdentity
import app.ember.tv.data.StreamHeaders
import java.net.Inet4Address
import java.net.InetAddress
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/**
 * Nuvio KE's playback HTTP (PlayerPlaybackNetworking, GPL v3): one OkHttp client for stream
 * bytes with IPv4-first DNS, a per-host cookie jar, a wide dispatcher and connection retry.
 * Nuvio KE's trust-all retry for self-signed servers is left out: Ember keeps certificate checks.
 */
internal object PlaybackHttp {
    /** Reorders resolved addresses IPv4 first (no 60 s waits on networks with broken IPv6). */
    private class IPv4FirstDns(private val delegate: Dns = Dns.SYSTEM) : Dns {
        override fun lookup(hostname: String): List<InetAddress> =
            delegate.lookup(hostname).sortedBy { if (it is Inet4Address) 0 else 1 }
    }

    /** Cookies a stream host sets go back to it on later requests (redirect cookies). */
    private fun cookieJar(): CookieJar = object : CookieJar {
        private val store = ConcurrentHashMap<String, MutableList<Cookie>>()
        override fun loadForRequest(url: HttpUrl): List<Cookie> {
            val host = store[url.host] ?: return emptyList()
            synchronized(host) { return host.filter { it.expiresAt > System.currentTimeMillis() && it.matches(url) } }
        }
        override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
            val host = store.getOrPut(url.host) { mutableListOf() }
            synchronized(host) { cookies.forEach { c -> host.removeAll { it.name == c.name }; host.add(c) } }
        }
    }

    private val base: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .dispatcher(okhttp3.Dispatcher().apply { maxRequests = 64; maxRequestsPerHost = 32 })
            .dns(IPv4FirstDns())
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .retryOnConnectionFailure(true)
            .build()
    }

    /** The data source factory for stream bytes, with Ember's connect and read limits. */
    @OptIn(UnstableApi::class)
    fun factory(
        connectSeconds: Int,
        readSeconds: Int,
        headers: Map<String, String> = emptyMap(),
        onlyFor: String? = null,
    ): OkHttpDataSource.Factory {
        val userAgent = StreamHeaders.userAgent(headers)
        val custom = StreamHeaders.withoutUserAgent(headers)
        val client = base.newBuilder()
            .cookieJar(cookieJar())
            .connectTimeout(connectSeconds.toLong(), TimeUnit.SECONDS)
            .readTimeout(readSeconds.toLong(), TimeUnit.SECONDS)
        if (custom.isNotEmpty() || userAgent != null) {
            val originForFactory = AtomicReference(onlyFor?.toHttpUrlOrNull())
            client.addInterceptor { chain ->
                val request = chain.request()
                val origin = if (onlyFor == null) originForFactory.updateAndGet { it ?: request.url }
                    else originForFactory.get()
                chain.proceed(request.newBuilder().tag(HeaderOrigin::class.java, origin?.let(::HeaderOrigin)).build())
            }
            client.addNetworkInterceptor { chain ->
                val request = chain.request()
                val url = request.url
                val origin = request.tag(HeaderOrigin::class.java)?.url
                val scoped = if (origin != null && url.scheme == origin.scheme && url.host == origin.host && url.port == origin.port) {
                    request.newBuilder().apply {
                        for ((name, value) in custom) header(name, value)
                        if (userAgent != null) header("User-Agent", userAgent)
                    }.build()
                } else request
                val response = chain.proceed(scoped)
                val redirect = response.header("Location")?.let(url::resolve)
                if (response.isRedirect && url.isHttps && redirect?.scheme == "http") {
                    response.close()
                    throw java.net.ProtocolException("HTTPS stream redirected to HTTP with custom headers configured")
                }
                // OkHttp builds follow-up requests from the response's request.
                response.newBuilder().request(request).build()
            }
        }
        return OkHttpDataSource.Factory(client.build()).setUserAgent(HttpIdentity.userAgent)
    }

    private data class HeaderOrigin(val url: HttpUrl)
}
