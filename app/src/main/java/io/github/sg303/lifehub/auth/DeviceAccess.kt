package io.github.sg303.lifehub.auth

import android.content.Context
import android.webkit.CookieManager
import io.github.sg303.lifehub.api.LifeHubApi
import io.github.sg303.lifehub.core.ServerOrigin

/** The one [Access] of this process: WebView cookie, encrypted storage and life-hub. */
object DeviceAccess {
    @Volatile
    private var instance: Access? = null

    fun get(context: Context): Access = instance ?: synchronized(this) {
        instance ?: Access(
            storage = EncryptedKeyStorage(context.applicationContext),
            session = ::webSession,
            createKey = { origin, session -> LifeHubApi(origin).createDeviceKey(session) },
        ).also { instance = it }
    }

    /** Reads life-hub's session cookie; `CookieManager` also returns HttpOnly cookies. */
    fun webSession(origin: ServerOrigin): WebSession {
        val cookies = try {
            CookieManager.getInstance().getCookie(origin.value + "/")
        } catch (_: RuntimeException) {
            return WebSession.Unknown
        }
        return SessionCookie.find(cookies)?.let(WebSession::Present) ?: WebSession.None
    }

    /** Saves the cookies now; Android may end the app before the WebView does it by itself. */
    fun saveSession() {
        try {
            CookieManager.getInstance().flush()
        } catch (_: RuntimeException) {
            // No WebView at the moment, so nothing to save.
        }
    }
}

object SessionCookie {
    const val NAME = "life_hub_session"

    /** The session token in a `Cookie` header value. */
    fun find(cookies: String?): String? = cookies.orEmpty().split(';')
        .map { it.trim() }
        .firstOrNull { it.startsWith("$NAME=") }
        ?.substringAfter('=')
        ?.takeIf { it.isNotEmpty() }
}
