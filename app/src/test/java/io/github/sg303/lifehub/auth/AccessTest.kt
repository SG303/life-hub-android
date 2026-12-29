package io.github.sg303.lifehub.auth

import io.github.sg303.lifehub.api.HttpStatusException
import io.github.sg303.lifehub.core.ServerOrigin
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class AccessTest {
    private val origin = ServerOrigin.fromStored("https://hub.example.com")!!
    private val other = ServerOrigin.fromStored("https://other.example.com")!!

    private class MemoryStorage(var key: DeviceKey? = null) : KeyStorage {
        override suspend fun read() = key
        override suspend fun write(key: DeviceKey?) {
            this.key = key
        }
    }

    /** life-hub as the app sees it: sessions, one key per session, and whether a sign-in is required. */
    private class Hub {
        var required = false
        val sessions = mutableSetOf<String>()
        val keys = mutableMapOf<String, String>()
        var created = 0
        var createError: IOException? = null
        val seen = mutableListOf<String?>()

        suspend fun create(session: String): String {
            yield()
            createError?.let { throw it }
            if (session !in sessions) throw HttpStatusException(401)
            return "lifehub_${++created}".also { keys[session] = it }
        }

        suspend fun request(key: String?): String {
            seen += key
            yield()
            if (key == null && required) throw HttpStatusException(401)
            if (key != null && key !in keys.values) throw HttpStatusException(401)
            return "ok"
        }

        fun revoke(session: String) {
            sessions -= session
            keys -= session
        }
    }

    private val hub = Hub()
    private val storage = MemoryStorage()
    private var cookie: WebSession = WebSession.None
    private val createdFor = mutableListOf<ServerOrigin>()

    private fun access() = Access(storage, { cookie }, { server, session ->
        createdFor += server
        hub.create(session)
    })

    private fun signIn(session: String) {
        hub.sessions += session
        cookie = WebSession.Present(session)
    }

    private fun Access.get(server: ServerOrigin = origin) = runBlocking { call(server, hub::request) }

    @Test
    fun `without a session nothing is requested and nothing is sent`() {
        assertEquals("ok", access().get())
        assertEquals(listOf<String?>(null), hub.seen)
        assertTrue(createdFor.isEmpty())
    }

    @Test
    fun `after signing in one key is created, kept and used after a restart`() {
        signIn("a")
        val access = access()
        runBlocking { access.prepare(origin) }
        access.get()
        access().get()
        assertEquals(1, hub.created)
        assertEquals(listOf<String?>("lifehub_1", "lifehub_1"), hub.seen)
    }

    @Test
    fun `simultaneous requests share one key, also when it is renewed`() = runBlocking {
        signIn("a")
        val access = access()
        List(4) { async { access.call(origin, hub::request) } }.awaitAll()
        assertEquals(1, hub.created)
        hub.keys.clear()
        List(4) { async { access.call(origin, hub::request) } }.awaitAll()
        assertEquals(2, hub.created)
        assertEquals("lifehub_2", storage.key?.key)
    }

    @Test
    fun `a revoked key is dropped and an open life-hub is used without one`() {
        signIn("a")
        val access = access()
        access.get()
        hub.revoke("a")
        hub.seen.clear()
        assertEquals("ok", access.get())
        assertEquals(listOf("lifehub_1", null), hub.seen)
        assertNull(storage.key)
        // The rejected session is not tried again.
        access.get()
        assertEquals(2, createdFor.size)
    }

    @Test
    fun `a revoked key asks for a sign-in once life-hub requires it, and a new sign-in helps`() {
        hub.required = true
        signIn("a")
        val access = access()
        access.get()
        hub.revoke("a")
        assertThrows(SignInRequiredException::class.java) { access.get() }
        assertNull(storage.key)
        signIn("b")
        assertEquals("ok", access.get())
        assertEquals("lifehub_2", storage.key?.key)
    }

    @Test
    fun `never signed in asks for a sign-in only when life-hub requires it`() {
        hub.required = true
        assertThrows(SignInRequiredException::class.java) { access().get() }
    }

    @Test
    fun `network and server errors keep the key`() {
        signIn("a")
        val access = access()
        access.get()
        for (error in listOf(IOException("offline"), HttpStatusException(500), HttpStatusException(502), HttpStatusException(403))) {
            val thrown = assertThrows(IOException::class.java) { runBlocking { access.call(origin) { throw error } } }
            assertEquals(error, thrown)
        }
        assertEquals("lifehub_1", storage.key?.key)
        assertEquals(1, hub.created)
    }

    @Test
    fun `when no key can be created an open life-hub is used without one`() {
        signIn("a")
        // An older life-hub does not know the route.
        for (error in listOf(HttpStatusException(404), HttpStatusException(500), IOException("offline"))) {
            hub.createError = error
            assertEquals("ok", access().get())
        }
        assertTrue(hub.seen.all { it == null })
    }

    @Test
    fun `a failed key request is an error, not a reason to ask for a sign-in`() {
        hub.required = true
        signIn("a")
        hub.createError = IOException("offline")
        val access = access()
        val thrown = assertThrows(HttpStatusException::class.java) { access.get() }
        assertEquals(401, thrown.status)
        // One attempt per refresh, not one per request.
        assertThrows(HttpStatusException::class.java) { access.get() }
        assertEquals(1, createdFor.size)
        hub.createError = null
        runBlocking { access.prepare(origin) }
        assertEquals("ok", access.get())
    }

    @Test
    fun `signing out drops the key and a new session gets its own`() {
        signIn("a")
        val access = access()
        access.get()
        cookie = WebSession.None
        runBlocking { access.prepare(origin) }
        assertNull(storage.key)
        signIn("b")
        runBlocking { access.prepare(origin) }
        assertEquals("lifehub_2", storage.key?.key)
    }

    @Test
    fun `unreadable cookies keep the key`() {
        signIn("a")
        val access = access()
        access.get()
        cookie = WebSession.Unknown
        access.get()
        assertEquals(listOf<String?>("lifehub_1", "lifehub_1"), hub.seen)
        assertNotNull(storage.key)
    }

    @Test
    fun `the key never goes to another server`() {
        signIn("a")
        val access = access()
        access.get()
        cookie = WebSession.None
        hub.seen.clear()
        access.get(other)
        assertEquals(listOf<String?>(null), hub.seen)
        assertNull(storage.key)
        // Also when only the stored key is left, e.g. after a restart.
        storage.key = DeviceKey(origin.value, "a", "lifehub_1")
        cookie = WebSession.Unknown
        access().get(other)
        assertEquals(listOf<String?>(null, null), hub.seen)
    }

    @Test
    fun `a key that cannot be saved is not requested again and again`() {
        signIn("a")
        val broken = object : KeyStorage {
            override suspend fun read(): DeviceKey? = null
            override suspend fun write(key: DeviceKey?) = Unit
        }
        val access = Access(broken, { cookie }, { _, session -> hub.create(session) })
        repeat(3) { access.get() }
        assertEquals(1, hub.created)
    }

    @Test
    fun `finds the session cookie among others`() {
        assertEquals("abc", SessionCookie.find("session=x; life_hub_session=abc; other=y"))
        assertNull(SessionCookie.find("not_life_hub_session=abc; life_hub_session="))
        assertNull(SessionCookie.find(null))
    }
}
