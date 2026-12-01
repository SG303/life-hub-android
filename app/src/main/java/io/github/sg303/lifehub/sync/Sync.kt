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
import io.github.sg303.lifehub.core.Settings
import io.github.sg303.lifehub.core.WidgetCache
import io.github.sg303.lifehub.widget.HeuteWidget
import io.github.sg303.lifehub.widget.Outcome
import io.github.sg303.lifehub.widget.Projection
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.TimeUnit

/** Keeps the widget snapshot in sync with life-hub. */
object Sync {
    private const val PERIODIC = "refresh-periodic"
    private const val NOW = "refresh-now"

    // Refreshes run one at a time; overlapping requests are coalesced by WorkManager.
    private val refreshLock = Mutex()

    suspend fun refresh(context: Context) = refreshLock.withLock {
        val app = context.applicationContext
        val settings = Settings(app)
        val origin = settings.origin() ?: return@withLock
        val ids = widgetIds(app)
        if (ids.isEmpty()) return@withLock
        val configs = settings.widgetConfigs(ids).values
        val api = LifeHubApi(origin)
        val startedAt = System.currentTimeMillis()

        val (tasks, chats, status, unread) = coroutineScope {
            val tasks = async { attempt(configs.any { it.tasks }) { requireNotNull(api.cockpit().tasks) } }
            val chats = async { attempt(configs.any { it.chats }) { api.threads() } }
            val status = async { attempt(true) { api.chatStatus() } }
            val unread = async { attempt(true) { api.unreadCount() } }
            Results(tasks.await(), chats.await(), status.await(), unread.await())
        }
        // A widget mutation that finished meanwhile makes this task list stale.
        val discardTasks = settings.lastMutationAt() > startedAt
        val now = System.currentTimeMillis()
        WidgetCache(app).update { previous ->
            Projection.merge(previous, origin.value, tasks, chats, status, unread, now, discardTasks)
        }
        HeuteWidget().updateAll(app)
    }

    /** Marks a task done on the server; on failure the widget's check mark is reverted. */
    suspend fun completeTask(context: Context, id: Long) {
        val app = context.applicationContext
        val settings = Settings(app)
        val cache = WidgetCache(app)
        val ok = settings.origin()?.let { origin ->
            attempt(true) { LifeHubApi(origin).completeTask(id) } is Outcome.Ok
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

    /** Schedules the periodic refresh; only called while at least one widget exists. */
    fun schedulePeriodic(context: Context, minutes: Int) {
        val request = PeriodicWorkRequestBuilder<RefreshWorker>(minutes.toLong(), TimeUnit.MINUTES)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(PERIODIC, ExistingPeriodicWorkPolicy.UPDATE, request)
    }

    fun cancelPeriodic(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(PERIODIC)
    }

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
        } catch (_: Exception) {
            Outcome.Failed
        }
    }
}

class RefreshWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        Sync.refresh(applicationContext)
        // Unreachable servers keep the cached snapshot; no retries (see Projection.merge).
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
