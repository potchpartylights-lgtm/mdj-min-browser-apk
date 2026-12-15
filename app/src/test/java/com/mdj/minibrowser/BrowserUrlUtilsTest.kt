package com.mdj.minibrowser

import com.mdj.minibrowser.domain.BrowserUrlUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BrowserUrlUtilsTest {

    @Test
    fun `resolveInput handles domains, explicit schemes, localhost, and search queries`() {
        assertEquals(BrowserUrlUtils.HOME_URL, BrowserUrlUtils.resolveInput("   "))
        assertEquals("https://wikipedia.org", BrowserUrlUtils.resolveInput("wikipedia.org"))
        assertEquals("https://example.com/docs", BrowserUrlUtils.resolveInput("https://example.com/docs"))
        assertEquals("http://localhost:8080", BrowserUrlUtils.resolveInput("http://localhost:8080"))
        assertEquals("https://localhost:3000", BrowserUrlUtils.resolveInput("localhost:3000"))
        assertEquals(
            "https://www.google.com/search?q=android+compose+browser",
            BrowserUrlUtils.resolveInput("android compose browser")
        )
    }

    @Test
    fun `security url checks allow only http and https for webview`() {
        assertTrue(BrowserUrlUtils.isAllowedWebUrl("https://github.com"))
        assertTrue(BrowserUrlUtils.isAllowedWebUrl("http://example.com"))
        assertFalse(BrowserUrlUtils.isAllowedWebUrl("file:///etc/passwd"))
        assertFalse(BrowserUrlUtils.isAllowedWebUrl("content://media/external/images/1"))
        assertFalse(BrowserUrlUtils.isAllowedWebUrl("javascript:alert(1)"))
        assertTrue(BrowserUrlUtils.isExternalSafeScheme("mailto:test@example.com"))
        assertTrue(BrowserUrlUtils.isExternalSafeScheme("tel:+27123456789"))
        assertFalse(BrowserUrlUtils.isExternalSafeScheme("file:///storage/emulated/0"))
    }

    @Test
    fun `extractHost and history rules work cleanly`() {
        assertEquals("wikipedia.org", BrowserUrlUtils.extractHost("https://www.wikipedia.org/wiki/Kotlin"))
        assertEquals("MDJ Home", BrowserUrlUtils.extractHost(BrowserUrlUtils.HOME_URL))
        assertFalse(BrowserUrlUtils.isRecordableHistoryUrl(BrowserUrlUtils.HOME_URL))
        assertFalse(BrowserUrlUtils.isRecordableHistoryUrl("about:blank"))
        assertTrue(BrowserUrlUtils.isRecordableHistoryUrl("https://developer.android.com"))
    }

    @Test
    fun `www URLs with queries, fragments, uppercase schemes, and fallbacks resolve cleanly`() {
        assertEquals(
            "https://www.example.com?q=hello",
            BrowserUrlUtils.resolveInput("www.example.com?q=hello")
        )
        assertEquals(
            "https://www.example.com#section",
            BrowserUrlUtils.resolveInput("www.example.com#section")
        )
        assertEquals(
            "http://example.com/page",
            BrowserUrlUtils.resolveInput("HTTP://example.com/page")
        )
        assertTrue(BrowserUrlUtils.isSchemelessWebInput("www.example.com/path"))
        assertFalse(BrowserUrlUtils.isSchemelessWebInput("http://www.example.com"))
        assertFalse(BrowserUrlUtils.isSchemelessWebInput("https://www.example.com"))
        assertFalse(BrowserUrlUtils.isSchemelessWebInput("search query terms"))

        assertEquals(
            "http://www.example.com/login",
            BrowserUrlUtils.toHttpFallbackUrl("https://www.example.com/login")
        )
        assertEquals(
            "https://example.com/docs?a=1",
            BrowserUrlUtils.toWithoutWwwUrl("https://www.example.com/docs?a=1")
        )
        assertEquals(
            "https://m.example.com/item",
            BrowserUrlUtils.extractIntentFallbackUrl(
                "intent://item#Intent;scheme=app;package=com.example;S.browser_fallback_url=https%3A%2F%2Fm.example.com%2Fitem;end"
            )
        )
    }
}
