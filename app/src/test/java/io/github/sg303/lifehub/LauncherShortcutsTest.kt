package io.github.sg303.lifehub

import io.github.sg303.lifehub.core.ServerOrigin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LauncherShortcutsTest {
    @Test
    fun `registers the three PWA quicksteps plus settings within Android's 4-shortcut limit`() {
        val shortcuts = LifeHubApplication.SHORTCUTS
        assertEquals(listOf("new_chat", "new_task", "feeds", "settings"), shortcuts.map { it.id })
        assertTrue(shortcuts.size <= 4)
        assertEquals(shortcuts.size, shortcuts.map { it.id }.toSet().size)
    }

    @Test
    fun `every deep-link shortcut resolves cleanly against a server origin`() {
        val origin = (ServerOrigin.parse("https://hub.example.com") as ServerOrigin.ParseResult.Valid).origin
        val resolved = LifeHubApplication.SHORTCUTS
            .mapNotNull { it.deepLinkPath }
            .map { path ->
                assertTrue("Shortcut path must start with '/': $path", path.startsWith("/"))
                val url = origin.resolve(path)
                assertNotNull("Shortcut path must resolve against origin: $path", url)
                url
            }
        assertEquals(
            listOf(
                "https://hub.example.com/chat?neu",
                "https://hub.example.com/aufgaben?neu",
                "https://hub.example.com/feeds",
            ),
            resolved,
        )
    }
}
