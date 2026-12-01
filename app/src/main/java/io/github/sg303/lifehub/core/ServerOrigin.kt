package io.github.sg303.lifehub.core

import java.net.IDN
import java.net.URI
import java.net.URISyntaxException

/**
 * The normalized root origin of the life-hub server, e.g. `https://hub.example.com`
 * or `https://hub.example.com:8443`: lowercase host, no path, port only if not 443.
 * It is also the value life-hub expects in the `Origin` header of mutating requests.
 */
@JvmInline
value class ServerOrigin private constructor(val value: String) {

    /** Whether [url] belongs to exactly this origin. */
    fun owns(url: String): Boolean = parseOrigin(url) == value

    /** Builds an absolute URL on this origin for an app path such as `/chat?neu`. */
    fun resolve(pathAndQuery: String): String? {
        if (!pathAndQuery.startsWith("/") || pathAndQuery.startsWith("//")) return null
        val url = value + pathAndQuery
        return if (owns(url)) url else null
    }

    override fun toString(): String = value

    sealed interface ParseResult {
        data class Valid(val origin: ServerOrigin) : ParseResult
        data class Invalid(val reason: Reason) : ParseResult
    }

    enum class Reason { EMPTY, NOT_HTTPS, HAS_PATH, INVALID }

    companion object {
        /** Validates user input: only `https://<host>[:port]`, optionally with a trailing slash. */
        fun parse(input: String): ParseResult {
            val text = input.trim()
            if (text.isEmpty()) return ParseResult.Invalid(Reason.EMPTY)
            val uri = try {
                URI(text)
            } catch (_: URISyntaxException) {
                return ParseResult.Invalid(Reason.INVALID)
            }
            if (!uri.scheme.equals("https", ignoreCase = true)) {
                return ParseResult.Invalid(if (uri.scheme == null) Reason.INVALID else Reason.NOT_HTTPS)
            }
            if (uri.rawUserInfo != null) return ParseResult.Invalid(Reason.INVALID)
            val path = uri.rawPath.orEmpty()
            if ((path.isNotEmpty() && path != "/") || uri.rawQuery != null || uri.rawFragment != null) {
                return ParseResult.Invalid(Reason.HAS_PATH)
            }
            val origin = originOf(uri) ?: return ParseResult.Invalid(Reason.INVALID)
            return ParseResult.Valid(ServerOrigin(origin))
        }

        /** Restores a value that was stored after [parse]. */
        fun fromStored(value: String?): ServerOrigin? =
            value?.let { (parse(it) as? ParseResult.Valid)?.origin }

        private fun parseOrigin(url: String): String? = try {
            val uri = URI(url)
            if (uri.scheme.equals("https", ignoreCase = true) && uri.rawUserInfo == null) originOf(uri) else null
        } catch (_: URISyntaxException) {
            null
        }

        private fun originOf(uri: URI): String? {
            val rawHost = uri.host ?: return null
            val host = try {
                IDN.toASCII(rawHost).lowercase()
            } catch (_: IllegalArgumentException) {
                return null
            }
            if (host.isEmpty()) return null
            val port = uri.port
            if (port == 0 || port > 65535) return null
            return if (port == -1 || port == 443) "https://$host" else "https://$host:$port"
        }
    }
}
