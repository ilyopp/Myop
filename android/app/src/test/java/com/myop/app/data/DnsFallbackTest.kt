package com.myop.app.data

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.net.InetAddress

class DnsFallbackTest {
    @Test
    fun resolvesBlockedHostThroughDoh() = runBlocking {
        assumeTrue(runCatching { InetAddress.getByName("cloudflare-dns.com") }.isSuccess)
        val field = LinkResolver::class.java.getDeclaredField("dns").apply { isAccessible = true }
        val dns = field.get(LinkResolver) as okhttp3.Dns
        val addresses = dns.lookup("open.spotify.com")
        assertTrue(addresses.toString(), addresses.none { it.isAnyLocalAddress || it.isLoopbackAddress })
    }
}
