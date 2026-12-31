package io.github.sg303.lifehub.notify

import io.github.sg303.lifehub.ResourceTexts
import io.github.sg303.lifehub.api.ApiJson
import io.github.sg303.lifehub.api.CockpitDto
import io.github.sg303.lifehub.api.TaskDto
import io.github.sg303.lifehub.api.TaskSummaryDto
import io.github.sg303.lifehub.api.ThreadsDto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

class AlertsTest {
    private fun fixture(name: String) =
        requireNotNull(javaClass.getResource("/fixtures/$name")) { name }.readText()

    private val threads = ApiJson.decodeFromString<ThreadsDto>(fixture("threads.json")).items
    private val summary = ApiJson.decodeFromString<CockpitDto>(fixture("cockpit.json")).tasks!!
    private val german = ResourceTexts("values-de")
    private val zurich = ZoneId.of("Europe/Zurich")

    private fun at(date: String, hour: Int, minute: Int = 0) =
        ZonedDateTime.of(LocalDate.parse(date).atTime(hour, minute), zurich)

    @Test
    fun `unread agent chats are notified once`() {
        val first = ChatAlerts.plan(threads, emptyMap())
        assertEquals(listOf(22L), first.post.map { it.id })
        assertTrue(first.changed)

        val again = ChatAlerts.plan(threads, first.notified)
        assertTrue(again.post.isEmpty())
        assertFalse(again.changed)
    }

    @Test
    fun `a new agent message notifies again`() {
        val notified = mapOf(22L to "2026-12-01T06:00:00.000Z")
        val newer = threads.map { if (it.id == 22L) it.copy(updatedAt = "2026-12-01T09:00:00.000Z") else it }
        assertEquals(listOf(22L), ChatAlerts.plan(newer, notified).post.map { it.id })
    }

    @Test
    fun `chats that were read are removed`() {
        val read = threads.map { it.copy(unread = false) }
        val plan = ChatAlerts.plan(read, mapOf(22L to "2026-12-01T06:00:00.000Z"))
        assertEquals(setOf(22L), plan.cancel)
        assertTrue(plan.notified.isEmpty())
    }

    @Test
    fun `several due tasks make a list with overdue first`() {
        val digest = TaskDigest.of(summary, german)!!
        assertEquals("1 überfällig, 2 heute fällig", digest.title)
        assertTrue(digest.lines.first().startsWith("Überfällig: "))
        assertEquals(3, digest.lines.size)
        assertNull(digest.singleTaskId)
    }

    @Test
    fun `a single due task offers done`() {
        val one = TaskSummaryDto(today = "2026-12-03", dueToday = listOf(TaskDto(id = 7, title = "Altpapier rausstellen")))
        val digest = TaskDigest.of(one, german)!!
        assertEquals("Heute fällig", digest.title)
        assertEquals("Altpapier rausstellen", digest.text)
        assertEquals(7L, digest.singleTaskId)
    }

    @Test
    fun `the digest follows the language`() {
        val digest = TaskDigest.of(summary, ResourceTexts("values"))!!
        assertEquals("1 overdue, 2 due today", digest.title)
        assertTrue(digest.lines.first().startsWith("Overdue: "))
    }

    @Test
    fun `long lists show five tasks and the rest as a count`() {
        val many = TaskSummaryDto(today = "2026-12-03", dueToday = (1L..8L).map { TaskDto(id = it, title = "Aufgabe $it") })
        val digest = TaskDigest.of(many, german)!!
        assertEquals("8 heute fällig", digest.title)
        assertEquals(5, digest.lines.size)
        assertEquals(3, digest.more)
    }

    @Test
    fun `nothing due means no notification`() {
        assertNull(TaskDigest.of(TaskSummaryDto(today = "2026-12-03"), german))
    }

    @Test
    fun `due-task check runs from 08_00 once per day`() {
        assertFalse(TaskDigest.isDue(at("2026-12-03", 7, 59), null))
        assertTrue(TaskDigest.isDue(at("2026-12-03", 8), null))
        assertTrue(TaskDigest.isDue(at("2026-12-03", 21), LocalDate.parse("2026-12-02")))
        assertFalse(TaskDigest.isDue(at("2026-12-03", 21), LocalDate.parse("2026-12-03")))
    }

    @Test
    fun `next run is the coming 08_00, also across a clock change`() {
        assertEquals(Duration.ofMinutes(30), TaskDigest.delayUntilNext(at("2026-12-03", 7, 30)))
        assertEquals(Duration.ofHours(23), TaskDigest.delayUntilNext(at("2026-12-03", 9)))
        // Night of 28 to 29 March 2026: clocks go forward one hour in Zurich, so 23:00 to 08:00 is 8 hours.
        assertEquals(Duration.ofHours(8), TaskDigest.delayUntilNext(at("2026-03-28", 23)))
    }
}
