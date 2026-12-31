package io.github.sg303.lifehub.widget

import io.github.sg303.lifehub.ResourceTexts
import io.github.sg303.lifehub.api.ApiJson
import io.github.sg303.lifehub.api.ChatStatusDto
import io.github.sg303.lifehub.api.CockpitDto
import io.github.sg303.lifehub.api.ThreadsDto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime

class ProjectionTest {
    private fun fixture(name: String) =
        requireNotNull(javaClass.getResource("/fixtures/$name")) { name }.readText()

    private val summary = ApiJson.decodeFromString<CockpitDto>(fixture("cockpit.json")).tasks!!
    private val threads = ApiJson.decodeFromString<ThreadsDto>(fixture("threads.json")).items
    private val origin = "https://hub.example.com"

    @Test
    fun `tasks keep overdue and today, limit upcoming and mark agent tasks`() {
        val view = Projection.tasks(summary)
        assertEquals("2026-12-01", view.today)
        assertEquals(listOf(3L), view.overdue.map { it.id })
        assertEquals(listOf(7L, 8L), view.dueToday.map { it.id })
        assertEquals(listOf(11L, 12L, 13L), view.upcoming.map { it.id })
        assertTrue(view.dueToday.single { it.id == 8L }.byAgent)
    }

    @Test
    fun `chats put unread first, then pinned, then active, max five`() {
        val rows = Projection.chats(threads)
        assertEquals(listOf(22L, 24L, 21L, 26L, 27L), rows.map { it.id })
        assertTrue(rows.first().unread)
        assertTrue(rows.first().byAgent)
        assertTrue(rows[1].pinned)
        assertEquals(Instant.parse("2026-12-01T06:00:00.000Z").toEpochMilli(), rows.first().updatedAt)
    }

    @Test
    fun `chat time shows the time today, then gestern, weekday and date`() {
        val now = ZonedDateTime.of(2026, 12, 3, 18, 57, 0, 0, ZoneId.of("Europe/Zurich"))
        fun label(daysAgo: Long, hour: Int, folder: String = "values-de") =
            chatTimeLabel(now.minusDays(daysAgo).withHour(hour).withMinute(5).toInstant().toEpochMilli(), now, ResourceTexts(folder))
        assertEquals("08:05", label(0, 8))
        assertEquals("gestern", label(1, 23))
        assertEquals("Mo.", label(3, 12))
        assertEquals("26.11.", label(7, 12))
        assertEquals("08:05", label(0, 8, "values"))
        assertEquals("yesterday", label(1, 23, "values"))
        assertEquals("Mon", label(3, 12, "values"))
        assertEquals("26 Nov", label(7, 12, "values"))
    }

    @Test
    fun `agent state follows chat status`() {
        assertEquals(AgentState.UNREACHABLE, Projection.agent(ApiJson.decodeFromString<ChatStatusDto>(fixture("chat-status.json"))))
        assertEquals(AgentState.NOT_CONFIGURED, Projection.agent(ChatStatusDto(configured = false)))
        assertEquals(AgentState.READY, Projection.agent(ChatStatusDto(configured = true, reachable = true)))
    }

    @Test
    fun `failed sections keep their last good data and mark offline only if nothing worked`() {
        val first = Projection.merge(
            null, origin, Outcome.Ok(summary), Outcome.Ok(threads), Outcome.Ok(ChatStatusDto(true, true)), Outcome.Ok(2), now = 1_000,
        )
        assertEquals(1_000L, first.updatedAt)
        assertFalse(first.offline)

        val partial = Projection.merge(
            first, origin, Outcome.Failed, Outcome.Ok(emptyList()), Outcome.Ok(ChatStatusDto(true, true)), Outcome.Ok(0), now = 2_000,
        )
        assertEquals(first.tasks, partial.tasks)
        assertEquals(emptyList<ChatRow>(), partial.chats)
        assertEquals(2_000L, partial.updatedAt)
        assertFalse(partial.offline)

        val offline = Projection.merge(partial, origin, Outcome.Failed, Outcome.Failed, Outcome.Failed, Outcome.Failed, now = 3_000)
        assertTrue(offline.offline)
        assertEquals(2_000L, offline.updatedAt)
        assertEquals(first.tasks, offline.tasks)
    }

    @Test
    fun `stale task results are discarded and a new server drops the old cache`() {
        val first = Projection.merge(null, origin, Outcome.Ok(summary), Outcome.Skipped, Outcome.Skipped, Outcome.Skipped, now = 1)
        val afterWrite = first.copy(tasks = first.tasks!!.without(7))
        val stale = Projection.merge(
            afterWrite, origin, Outcome.Ok(summary), Outcome.Skipped, Outcome.Skipped, Outcome.Skipped, now = 2, discardTasks = true,
        )
        assertEquals(listOf(8L), stale.tasks!!.dueToday.map { it.id })

        val other = Projection.merge(first, "https://other.example.com", Outcome.Failed, Outcome.Skipped, Outcome.Skipped, Outcome.Skipped, now = 3)
        assertNull(other.tasks)
        assertNull(other.updatedAt)
    }

    @Test
    fun `a required sign-in replaces the cached data and stays until a request works`() {
        val first = Projection.merge(null, origin, Outcome.Ok(summary), Outcome.Ok(threads), Outcome.Skipped, Outcome.Ok(2), now = 1)
        val required = Outcome.SignInRequired
        val signIn = Projection.merge(first, origin, required, required, required, required, now = 2)
        assertEquals(Snapshot(origin = origin, signInRequired = true), signIn)

        val offline = Projection.merge(signIn, origin, Outcome.Failed, Outcome.Failed, Outcome.Failed, Outcome.Failed, now = 3)
        assertTrue(offline.signInRequired)

        val again = Projection.merge(offline, origin, Outcome.Ok(summary), Outcome.Skipped, Outcome.Skipped, Outcome.Skipped, now = 4)
        assertFalse(again.signInRequired)
    }

    @Test
    fun `the sign-in message needs every answer to ask for it`() {
        assertFalse(Projection.signInRequired(listOf(Outcome.Failed, Outcome.Skipped)))
        assertFalse(Projection.signInRequired(listOf(Outcome.SignInRequired, Outcome.Ok(1))))
        assertTrue(Projection.signInRequired(listOf(Outcome.SignInRequired, Outcome.Failed, Outcome.Skipped)))
    }
}
