package io.github.sg303.lifehub.core

import io.github.sg303.lifehub.core.ServerOrigin.ParseResult
import io.github.sg303.lifehub.core.ServerOrigin.Reason
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ServerOriginTest {
    private fun valid(input: String) = (ServerOrigin.parse(input) as ParseResult.Valid).origin.value
    private fun reason(input: String) = (ServerOrigin.parse(input) as ParseResult.Invalid).reason

    @Test
    fun `normalizes host case, default port and trailing slash`() {
        assertEquals("https://hub.example.com", valid("  HTTPS://Hub.Example.com:443/ "))
        assertEquals("https://hub.example.com:8443", valid("https://hub.example.com:8443"))
        assertEquals("https://192.0.2.10", valid("https://192.0.2.10/"))
    }

    @Test
    fun `rejects anything but a root https origin`() {
        assertEquals(Reason.EMPTY, reason("   "))
        assertEquals(Reason.NOT_HTTPS, reason("http://hub.example.com"))
        assertEquals(Reason.INVALID, reason("hub.example.com"))
        assertEquals(Reason.HAS_PATH, reason("https://hub.example.com/aufgaben"))
        assertEquals(Reason.HAS_PATH, reason("https://hub.example.com/?x=1"))
        assertEquals(Reason.INVALID, reason("https://user@hub.example.com"))
        assertEquals(Reason.INVALID, reason("https://"))
    }

    @Test
    fun `owns only the exact origin`() {
        val origin = ServerOrigin.fromStored("https://hub.example.com")!!
        assertTrue(origin.owns("https://hub.example.com/chat?neu"))
        assertTrue(origin.owns("https://HUB.example.com:443/"))
        assertFalse(origin.owns("http://hub.example.com/"))
        assertFalse(origin.owns("https://hub.example.com:8443/"))
        assertFalse(origin.owns("https://hub.example.com.evil.example/"))
        assertFalse(origin.owns("https://evil.example/@hub.example.com"))
    }

    @Test
    fun `resolves app paths on the origin only`() {
        val origin = ServerOrigin.fromStored("https://hub.example.com")!!
        assertEquals("https://hub.example.com/aufgaben?neu", origin.resolve("/aufgaben?neu"))
        assertNull(origin.resolve("//evil.example/x"))
        assertNull(origin.resolve("https://evil.example"))
    }
}
