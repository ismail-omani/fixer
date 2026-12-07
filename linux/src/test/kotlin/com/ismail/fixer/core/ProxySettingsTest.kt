package com.ismail.fixer.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ProxySettingsTest {
    @Test
    fun parsesSocks5WithCredentials() {
        val proxy = ProxySettings.parse("socks5://user:p%40ss@127.0.0.1:1080")
        assertEquals(ProxyMode.SOCKS5, proxy.mode)
        assertEquals("127.0.0.1", proxy.host)
        assertEquals(1080, proxy.port)
        assertEquals("user", proxy.username)
        assertEquals("p@ss", proxy.password)
        assertTrue(proxy.enabled)
        assertEquals("socks5://127.0.0.1:1080", proxy.displayAddress())
    }

    @Test
    fun parsesHostPortUsingModeHint() {
        val proxy = ProxySettings.parse("localhost:1080", ProxyMode.SOCKS5)
        assertEquals(ProxyMode.SOCKS5, proxy.mode)
        assertEquals("localhost", proxy.host)
        assertEquals(1080, proxy.port)
    }

    @Test
    fun parsesIpv6() {
        val proxy = ProxySettings.parse("http://[::1]:3128")
        assertEquals(ProxyMode.HTTP, proxy.mode)
        assertEquals("::1", proxy.host)
        assertEquals("http://[::1]:3128", proxy.displayAddress())
    }

    @Test
    fun directModeDoesNotRequireAddress() {
        assertFalse(ProxySettings().enabled)
        assertEquals(java.net.Proxy.NO_PROXY, ProxySettings().javaProxy())
    }

    @Test
    fun rejectsInvalidInput() {
        assertThrows(IllegalArgumentException::class.java) { ProxySettings.parse("") }
        assertThrows(IllegalArgumentException::class.java) { ProxySettings.parse("socks5://localhost") }
        assertThrows(IllegalArgumentException::class.java) { ProxySettings.parse("ftp://localhost:21") }
        assertThrows(IllegalArgumentException::class.java) { ProxySettings.parse("http://localhost:80/path") }
        assertThrows(IllegalArgumentException::class.java) { ProxySettings.parse("http://localhost:99999") }
    }

    @Test
    fun secretsAreExcludedFromPersistedCopy() {
        val proxy = ProxySettings.parse("socks5://user:secret@localhost:1080")
        assertEquals("", proxy.withoutSecret().password)
        assertEquals("user", proxy.withoutSecret().username)
    }
}
