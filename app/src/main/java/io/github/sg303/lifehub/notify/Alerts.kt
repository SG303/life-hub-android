package io.github.sg303.lifehub.notify

import io.github.sg303.lifehub.R
import io.github.sg303.lifehub.api.TaskSummaryDto
import io.github.sg303.lifehub.api.ThreadDto
import io.github.sg303.lifehub.core.Texts
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime

/** Which agent-chat notifications to post or remove after a refresh. */
data class ChatPlan(
    /** Unread threads that are new or have a new message since they were last notified. */
    val post: List<ThreadDto>,
    /** Notified threads that are no longer unread (opened, settled, deleted). */
    val cancel: Set<Long>,
    /** All unread threads, for the group summary. */
    val unread: List<ThreadDto>,
    /** What to remember: thread id to the `updatedAt` it was notified for. */
    val notified: Map<Long, String>,
) {
    val changed: Boolean get() = post.isNotEmpty() || cancel.isNotEmpty()
}

object ChatAlerts {
    /** life-hub sets `unread` only when the agent posted a message the user has not seen. */
    fun plan(threads: List<ThreadDto>, notified: Map<Long, String>): ChatPlan {
        val unread = threads.filter { it.unread }
        val current = unread.associate { it.id to it.updatedAt.orEmpty() }
        return ChatPlan(
            post = unread.filter { notified[it.id] != current[it.id] },
            cancel = notified.keys - current.keys,
            unread = unread,
            notified = current,
        )
    }
}

/** The morning notification about overdue and due-today tasks. */
data class TaskDigest(
    val title: String,
    val text: String,
    /** Expanded view, at most [MAX_LINES]; empty for a single task. */
    val lines: List<String>,
    /** Tasks not listed in [lines]. */
    val more: Int,
    /** Set when exactly one task is due: the notification offers to mark it done. */
    val singleTaskId: Long?,
) {
    companion object {
        const val MAX_LINES = 5
        val TIME: LocalTime = LocalTime.of(8, 0)

        /** Null when nothing is overdue or due today. */
        fun of(summary: TaskSummaryDto, texts: Texts): TaskDigest? {
            val overdue = summary.overdue
            val today = summary.dueToday
            val all = overdue + today
            if (all.isEmpty()) return null
            if (all.size == 1) {
                val task = all.single()
                return TaskDigest(
                    title = texts.text(if (overdue.isNotEmpty()) R.string.overdue else R.string.due_today),
                    text = task.title,
                    lines = emptyList(),
                    more = 0,
                    singleTaskId = task.id,
                )
            }
            val title = listOfNotNull(
                overdue.size.takeIf { it > 0 }?.let { texts.quantity(R.plurals.overdue_count, it) },
                today.size.takeIf { it > 0 }?.let { texts.quantity(R.plurals.due_today_count, it) },
            ).joinToString(", ")
            val lines = overdue.map { texts.text(R.string.overdue_line, it.title) } + today.map { it.title }
            return TaskDigest(
                title = title,
                text = all.joinToString(", ") { it.title },
                lines = lines.take(MAX_LINES),
                more = (lines.size - MAX_LINES).coerceAtLeast(0),
                singleTaskId = null,
            )
        }

        /** True from 08:00 on, once per day; a missed morning is caught up later the same day. */
        fun isDue(now: ZonedDateTime, lastNotifiedOn: LocalDate?): Boolean =
            !now.toLocalTime().isBefore(TIME) && lastNotifiedOn != now.toLocalDate()

        /** Time until the next 08:00 after [now] (in the device's time zone, DST-aware). */
        fun delayUntilNext(now: ZonedDateTime): Duration {
            val todayAt = now.with(TIME)
            val next = if (now.isBefore(todayAt)) todayAt else now.plusDays(1).with(TIME)
            return Duration.between(now, next)
        }
    }
}
