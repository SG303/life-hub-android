package io.github.sg303.lifehub.sync

import android.content.Context
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.updateAll
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import io.github.sg303.lifehub.api.ChatStatusDto
import io.github.sg303.lifehub.api.LifeHubApi
import io.github.sg303.lifehub.api.TaskSummaryDto
import io.github.sg303.lifehub.api.ThreadDto
import io.github.sg303.lifehub.auth.DeviceAccess
import io.github.sg303.lifehub.auth.SignInRequiredException
import io.github.sg303.lifehub.core.Settings
import io.github.sg303.lifehub.core.WidgetCache
import io.github.sg303.lifehub.notify.Notifier
import io.github.sg303.lifehub.notify.TaskDigest
import io.github.sg303.lifehub.widget.HeuteWidget
import io.github.sg303.lifehub.widget.Outcome
import io.github.sg303.lifehub.widget.Projection
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit

/** Keeps the widget snapshot and the notifications in sync with life-hub. */
object Sync {
    private const val PERIODIC = "refresh-periodic"
    private const val NOW = "refresh-now"
    private const val MORNING = "refresh-morning"

    // Refreshes run one at a time; overlapping requests are coalesced by WorkManager.
    private val refreshLock = Mutex()

    suspend fun refresh(context: Context) = refreshLock.withLock {
        val app = context.applicationContext
        val settings = Settings(app)
        val origin = settings.origin() ?: return@withLock
        val access = DeviceAccess.get(app)
        // Also without anything to refresh: after signing in, the app gets its key right away.
        access.prepare(origin)
        val configs = settings.widgetConfigs(widgetIds(app)).values
        val widgets = configs.isNotEmpty()
        val notifyChats = Notifier.enabled(app, Notifier.CHATS)
        val today = ZonedDateTime.now()
        val notifyTasks = Notifier.enabled(app, Notifier.TASKS) && TaskDigest.isDue(today, settings.tasksNotifiedOn())
        if (!widgets && !notifyChats && !notifyTasks) return@withLock
        val api = LifeHubApi(origin, access)
        val startedAt = System.currentTimeMillis()

        val (tasks, chats, status, unread) = coroutineScope {
            val tasks = async { attempt(configs.any { it.tasks } || notifyTasks) { requireNotNull(api.cockpit().tasks) } }
            val chats = async { attempt(configs.any { it.chats } || notifyChats) { api.threads() } }
            val status = async { attempt(widgets) { api.chatStatus() } }
            val unread = async { attempt(widgets) { api.unreadCount() } }
            Results(tasks.await(), chats.await(), status.await(), unread.await())
        }
        if (notifyChats && chats is Outcome.Ok) Notifier.showChats(app, chats.value)
        if (notifyTasks && tasks is Outcome.Ok) {
            Notifier.showTasks(app, tasks.value)
            settings.setTasksNotifiedOn(today.toLocalDate())
        }
        if (settings.origin() == origin) notifySignIn(app, listOf(tasks, chats, status, unread))
        if (!widgets) return@withLock
        // A widget mutation that finished meanwhile makes this task list stale.
        val discardTasks = settings.lastMutationAt() > startedAt
        val now = System.currentTimeMillis()
        WidgetCache(app).update { previous ->
            Projection.merge(previous, origin.value, tasks, chats, status, unread, now, discardTasks)
        }
        HeuteWidget().updateAll(app)
    }

    /** One notification when life-hub starts to require a sign-in; it goes away once requests work again. */
    private suspend fun notifySignIn(context: Context, outcomes: List<Outcome<*>>) {
        val cache = WidgetCache(context)
        val notified = cache.signInNotified()
        if (Projection.signInRequired(outcomes)) {
            if (notified || !Notifier.enabled(context, Notifier.SIGN_IN)) return
            Notifier.showSignIn(context)
            cache.setSignInNotified(true)
        } else if (notified && outcomes.any { it is Outcome.Ok }) {
            Notifier.cancelSignIn(context)
            cache.setSignInNotified(false)
        }
    }

    /**
     * Background work only while there is something to update: the periodic refresh for
     * widgets and notifications, plus a run at 08:00 for the due-task notification.
     * Runs after every refresh, so it follows changes made in Android's notification settings.
     */
    suspend fun reschedule(context: Context, widgets: Boolean? = null) {
        val app = context.applicationContext
        val settings = Settings(app)
        val configured = settings.origin() != null
        val tasks = configured && Notifier.enabled(app, Notifier.TASKS)
        val needed = configured && ((widgets ?: hasWidgets(app)) || tasks || Notifier.enabled(app, Notifier.CHATS))
        if (needed) schedulePeriodic(app, settings.refreshMinutes()) else cancelPeriodic(app)

        val manager = WorkManager.getInstance(app)
        if (tasks) {
            // KEEP: a pending 08:00 run stays; the next one is added once this one has run.
            manager.enqueueUniqueWork(
                MORNING,
                ExistingWorkPolicy.KEEP,
                OneTimeWorkRequestBuilder<RefreshWorker>()
                    .setInitialDelay(TaskDigest.delayUntilNext(ZonedDateTime.now()))
                    .setConstraints(connected())
                    .build(),
            )
        } else {
            manager.cancelUniqueWork(MORNING)
        }
    }

    /** Marks a task done on the server; on failure the widget's check mark is reverted. */
    suspend fun completeTask(context: Context, id: Long) {
        val app = context.applicationContext
        val settings = Settings(app)
        val cache = WidgetCache(app)
        val ok = settings.origin()?.let { origin ->
            attempt(true) { LifeHubApi(origin, DeviceAccess.get(app)).completeTask(id) } is Outcome.Ok
        } ?: false
        if (ok) settings.markMutation(System.currentTimeMillis())
        cache.update { snapshot ->
            snapshot?.copy(
                tasks = if (ok) snapshot.tasks?.without(id) else snapshot.tasks,
                pendingDone = snapshot.pendingDone - id,
            )
        }
        HeuteWidget().updateAll(app)
        refresh(app)
    }

    /** Refreshes right away, e.g. after leaving the app or on the widget's refresh button. */
    fun refreshSoon(context: Context) {
        WorkManager.getInstance(context).enqueueUniqueWork(
            NOW,
            ExistingWorkPolicy.KEEP,
            OneTimeWorkRequestBuilder<RefreshWorker>()
                .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                .build(),
        )
    }

    fun enqueueCompleteTask(context: Context, id: Long) {
        WorkManager.getInstance(context).enqueueUniqueWork(
            "complete-task-$id",
            ExistingWorkPolicy.KEEP,
            OneTimeWorkRequestBuilder<CompleteTaskWorker>()
                .setInputData(workDataOf(CompleteTaskWorker.TASK_ID to id))
                .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                .build(),
        )
    }

    private fun schedulePeriodic(context: Context, minutes: Int) {
        val request = PeriodicWorkRequestBuilder<RefreshWorker>(minutes.toLong(), TimeUnit.MINUTES)
            .setConstraints(connected())
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(PERIODIC, ExistingPeriodicWorkPolicy.UPDATE, request)
    }

    private fun cancelPeriodic(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(PERIODIC)
    }

    private fun connected() = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

    suspend fun hasWidgets(context: Context): Boolean = widgetIds(context.applicationContext).isNotEmpty()

    private suspend fun widgetIds(context: Context): List<Int> {
        val manager = GlanceAppWidgetManager(context)
        return manager.getGlanceIds(HeuteWidget::class.java).map { manager.getAppWidgetId(it) }
    }

    private data class Results(
        val tasks: Outcome<TaskSummaryDto>,
        val chats: Outcome<List<ThreadDto>>,
        val status: Outcome<ChatStatusDto>,
        val unread: Outcome<Int>,
    )

    private suspend fun <T> attempt(enabled: Boolean, block: suspend () -> T): Outcome<T> {
        if (!enabled) return Outcome.Skipped
        return try {
            Outcome.Ok(block())
        } catch (e: CancellationException) {
            throw e
        } catch (_: SignInRequiredException) {
            Outcome.SignInRequired
        } catch (_: Exception) {
            Outcome.Failed
        }
    }
}

class RefreshWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        Sync.refresh(applicationContext)
        Sync.reschedule(applicationContext)
        // Unreachable servers keep the cached snapshot; no retries (see Projection.merge).
        // A missed due-task notification is caught up by a later refresh the same day.
        return Result.success()
    }
}

class CompleteTaskWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val id = inputData.getLong(TASK_ID, -1)
        if (id >= 0) Sync.completeTask(applicationContext, id)
        return Result.success()
    }

    companion object {
        const val TASK_ID = "taskId"
    }
}
