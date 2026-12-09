package de.todonc.ui.screen

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ServerAddressTest {
    @Test
    fun `adds https when scheme is missing`() {
        val url = parseServerAddress("cloud.example.com")
        assertEquals("https", url?.scheme)
        assertEquals("cloud.example.com", url?.host)
    }

    @Test
    fun `accepts https with and without trailing slash`() {
        assertEquals("cloud.example.com", parseServerAddress("https://cloud.example.com/")?.host)
        assertEquals("cloud.example.com", parseServerAddress("  https://cloud.example.com  ")?.host)
    }

    @Test
    fun `keeps nextcloud subdirectory`() {
        val url = parseServerAddress("https://cloud.example.com/nextcloud/")
        assertEquals("/nextcloud/", url?.encodedPath)
    }

    @Test
    fun `rejects empty and invalid values`() {
        assertNull(parseServerAddress(""))
        assertNull(parseServerAddress("   "))
        assertNull(parseServerAddress("ftp://cloud.example.com"))
        assertNull(parseServerAddress("https://"))
        assertNull(parseServerAddress("https://cloud.example.com/?x=1"))
    }

    @Test
    fun `rejects plain http except loopback`() {
        assertNull(parseServerAddress("http://cloud.example.com"))
        val local = parseServerAddress("http://localhost:8080")
        assertEquals("localhost", local?.host)
        assertEquals(8080, local?.port)
        assertTrue(local?.isHttps == false)
    }
}
