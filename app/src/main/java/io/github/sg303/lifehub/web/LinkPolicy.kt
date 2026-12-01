package io.github.sg303.lifehub.web

import io.github.sg303.lifehub.core.ServerOrigin
import java.net.URI
import java.net.URISyntaxException
import java.net.URLDecoder

/** Where a navigation from the WebView goes. */
sealed interface LinkTarget {
    /** Load inside the WebView (the configured life-hub origin only). */
    data object InApp : LinkTarget

    /** Open an `http`/`https` URL in another app (browser). */
    data class External(val url: String) : LinkTarget

    /**
     * A sanitized `intent://` link: view [url] (always `http`/`https`), optionally in
     * [packageName]; if that app is missing, open [fallbackUrl] instead.
     */
    data class AppLink(val url: String, val packageName: String?, val fallbackUrl: String?) : LinkTarget

    /** Ignore the navigation. */
    data object Blocked : LinkTarget
}

object LinkPolicy {
    private val PACKAGE_NAME = Regex("^[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+$")

    fun decide(url: String, origin: ServerOrigin): LinkTarget {
        if (origin.owns(url)) return LinkTarget.InApp
        val scheme = url.substringBefore(':', "").lowercase()
        return when (scheme) {
            "http", "https" -> if (isWebUrl(url)) LinkTarget.External(url) else LinkTarget.Blocked
            "intent" -> parseIntentUri(url) ?: LinkTarget.Blocked
            else -> LinkTarget.Blocked
        }
    }

    /**
     * Reads only the parts of an `intent://` URI we trust: the target scheme (must be
     * `http`/`https`), an optional package name and `S.browser_fallback_url`. Component,
     * selector, action and extras are ignored, so a page cannot start arbitrary activities.
     */
    fun parseIntentUri(url: String): LinkTarget.AppLink? {
        if (!url.startsWith("intent:", ignoreCase = true)) return null
        val hashIndex = url.indexOf("#Intent;")
        if (hashIndex < 0 || !url.endsWith(";end")) return null
        val data = url.substring("intent:".length, hashIndex)
        val params = url.substring(hashIndex + "#Intent;".length, url.length - ";end".length)
            .split(';')
            .mapNotNull { part ->
                val eq = part.indexOf('=')
                if (eq <= 0) null else part.substring(0, eq) to part.substring(eq + 1)
            }
            .toMap()
        val scheme = params["scheme"]?.lowercase() ?: return null
        if (scheme != "http" && scheme != "https") return null
        if (!data.startsWith("//")) return null
        val target = "$scheme:$data"
        if (!isWebUrl(target)) return null
        val packageName = params["package"]?.takeIf { PACKAGE_NAME.matches(it) }
        val fallback = params["S.browser_fallback_url"]
            ?.let { runCatching { URLDecoder.decode(it, "UTF-8") }.getOrNull() }
            ?.takeIf { isWebUrl(it) }
        return LinkTarget.AppLink(target, packageName, fallback)
    }

    /** An absolute `http`/`https` URL with a host and no user info. */
    fun isWebUrl(url: String): Boolean = try {
        val uri = URI(url)
        val scheme = uri.scheme?.lowercase()
        (scheme == "http" || scheme == "https") && !uri.host.isNullOrEmpty() && uri.rawUserInfo == null
    } catch (_: URISyntaxException) {
        false
    }
}
