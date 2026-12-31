package io.github.sg303.lifehub.notify

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import io.github.sg303.lifehub.R
import io.github.sg303.lifehub.api.TaskSummaryDto
import io.github.sg303.lifehub.api.ThreadDto
import io.github.sg303.lifehub.core.Settings
import io.github.sg303.lifehub.core.texts
import io.github.sg303.lifehub.sync.Sync
import io.github.sg303.lifehub.web.DeepLink
import java.time.Instant

/**
 * Agent-chat and due-task notifications. Users switch each kind on or off in Android's
 * notification settings (one channel per kind); the app has no switches of its own.
 */
object Notifier {
    const val CHATS = "agent_chats"
    const val TASKS = "due_tasks"
    const val SIGN_IN = "sign_in"

    private const val CHAT_TAG = "chat"
    private const val CHAT_GROUP = "agent_chats"
    private const val CHAT_SUMMARY_ID = 1
    private const val TASKS_ID = 2
    private const val SIGN_IN_ID = 3
    private const val ACCENT = 0xFF56652A.toInt()

    /** Also renames existing channels after a language change; the user's choices stay with the IDs. */
    fun createChannels(context: Context) {
        NotificationManagerCompat.from(context).createNotificationChannelsCompat(
            listOf(
                NotificationChannelCompat.Builder(CHATS, NotificationManagerCompat.IMPORTANCE_DEFAULT)
                    .setName(context.getString(R.string.channel_chats))
                    .setDescription(context.getString(R.string.channel_chats_description))
                    .build(),
                NotificationChannelCompat.Builder(TASKS, NotificationManagerCompat.IMPORTANCE_DEFAULT)
                    .setName(context.getString(R.string.channel_tasks))
                    .setDescription(context.getString(R.string.channel_tasks_description))
                    .build(),
                NotificationChannelCompat.Builder(SIGN_IN, NotificationManagerCompat.IMPORTANCE_DEFAULT)
                    .setName(context.getString(R.string.channel_sign_in))
                    .setDescription(context.getString(R.string.channel_sign_in_description))
                    .build(),
            ),
        )
    }

    /** The app may notify and the user has not switched this kind off. */
    fun enabled(context: Context, channel: String): Boolean {
        val manager = NotificationManagerCompat.from(context)
        if (!manager.areNotificationsEnabled()) return false
        val found = manager.getNotificationChannelCompat(channel) ?: return false
        return found.importance != NotificationManagerCompat.IMPORTANCE_NONE
    }

    fun anyEnabled(context: Context): Boolean = enabled(context, CHATS) || enabled(context, TASKS)

    suspend fun showChats(context: Context, threads: List<ThreadDto>) {
        val settings = Settings(context)
        val plan = ChatAlerts.plan(threads, settings.notifiedChats())
        if (!plan.changed) return
        val manager = NotificationManagerCompat.from(context)
        plan.cancel.forEach { manager.cancel(CHAT_TAG, it.toInt()) }
        plan.post.forEach { thread ->
            post(context, CHAT_TAG, thread.id.toInt(), chat(context, thread))
        }
        if (plan.unread.size >= 2) {
            post(context, null, CHAT_SUMMARY_ID, chatSummary(context, plan.unread))
        } else {
            manager.cancel(CHAT_SUMMARY_ID)
        }
        settings.setNotifiedChats(plan.notified)
    }

    fun showTasks(context: Context, summary: TaskSummaryDto) {
        val digest = TaskDigest.of(summary, context.texts())
        if (digest == null) {
            NotificationManagerCompat.from(context).cancel(TASKS_ID)
            return
        }
        val builder = base(context, TASKS)
            .setContentTitle(digest.title)
            .setContentText(digest.text)
            .setContentIntent(open(context, "/", TASKS_ID))
        if (digest.lines.isNotEmpty()) {
            val style = NotificationCompat.InboxStyle()
            digest.lines.forEach(style::addLine)
            if (digest.more > 0) style.setSummaryText(context.texts().quantity(R.plurals.more_count, digest.more))
            builder.setStyle(style)
        }
        digest.singleTaskId?.let { id ->
            val done = Intent(context, CompleteTaskReceiver::class.java).putExtra(CompleteTaskReceiver.TASK_ID, id)
            val pending = PendingIntent.getBroadcast(
                context,
                TASKS_ID,
                done,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            builder.addAction(0, context.getString(R.string.done), pending)
        }
        post(context, null, TASKS_ID, builder.build())
    }

    fun showSignIn(context: Context) = post(
        context,
        null,
        SIGN_IN_ID,
        base(context, SIGN_IN)
            .setContentTitle(context.getString(R.string.sign_in_again))
            .setContentText(context.getString(R.string.sign_in_notification_text))
            .setContentIntent(open(context, DeepLink.SIGN_IN, SIGN_IN_ID))
            .build(),
    )

    fun cancelSignIn(context: Context) = NotificationManagerCompat.from(context).cancel(SIGN_IN_ID)

    fun cancelTasks(context: Context) = NotificationManagerCompat.from(context).cancel(TASKS_ID)

    private fun chat(context: Context, thread: ThreadDto) = base(context, CHATS)
        .setContentTitle(thread.title)
        .setContentText(context.getString(R.string.new_message))
        .setContentIntent(open(context, "/chat?thread=${thread.id}", thread.id.toInt()))
        .setGroup(CHAT_GROUP)
        .apply { epochMillis(thread.updatedAt)?.let(::setWhen) }
        .build()

    private fun chatSummary(context: Context, unread: List<ThreadDto>) = base(context, CHATS)
        .setContentTitle(context.texts().quantity(R.plurals.new_messages_count, unread.size))
        .setContentText(unread.joinToString(", ") { it.title })
        .setStyle(NotificationCompat.InboxStyle().also { style -> unread.forEach { style.addLine(it.title) } })
        .setContentIntent(open(context, "/chat", CHAT_SUMMARY_ID))
        .setGroup(CHAT_GROUP)
        .setGroupSummary(true)
        .setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_CHILDREN)
        .build()

    private fun base(context: Context, channel: String) = NotificationCompat.Builder(context, channel)
        .setSmallIcon(R.drawable.ic_notification)
        .setColor(ACCENT)
        .setAutoCancel(true)

    private fun open(context: Context, path: String, requestCode: Int): PendingIntent = PendingIntent.getActivity(
        context,
        requestCode,
        DeepLink.intent(context, path),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    // Callers only get here after enabled(); a permission revoked in between makes notify() a no-op.
    @SuppressLint("MissingPermission")
    private fun post(context: Context, tag: String?, id: Int, notification: android.app.Notification) {
        val manager = NotificationManagerCompat.from(context)
        if (!manager.areNotificationsEnabled()) return
        try {
            manager.notify(tag, id, notification)
        } catch (_: SecurityException) {
            // Permission revoked while posting.
        }
    }

    private fun epochMillis(iso: String?): Long? = iso?.let { runCatching { Instant.parse(it).toEpochMilli() }.getOrNull() }
}

/** "Done" on the due-task notification: checks the task off like the widget does. */
class CompleteTaskReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getLongExtra(TASK_ID, -1)
        if (id >= 0) Sync.enqueueCompleteTask(context, id)
        Notifier.cancelTasks(context)
    }

    companion object {
        const val TASK_ID = "taskId"
    }
}
