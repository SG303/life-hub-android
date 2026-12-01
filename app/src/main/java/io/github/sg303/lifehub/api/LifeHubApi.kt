package io.github.sg303.lifehub.api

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
 * life-hub's CSRF check expects and never follow redirects.
 */
class LifeHubApi(private val origin: ServerOrigin) {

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

    private suspend inline fun <reified T> get(path: String): T {
        val body = request("GET", path, null)
        return try {
            ApiJson.decodeFromString<T>(body)
        } catch (e: SerializationException) {
            throw UnexpectedResponseException(e)
        } catch (e: IllegalArgumentException) {
            throw UnexpectedResponseException(e)
        }
    }

    private suspend fun request(method: String, path: String, json: String?): String = withContext(Dispatchers.IO) {
        val connection = URL(origin.value + path).openConnection() as? HttpsURLConnection
            ?: throw IOException("HTTPS only")
        try {
            connection.requestMethod = method
            connection.connectTimeout = CONNECT_TIMEOUT_MS
            connection.readTimeout = READ_TIMEOUT_MS
            connection.instanceFollowRedirects = false
            connection.useCaches = false
            connection.setRequestProperty("Accept", "application/json")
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
    }
}
