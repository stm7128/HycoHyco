package com.github.stm7128.hycohyco.ui.common

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExternalWebLinkTest {
    @Test
    fun allowsWebLinksWithHostsOnly() {
        assertTrue(isExternalWebLink("https://www.nicovideo.jp/series/345"))
        assertTrue(isExternalWebLink("HTTP://example.org"))
        listOf("https:/no-host", "file:///tmp/example", "https://user@example.org", "//example.org").forEach {
            assertFalse(isExternalWebLink(it))
        }
    }
}
