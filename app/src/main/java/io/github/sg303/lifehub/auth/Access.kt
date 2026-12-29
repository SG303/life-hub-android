package io.github.sg303.lifehub.auth

import io.github.sg303.lifehub.api.HttpStatusException
import io.github.sg303.lifehub.core.ServerOrigin
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import java.io.IOException
import java.security.MessageDigest

/** life-hub requires a sign-in, and this device has neither a valid key nor a valid session. */
class SignInRequiredException : IOException("Sign-in required")

/** The life-hub session of the WebView, as far as the app can see it. */
sealed interface WebSession {
    /** Signed in at some point; only the server knows whether the session is still valid. */
    class Present(val token: String) : WebSession

    data object None : WebSession

    /** The cookies could not be read, e.g. while the system updates the WebView. */
    data object Unknown : WebSession
}

/** The key of this device. It belongs to one server and to the session it was created with. */
@Serializable
class DeviceKey(val origin: String, val session: String, val key: String)

interface KeyStorage {
    /** Null when there is no key or it cannot be decrypted. */
    suspend fun read(): DeviceKey?
    suspend fun write(key: DeviceKey?)
}

/**
 * Decides which key a request to life-hub carries. After the user signed in on life-hub's own page,
 * the app gets one key with that session and from then on sends only the key. Without a session it
 * sends nothing, which is all a life-hub that is still open (or older) needs.
 */
class Access(
    private val storage: KeyStorage,
    private val session: suspend (ServerOrigin) -> WebSession,
    private val createKey: suspend (ServerOrigin, session: String) -> String,
) {
    /** [undecided]: whether a sign-in would help is unknown, because no key could be requested. */
    private class Grant(val key: String?, val undecided: Boolean = false)

    // One at a time: life-hub replaces the previous key of a session with every new one.
    private val lock = Mutex()
    private var loaded = false
    private var current: DeviceKey? = null

    /** The last session life-hub did not accept; asking again cannot succeed. */
    private var rejectedSession: String? = null

    /** The last session no key could be requested for; [prepare] tries again. */
    private var postponedSession: String? = null

    /**
     * Gets a key if there is a new session and drops the key of one that is gone. Called once
     * before a refresh, so a failing life-hub is asked for a key only once each time.
     */
    suspend fun prepare(origin: ServerOrigin) {
        lock.withLock {
            postponedSession = null
            grant(origin)
        }
    }

    /** Runs [request] with the key for [origin]; after a 401 again with a new key or without one. */
    suspend fun <T> call(origin: ServerOrigin, request: suspend (key: String?) -> T): T {
        var grant = lock.withLock { grant(origin) }
        var renewed = false
        while (true) {
            try {
                return request(grant.key)
            } catch (e: HttpStatusException) {
                if (e.status != UNAUTHORIZED) throw e
                val rejected = grant.key ?: throw if (grant.undecided) e else SignInRequiredException()
                grant = lock.withLock {
                    if (current?.key == rejected) store(null)
                    if (renewed) Grant(null) else grant(origin)
                }
                renewed = true
            }
        }
    }

    /** Drops the key, e.g. when the server address changes. */
    suspend fun forget() = lock.withLock { store(null) }

    private suspend fun grant(origin: ServerOrigin): Grant {
        if (!loaded) {
            current = storage.read()
            loaded = true
        }
        val known = current
        if (known != null && known.origin != origin.value) store(null)
        val token = when (val found = session(origin)) {
            WebSession.Unknown -> return Grant(current?.key, undecided = true)
            WebSession.None -> {
                // Signed out in the app.
                if (current != null) store(null)
                return Grant(null)
            }
            is WebSession.Present -> found.token
        }
        val fingerprint = fingerprint(token)
        current?.takeIf { it.session == fingerprint }?.let { return Grant(it.key) }
        if (token == rejectedSession) return Grant(null)
        if (token == postponedSession) return Grant(null, undecided = true)
        return try {
            val key = createKey(origin, token)
            store(DeviceKey(origin.value, fingerprint, key))
            Grant(key)
        } catch (e: HttpStatusException) {
            if (e.status != UNAUTHORIZED) return postpone(token)
            rejectedSession = token
            if (current != null) store(null)
            Grant(null)
        } catch (_: IOException) {
            postpone(token)
        }
    }

    private fun postpone(token: String): Grant {
        postponedSession = token
        return Grant(null, undecided = true)
    }

    private suspend fun store(key: DeviceKey?) {
        // In memory first: a key that cannot be saved must not be replaced by every request.
        current = key
        loaded = true
        storage.write(key)
    }

    private fun fingerprint(token: String): String =
        MessageDigest.getInstance("SHA-256").digest(token.toByteArray()).joinToString("") { "%02x".format(it) }

    private companion object {
        const val UNAUTHORIZED = 401
    }
}
