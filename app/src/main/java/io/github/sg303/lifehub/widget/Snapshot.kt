package io.github.sg303.lifehub.widget

import io.github.sg303.lifehub.api.ChatStatusDto
import io.github.sg303.lifehub.api.TaskDto
import io.github.sg303.lifehub.api.TaskSummaryDto
import io.github.sg303.lifehub.api.ThreadDto
import kotlinx.serialization.Serializable
import java.time.Instant

/**
 * What the widgets show, cached on the device. A small projection of life-hub's
 * responses: no task notes, no settled or snoozed threads.
 */
@Serializable
data class Snapshot(
    val origin: String,
    val tasks: TasksView? = null,
    val chats: List<ChatRow>? = null,
    val agent: AgentState? = null,
    val unreadCount: Int? = null,
    /** Last refresh in which at least one request succeeded (epoch ms). */
    val updatedAt: Long? = null,
    /** The last refresh reached nothing. */
    val offline: Boolean = false,
    /** life-hub requires a sign-in; nothing else is shown or kept then. */
    val signInRequired: Boolean = false,
    /** Tasks checked off in the widget whose request has not finished yet. */
    val pendingDone: Set<Long> = emptySet(),
    val schema: Int = SCHEMA,
) {
    companion object {
        const val SCHEMA = 1
    }
}

@Serializable
data class TasksView(
    /** The server's civil date (`YYYY-MM-DD`) the lists were computed for. */
    val today: String,
    val overdue: List<TaskRow>,
    val dueToday: List<TaskRow>,
    val upcoming: List<TaskRow>,
) {
    fun without(id: Long) = copy(
        overdue = overdue.filterNot { it.id == id },
        dueToday = dueToday.filterNot { it.id == id },
        upcoming = upcoming.filterNot { it.id == id },
    )
}

@Serializable
data class TaskRow(val id: Long, val title: String, val dueDate: String? = null, val byAgent: Boolean = false)

@Serializable
data class ChatRow(
    val id: Long,
    val title: String,
    val unread: Boolean,
    val pinned: Boolean,
    val byAgent: Boolean = false,
    /** Last activity (epoch ms). */
    val updatedAt: Long? = null,
)

@Serializable
enum class AgentState { READY, UNREACHABLE, NOT_CONFIGURED }

/** Per widget instance: the blocks below the status header and the background opacity in percent. */
@Serializable
data class WidgetConfig(val tasks: Boolean = true, val chats: Boolean = true, val opacity: Int = 100)

/** Result of one request during a refresh. */
sealed interface Outcome<out T> {
    data class Ok<T>(val value: T) : Outcome<T>
    data object Failed : Outcome<Nothing>
    data object SignInRequired : Outcome<Nothing>
    data object Skipped : Outcome<Nothing>
}

object Projection {
    const val UPCOMING_LIMIT = 3
    const val CHAT_LIMIT = 5

    fun tasks(summary: TaskSummaryDto): TasksView = TasksView(
        today = summary.today,
        overdue = summary.overdue.filterNot { it.done }.map(::row),
        dueToday = summary.dueToday.filterNot { it.done }.map(::row),
        upcoming = summary.upcoming.filterNot { it.done }.take(UPCOMING_LIMIT).map(::row),
    )

    /**
     * Threads with unread agent messages first, then pinned, then active; snoozed and
     * settled threads are left out. life-hub lists threads newest first, which is kept
     * within each group.
     */
    fun chats(threads: List<ThreadDto>): List<ChatRow> = threads
        .filter { it.state == "pinned" || it.state == "active" }
        .sortedBy {
            when {
                it.unread -> 0
                it.state == "pinned" -> 1
                else -> 2
            }
        }
        .take(CHAT_LIMIT)
        .map {
            ChatRow(
                id = it.id,
                title = it.title,
                unread = it.unread,
                pinned = it.state == "pinned",
                byAgent = it.startedByAgent,
                updatedAt = it.updatedAt?.let { iso -> runCatching { Instant.parse(iso).toEpochMilli() }.getOrNull() },
            )
        }

    fun agent(status: ChatStatusDto): AgentState = when {
        !status.configured -> AgentState.NOT_CONFIGURED
        status.reachable == false -> AgentState.UNREACHABLE
        else -> AgentState.READY
    }

    /**
     * Merges one refresh into the previous snapshot. Sections that failed or were skipped
     * keep their last good data. [discardTasks] drops the task result because a widget
     * mutation finished while the request was running, so it may be stale.
     */
    fun merge(
        previous: Snapshot?,
        origin: String,
        tasks: Outcome<TaskSummaryDto>,
        chats: Outcome<List<ThreadDto>>,
        status: Outcome<ChatStatusDto>,
        unread: Outcome<Int>,
        now: Long,
        discardTasks: Boolean = false,
    ): Snapshot {
        val base = previous?.takeIf { it.origin == origin && it.schema == Snapshot.SCHEMA }
            ?: Snapshot(origin = origin)
        val outcomes = listOf(tasks, chats, status, unread)
        if (signInRequired(outcomes)) return Snapshot(origin = origin, signInRequired = true)
        val anyOk = outcomes.any { it is Outcome.Ok }
        val anyFailed = outcomes.any { it is Outcome.Failed }
        return base.copy(
            tasks = if (tasks is Outcome.Ok && !discardTasks) tasks(tasks.value) else base.tasks,
            chats = if (chats is Outcome.Ok) chats(chats.value) else base.chats,
            agent = if (status is Outcome.Ok) agent(status.value) else base.agent,
            unreadCount = if (unread is Outcome.Ok) unread.value else base.unreadCount,
            updatedAt = if (anyOk) now else base.updatedAt,
            offline = anyFailed && !anyOk,
            // Stays until a request works again.
            signInRequired = base.signInRequired && !anyOk,
        )
    }

    /** Every request life-hub answered asked for a sign-in. */
    fun signInRequired(outcomes: List<Outcome<*>>): Boolean =
        outcomes.any { it is Outcome.SignInRequired } && outcomes.none { it is Outcome.Ok }

    private fun row(task: TaskDto) = TaskRow(task.id, task.title, task.dueDate, task.createdByAgent)
}
