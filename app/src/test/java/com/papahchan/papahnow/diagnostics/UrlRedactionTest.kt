package com.papahchan.papahnow.diagnostics

import org.junit.Assert.assertEquals
import org.junit.Test

class UrlRedactionTest {
    @Test
    fun stripsUserinfo() {
        assertEquals("turn:example.com:3478", UrlRedaction.stripUrlUserinfo("turn:user:pass@example.com:3478"))
    }
    @Test
    fun noUserinfo() {
        assertEquals("turn:example.com:3478", UrlRedaction.stripUrlUserinfo("turn:example.com:3478"))
    }
    @Test
    fun atInPathPreserved() {
        assertEquals("https://example.com/path@x", UrlRedaction.stripUrlUserinfo("https://example.com/path@x"))
    }
}
