package io.github.sg303.lifehub.api

import io.github.sg303.lifehub.auth.Access
import io.github.sg303.lifehub.auth.SessionCookie
import io.github.sg303.lifehub.core.ServerOrigin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import javax.net.ssl.HttpsURLConnection

/** life-hub answered, but not with a 2xx status. */
class HttpStatusException(val status: Int) : IOException("HTTP $status")

/** The response was not what life-hub sends (wrong server or proxy page). */
class UnexpectedResponseException(cause: Throwable? = null) : IOException("Unexpected response", cause)

/**
 * Talks to the life-hub API (`/api/v1/...`) over HTTPS only. Mutations send the `Origin` header
 * life-hub's CSRF check expects. No request follows redirects, so a key never reaches another host.
 * With [access], requests carry the key of this device, if there is one.
 */
class LifeHubApi(private val origin: ServerOrigin, private val access: Access? = null) {

    suspend fun health(): HealthDto = get<HealthDto>("/api/v1/health").also {
        if (it.status != "ok" || it.version.isBlank()) throw UnexpectedResponseException()
    }

    suspend fun cockpit(): CockpitDto = get("/api/v1/cockpit")

    suspend fun chatStatus(): ChatStatusDto = get("/api/v1/chat/status")

    suspend fun unreadCount(): Int = get<UnreadDto>("/api/v1/chat/unread").count

    suspend fun threads(): List<ThreadDto> = get<ThreadsDto>("/api/v1/chat/threads").items

    suspend fun completeTask(id: Long) {
        request("PATCH", "/api/v1/tasks/$id", """{"done":true}""")
    }

    /**
     * Requests the key of this device with the WebView's [session]. It replaces an earlier key of
     * that session and ends with it.
     */
    suspend fun createDeviceKey(session: String): String {
        val body = send(
            "POST",
            "/api/v1/auth/keys",
            """{"name":"Android-App","access":"write","device":true}""",
            "Cookie" to "${SessionCookie.NAME}=$session",
        )
        return decode<CreatedKeyDto>(body).key.takeIf(KEY_FORMAT::matches) ?: throw UnexpectedResponseException()
    }

    private suspend inline fun <reified T> get(path: String): T = decode(request("GET", path, null))

    private inline fun <reified T> decode(body: String): T =
        try {
            ApiJson.decodeFromString<T>(body)
        } catch (e: SerializationException) {
            throw UnexpectedResponseException(e)
        } catch (e: IllegalArgumentException) {
            throw UnexpectedResponseException(e)
        }

    private suspend fun request(method: String, path: String, json: String?): String =
        if (access == null) {
            send(method, path, json, null)
        } else {
            access.call(origin) { key -> send(method, path, json, key?.let { "Authorization" to "Bearer $it" }) }
        }

    private suspend fun send(
        method: String,
        path: String,
        json: String?,
        credential: Pair<String, String>?,
    ): String = withContext(Dispatchers.IO) {
        val connection = URL(origin.value + path).openConnection() as? HttpsURLConnection
            ?: throw IOException("HTTPS only")
        try {
            connection.requestMethod = method
            connection.connectTimeout = CONNECT_TIMEOUT_MS
            connection.readTimeout = READ_TIMEOUT_MS
            connection.instanceFollowRedirects = false
            connection.useCaches = false
            connection.setRequestProperty("Accept", "application/json")
            credential?.let { (header, value) -> connection.setRequestProperty(header, value) }
            if (json != null) {
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json")
                connection.setRequestProperty("Origin", origin.value)
                connection.outputStream.use { it.write(json.toByteArray()) }
            }
            val status = connection.responseCode
            if (status !in 200..299) throw HttpStatusException(status)
            val type = connection.contentType.orEmpty()
            if (status != HttpURLConnection.HTTP_NO_CONTENT && !type.startsWith("application/json")) {
                throw UnexpectedResponseException()
            }
            connection.inputStream.use { stream -> readLimited(stream) }
        } finally {
            connection.disconnect()
        }
    }

    private fun readLimited(stream: InputStream): String {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(8 * 1024)
        while (true) {
            val read = stream.read(buffer)
            if (read < 0) break
            out.write(buffer, 0, read)
            if (out.size() > MAX_BODY_BYTES) throw UnexpectedResponseException()
        }
        return out.toString(Charsets.UTF_8.name())
    }

    private companion object {
        const val CONNECT_TIMEOUT_MS = 5_000
        const val READ_TIMEOUT_MS = 10_000
        const val MAX_BODY_BYTES = 2 * 1024 * 1024
        val KEY_FORMAT = Regex("lifehub_[A-Za-z0-9_-]+")
    }
}
