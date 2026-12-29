package io.github.sg303.lifehub.api

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Only the fields the app uses; everything else in life-hub's responses is ignored. */
val ApiJson = Json {
    ignoreUnknownKeys = true
    coerceInputValues = true
    explicitNulls = false
}

@Serializable
data class HealthDto(val status: String = "", val version: String = "")

@Serializable
class CreatedKeyDto(val key: String = "")

@Serializable
data class CockpitDto(val tasks: TaskSummaryDto? = null)

@Serializable
data class TaskSummaryDto(
    val today: String,
    val overdue: List<TaskDto> = emptyList(),
    val dueToday: List<TaskDto> = emptyList(),
    val upcoming: List<TaskDto> = emptyList(),
    val openCount: Int = 0,
)

@Serializable
data class TaskDto(
    val id: Long,
    val title: String,
    val dueDate: String? = null,
    val done: Boolean = false,
    val createdByAgent: Boolean = false,
)

@Serializable
data class ChatStatusDto(val configured: Boolean = false, val reachable: Boolean? = null)

@Serializable
data class UnreadDto(val count: Int = 0)

@Serializable
data class ThreadsDto(val items: List<ThreadDto> = emptyList())

@Serializable
data class ThreadDto(
    val id: Long,
    val title: String,
    val state: String = "active",
    val unread: Boolean = false,
    val startedByAgent: Boolean = false,
    /** Last activity, ISO 8601 (`2026-12-01T07:30:00.000Z`). */
    val updatedAt: String? = null,
)
