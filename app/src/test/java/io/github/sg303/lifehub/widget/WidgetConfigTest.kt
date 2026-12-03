package io.github.sg303.lifehub.widget

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test

class WidgetConfigTest {
    @Test
    fun `widgets saved before the opacity setting stay fully opaque`() {
        val config = Json.decodeFromString<WidgetConfig>("""{"tasks":true,"chats":false}""")
        assertEquals(WidgetConfig(tasks = true, chats = false, opacity = 100), config)
    }
}
