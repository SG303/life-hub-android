package io.github.sg303.lifehub.web

import io.github.sg303.lifehub.core.ServerOrigin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LinkPolicyTest {
    private val origin = ServerOrigin.fromStored("https://hub.example.com")!!

    @Test
    fun `keeps the life-hub origin in the app`() {
        assertEquals(LinkTarget.InApp, LinkPolicy.decide("https://hub.example.com/feeds", origin))
    }

    @Test
    fun `opens other web links externally, including plain http`() {
        assertEquals(
            LinkTarget.External("https://news.example.org/a"),
            LinkPolicy.decide("https://news.example.org/a", origin),
        )
        assertEquals(
            LinkTarget.External("http://192.0.2.20:8080/shelf"),
            LinkPolicy.decide("http://192.0.2.20:8080/shelf", origin),
        )
        assertEquals(
            LinkTarget.External("http://hub.example.com/"),
            LinkPolicy.decide("http://hub.example.com/", origin),
        )
    }

    @Test
    fun `blocks other schemes`() {
        for (url in listOf("javascript:alert(1)", "file:///sdcard/x", "content://x/y", "data:text/html,x", "market://details?id=a.b")) {
            assertEquals(url, LinkTarget.Blocked, LinkPolicy.decide(url, origin))
        }
    }

    @Test
    fun `sanitizes intent links to a web url, package and fallback`() {
        val url = "intent://open.example.com/episode/5#Intent;scheme=https;package=com.example.player;" +
            "component=com.evil/.Steal;S.browser_fallback_url=https%3A%2F%2Fexample.org%2Fep5;end"
        assertEquals(
            LinkTarget.AppLink("https://open.example.com/episode/5", "com.example.player", "https://example.org/ep5"),
            LinkPolicy.decide(url, origin),
        )
    }

    @Test
    fun `rejects intent links without a web scheme and drops unsafe fallbacks`() {
        assertNull(LinkPolicy.parseIntentUri("intent://x#Intent;scheme=file;end"))
        assertNull(LinkPolicy.parseIntentUri("intent://x#Intent;package=com.example.app;end"))
        assertNull(LinkPolicy.parseIntentUri("intent:#Intent;scheme=https;end"))
        assertEquals(
            LinkTarget.AppLink("https://x.example/", null, null),
            LinkPolicy.parseIntentUri(
                "intent://x.example/#Intent;scheme=https;package=bad;S.browser_fallback_url=javascript%3Aalert(1);end",
            ),
        )
    }
}
