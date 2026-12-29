package io.github.sg303.lifehub.widget

import android.content.Context
import android.content.res.Configuration
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.CheckBox
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.LazyListScope
import androidx.glance.appwidget.lazy.items
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.color.ColorProvider as DayNightColorProvider
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import io.github.sg303.lifehub.R
import io.github.sg303.lifehub.core.Settings
import io.github.sg303.lifehub.core.WidgetCache
import io.github.sg303.lifehub.sync.Sync
import io.github.sg303.lifehub.ui.WidgetColors
import io.github.sg303.lifehub.web.DeepLink
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

/** The "Heute" widget: a status header plus the blocks chosen per widget instance. */
class HeuteWidget : GlanceAppWidget() {

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val appWidgetId = GlanceAppWidgetManager(context).getAppWidgetId(id)
        val settings = Settings(context)
        val cache = WidgetCache(context)
        // Read once up front so the first frame already has data; no network calls here.
        val initialSnapshot = cache.read()
        val initialOrigin = settings.origin()
        provideContent {
            val snapshot by cache.snapshot.collectAsState(initialSnapshot)
            val origin by settings.origin.collectAsState(initialOrigin)
            val config by settings.widgetConfig(appWidgetId).collectAsState(null)
            GlanceTheme(colors = WidgetColors) {
                WidgetContent(
                    snapshot = snapshot?.takeIf { it.origin == origin?.value },
                    configured = origin != null,
                    config = config ?: WidgetConfig(),
                )
            }
        }
    }
}

private val TaskIdKey = ActionParameters.Key<Long>("taskId")

class CompleteTaskAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val id = parameters[TaskIdKey] ?: return
        var added = false
        WidgetCache(context).update { snapshot ->
            if (snapshot == null || id in snapshot.pendingDone) {
                snapshot
            } else {
                added = true
                snapshot.copy(pendingDone = snapshot.pendingDone + id)
            }
        }
        if (!added) return
        HeuteWidget().updateAll(context)
        Sync.enqueueCompleteTask(context, id)
    }
}

class RefreshAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        Sync.refreshSoon(context)
    }
}

@Composable
private fun WidgetContent(snapshot: Snapshot?, configured: Boolean, config: WidgetConfig) {
    val context = LocalContext.current
    val opacity = config.opacity.coerceIn(0, 100)
    val background = GlanceTheme.colors.background.let {
        if (opacity == 100) it else it.withAlpha(context, opacity / 100f)
    }
    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .appWidgetBackground()
            .background(background)
            .cornerRadius(20.dp)
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Header(snapshot)
        Spacer(GlanceModifier.height(6.dp))
        when {
            !configured -> Message(
                "Server in der App einrichten",
                GlanceModifier.clickable(actionStartActivity(DeepLink.intent(context, "/"))),
            )
            snapshot == null -> Message("Wird geladen …")
            snapshot.signInRequired -> Message(
                "Bitte neu anmelden",
                GlanceModifier.fillMaxWidth().clickable(actionStartActivity(DeepLink.intent(context, DeepLink.SIGN_IN))),
            )
            else -> LazyColumn(modifier = GlanceModifier.fillMaxWidth()) {
                if (config.tasks) tasksBlock(snapshot)
                if (config.chats) chatsBlock(snapshot)
            }
        }
    }
}

@Composable
private fun Header(snapshot: Snapshot?) {
    val context = LocalContext.current
    val colors = GlanceTheme.colors
    Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        val (dotColor, agentLabel) = when (snapshot?.agent) {
            AgentState.READY -> colors.primary to "Agent bereit"
            AgentState.UNREACHABLE -> colors.error to "Agent nicht erreichbar"
            AgentState.NOT_CONFIGURED, null -> colors.outline to "Agent nicht eingerichtet"
        }
        Row(
            modifier = GlanceModifier.clickable(actionStartActivity(DeepLink.intent(context, "/"))),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(GlanceModifier.size(9.dp).cornerRadius(5.dp).background(dotColor)) {}
            Spacer(GlanceModifier.width(7.dp))
            Text(
                "Heute",
                style = TextStyle(color = colors.onSurface, fontSize = 16.sp, fontWeight = FontWeight.Bold),
                maxLines = 1,
            )
        }
        // The agent state is only spelled out when something needs attention.
        if (snapshot?.agent == AgentState.UNREACHABLE) {
            Spacer(GlanceModifier.width(6.dp))
            Text(agentLabel, style = TextStyle(color = colors.error, fontSize = 12.sp), maxLines = 1)
        }
        val unread = snapshot?.unreadCount ?: 0
        if (unread > 0) {
            Spacer(GlanceModifier.width(8.dp))
            Text(
                "$unread neu",
                modifier = GlanceModifier
                    .background(colors.primaryContainer)
                    .cornerRadius(10.dp)
                    .padding(horizontal = 7.dp, vertical = 2.dp)
                    .clickable(actionStartActivity(DeepLink.intent(context, "/chat"))),
                style = TextStyle(color = colors.onPrimaryContainer, fontSize = 12.sp, fontWeight = FontWeight.Medium),
                maxLines = 1,
            )
        }
        Spacer(GlanceModifier.defaultWeight())
        if (snapshot?.offline == true) {
            Image(
                provider = ImageProvider(R.drawable.ic_cloud_off),
                contentDescription = "Offline",
                modifier = GlanceModifier.size(15.dp),
                colorFilter = ColorFilter.tint(colors.error),
            )
            Spacer(GlanceModifier.width(4.dp))
        }
        snapshot?.updatedAt?.let {
            Text(
                standLabel(it),
                style = TextStyle(color = if (snapshot.offline) colors.error else colors.onSurfaceVariant, fontSize = 12.sp),
                maxLines = 1,
            )
        }
        Image(
            provider = ImageProvider(R.drawable.ic_refresh),
            contentDescription = "Aktualisieren",
            modifier = GlanceModifier.size(36.dp).padding(8.dp).clickable(actionRunCallback<RefreshAction>()),
            colorFilter = ColorFilter.tint(colors.onSurfaceVariant),
        )
    }
}

private fun LazyListScope.tasksBlock(snapshot: Snapshot) {
    item(itemId = ID_TASKS_HEADER) { BlockHeader("Aufgaben", actionLabel = "Neue Aufgabe", path = "/aufgaben?neu") }
    val tasks = snapshot.tasks
    if (tasks == null) {
        item(itemId = ID_TASKS_EMPTY) { Message("Noch keine Daten") }
        return
    }
    if (tasks.overdue.isNotEmpty()) {
        item(itemId = ID_OVERDUE) { GroupLabel("Überfällig", warn = true) }
        items(tasks.overdue, itemId = { it.id }) { TaskLine(it, snapshot, overdue = true) }
    }
    if (tasks.dueToday.isNotEmpty()) {
        item(itemId = ID_TODAY) { GroupLabel("Heute") }
        items(tasks.dueToday, itemId = { it.id }) { TaskLine(it, snapshot, overdue = false) }
    }
    if (tasks.overdue.isEmpty() && tasks.dueToday.isEmpty()) {
        item(itemId = ID_TASKS_EMPTY) { Message("Heute ist nichts fällig.") }
    }
    if (tasks.upcoming.isNotEmpty()) {
        item(itemId = ID_UPCOMING) { GroupLabel("Demnächst") }
        items(tasks.upcoming, itemId = { it.id }) { TaskLine(it, snapshot, overdue = false, showDate = true) }
    }
}

private fun LazyListScope.chatsBlock(snapshot: Snapshot) {
    item(itemId = ID_CHATS_HEADER) { BlockHeader("Chats", actionLabel = "Agent fragen", path = "/chat?neu", textAction = true) }
    val chats = snapshot.chats
    when {
        chats == null -> item(itemId = ID_CHATS_EMPTY) { Message("Noch keine Daten") }
        chats.isEmpty() -> item(itemId = ID_CHATS_EMPTY) { Message("Keine offenen Chats.") }
        else -> {
            items(chats, itemId = { CHAT_ID_OFFSET + it.id }) { ChatCard(it) }
            item(itemId = ID_CHATS_ALL) { AllChatsLink() }
        }
    }
}

@Composable
private fun BlockHeader(title: String, actionLabel: String, path: String, textAction: Boolean = false) {
    val context = LocalContext.current
    val colors = GlanceTheme.colors
    val open = actionStartActivity(DeepLink.intent(context, path))
    Row(
        modifier = GlanceModifier.fillMaxWidth().padding(top = 10.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            title,
            modifier = GlanceModifier.defaultWeight(),
            style = TextStyle(color = colors.onSurface, fontSize = 14.sp, fontWeight = FontWeight.Bold),
        )
        if (textAction) {
            Text(
                actionLabel,
                modifier = GlanceModifier
                    .background(colors.secondaryContainer)
                    .cornerRadius(12.dp)
                    .padding(horizontal = 10.dp, vertical = 4.dp)
                    .clickable(open),
                style = TextStyle(color = colors.onSecondaryContainer, fontSize = 12.sp, fontWeight = FontWeight.Medium),
            )
        } else {
            Image(
                provider = ImageProvider(R.drawable.ic_add),
                contentDescription = actionLabel,
                modifier = GlanceModifier
                    .size(28.dp)
                    .background(colors.secondaryContainer)
                    .cornerRadius(14.dp)
                    .padding(5.dp)
                    .clickable(open),
                colorFilter = ColorFilter.tint(colors.onSecondaryContainer),
            )
        }
    }
}

@Composable
private fun GroupLabel(text: String, warn: Boolean = false) {
    Text(
        text,
        modifier = GlanceModifier.padding(top = 4.dp),
        style = TextStyle(
            color = if (warn) GlanceTheme.colors.error else GlanceTheme.colors.onSurfaceVariant,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
        ),
    )
}

@Composable
private fun TaskLine(task: TaskRow, snapshot: Snapshot, overdue: Boolean, showDate: Boolean = false) {
    val context = LocalContext.current
    val colors = GlanceTheme.colors
    val pending = task.id in snapshot.pendingDone
    Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        CheckBox(
            checked = pending,
            onCheckedChange = actionRunCallback<CompleteTaskAction>(actionParametersOf(TaskIdKey to task.id)),
            modifier = GlanceModifier.semantics { contentDescription = "${task.title} erledigen" },
        )
        Text(
            task.title,
            modifier = GlanceModifier
                .defaultWeight()
                .clickable(actionStartActivity(DeepLink.intent(context, "/aufgaben"))),
            style = TextStyle(color = if (pending) colors.onSurfaceVariant else colors.onSurface, fontSize = 14.sp),
            maxLines = 2,
        )
        val meta = listOfNotNull(
            "Agent".takeIf { task.byAgent },
            task.dueDate?.takeIf { overdue || showDate }?.let(::dateLabel) ?: "ohne Datum".takeIf { showDate },
        ).joinToString("  ")
        if (meta.isNotEmpty()) {
            Spacer(GlanceModifier.width(6.dp))
            Text(
                meta,
                style = TextStyle(color = if (overdue) colors.error else colors.onSurfaceVariant, fontSize = 12.sp),
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun ChatCard(chat: ChatRow) {
    val context = LocalContext.current
    val colors = GlanceTheme.colors
    val meta = if (chat.unread) colors.onPrimaryContainer else colors.onSurfaceVariant
    val metaStyle = TextStyle(color = meta, fontSize = 12.sp)
    val time = chat.updatedAt?.let { chatTimeLabel(it, ZonedDateTime.now()) }
    // Glance has no margins: the outer box spaces the cards, the inner one is the card.
    Box(modifier = GlanceModifier.fillMaxWidth().padding(top = 6.dp)) {
        Column(
            modifier = GlanceModifier
                .fillMaxWidth()
                .background(if (chat.unread) colors.primaryContainer else colors.surfaceVariant)
                .cornerRadius(14.dp)
                .padding(horizontal = 12.dp, vertical = 9.dp)
                .clickable(actionStartActivity(DeepLink.intent(context, "/chat?thread=${chat.id}"))),
        ) {
            Row(modifier = GlanceModifier.fillMaxWidth()) {
                Text(
                    chat.title,
                    modifier = GlanceModifier.defaultWeight(),
                    style = TextStyle(
                        color = if (chat.unread) colors.onPrimaryContainer else colors.onSurface,
                        fontSize = 14.sp,
                        fontWeight = if (chat.unread) FontWeight.Bold else FontWeight.Normal,
                    ),
                    maxLines = 2,
                )
                if (time != null) {
                    Spacer(GlanceModifier.width(8.dp))
                    Text(time, modifier = GlanceModifier.padding(top = 2.dp), style = metaStyle, maxLines = 1)
                }
            }
            if (chat.unread || chat.byAgent || chat.pinned) {
                Spacer(GlanceModifier.height(6.dp))
                Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    if (chat.unread) {
                        Text(
                            "Neu",
                            modifier = GlanceModifier
                                .background(colors.primary)
                                .cornerRadius(8.dp)
                                .padding(horizontal = 7.dp, vertical = 1.dp),
                            style = TextStyle(color = colors.onPrimary, fontSize = 11.sp, fontWeight = FontWeight.Bold),
                            maxLines = 1,
                        )
                        Spacer(GlanceModifier.width(8.dp))
                    }
                    if (chat.pinned) {
                        MetaIcon(R.drawable.ic_push_pin, meta)
                        Text("Angeheftet", style = metaStyle, maxLines = 1)
                        Spacer(GlanceModifier.width(8.dp))
                    }
                    if (chat.byAgent) {
                        MetaIcon(R.drawable.ic_chat_bubble, meta)
                        Text("Vom Agent", style = metaStyle, maxLines = 1)
                    }
                }
            }
        }
    }
}

@Composable
private fun MetaIcon(icon: Int, tint: ColorProvider) {
    Image(
        provider = ImageProvider(icon),
        contentDescription = null,
        modifier = GlanceModifier.size(13.dp),
        colorFilter = ColorFilter.tint(tint),
    )
    Spacer(GlanceModifier.width(4.dp))
}

@Composable
private fun AllChatsLink() {
    val context = LocalContext.current
    Box(
        modifier = GlanceModifier
            .fillMaxWidth()
            .padding(top = 4.dp)
            .clickable(actionStartActivity(DeepLink.intent(context, "/chat"))),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            "Alle Chats öffnen",
            modifier = GlanceModifier.padding(vertical = 8.dp),
            style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 12.sp, fontWeight = FontWeight.Medium),
            maxLines = 1,
        )
    }
}

@Composable
private fun Message(text: String, modifier: GlanceModifier = GlanceModifier) {
    Text(
        text,
        modifier = modifier.padding(vertical = 6.dp),
        style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 13.sp),
    )
}

/**
 * Resolves the day and the night color with [alpha], so a translucent background still
 * follows the system dark mode. Glance has no alpha modifier for theme colors.
 */
private fun ColorProvider.withAlpha(context: Context, alpha: Float): ColorProvider {
    fun resolve(night: Boolean): Color {
        val configuration = Configuration(context.resources.configuration)
        val nightMode = if (night) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
        configuration.uiMode = (configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or nightMode
        return getColor(context.createConfigurationContext(configuration)).copy(alpha = alpha)
    }
    return DayNightColorProvider(day = resolve(night = false), night = resolve(night = true))
}

private val SwissGerman = Locale.forLanguageTag("de-CH")

private fun dateLabel(isoDate: String): String = runCatching {
    LocalDate.parse(isoDate).format(DateTimeFormatter.ofPattern("EEE d.M.", SwissGerman))
}.getOrDefault(isoDate)

/** When a chat was last active: time today, "gestern", weekday within a week, else the date. */
internal fun chatTimeLabel(epochMillis: Long, now: ZonedDateTime): String {
    val time = Instant.ofEpochMilli(epochMillis).atZone(now.zone)
    val days = ChronoUnit.DAYS.between(time.toLocalDate(), now.toLocalDate())
    val pattern = when {
        days <= 0L -> "HH:mm"
        days == 1L -> return "gestern"
        days < 7L -> "EEE"
        else -> "d.M."
    }
    return time.format(DateTimeFormatter.ofPattern(pattern, SwissGerman))
}

private fun standLabel(epochMillis: Long): String {
    val time = Instant.ofEpochMilli(epochMillis).atZone(ZoneId.systemDefault())
    val pattern = if (time.toLocalDate() == LocalDate.now()) "HH:mm" else "d.M. HH:mm"
    return "Stand " + time.format(DateTimeFormatter.ofPattern(pattern, SwissGerman))
}

private const val ID_TASKS_HEADER = -1L
private const val ID_TASKS_EMPTY = -2L
private const val ID_OVERDUE = -3L
private const val ID_TODAY = -4L
private const val ID_UPCOMING = -5L
private const val ID_CHATS_HEADER = -6L
private const val ID_CHATS_EMPTY = -7L
private const val ID_CHATS_ALL = -8L
private const val CHAT_ID_OFFSET = 1_000_000_000_000L
