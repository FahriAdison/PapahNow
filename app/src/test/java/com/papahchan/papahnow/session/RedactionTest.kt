package com.papahchan.papahnow.session

import org.junit.Assert.assertEquals
import org.junit.Test

class RedactionTest {
    @Test
    fun nonUrlTextUntouched() {
        val input = """{"message":"Error: contact alice@example.com"}"""
        assertEquals(input, GfnSessionClient.redactIceCredentials(input))
    }
    @Test
    fun turnUserinfoStripped() {
        val input = """{"urls":["turn:user:pass@host:3478"]}"""
        assertEquals("""{"urls":["turn:host:3478"]}""", GfnSessionClient.redactIceCredentials(input))
    }
    @Test
    fun escapedCredentialFullyRedacted() {
        val input = """{"credential":"abc\"secret"}"""
        assertEquals("""{"credential":"<redacted>"}""", GfnSessionClient.redactIceCredentials(input))
    }
    @Test
    fun mixedUrlAndEmailUntouched() {
        val input = """{"message":"Open https://docs.example.com and contact alice@example.com"}"""
        assertEquals(input, GfnSessionClient.redactIceCredentials(input))
    }
    @Test
    fun httpsUserinfoStripped() {
        val input = """{"u":"https://user:pass@host/path"}"""
        assertEquals("""{"u":"https://host/path"}""", GfnSessionClient.redactIceCredentials(input))
    }
    @Test
    fun literalWithColonSlashSlashUntouched() {
        val input = """{"message":"literal 500://alice@host is text"}"""
        assertEquals(input, GfnSessionClient.redactIceCredentials(input))
    }
    @Test
    fun identifierPrefixHttpsUntouched() {
        val input = """{"u":"prefix_https://user:pass@host/path"}"""
        assertEquals(input, GfnSessionClient.redactIceCredentials(input))
    }
    @Test
    fun turnPlusInUserinfoStripped() {
        val input = """{"urls":["turn:user+tag:pass@host:3478"]}"""
        assertEquals("""{"urls":["turn:host:3478"]}""", GfnSessionClient.redactIceCredentials(input))
    }
    @Test
    fun turnEqualsInUserinfoStripped() {
        val input = """{"urls":["turn:user:abc123==@host:3478"]}"""
        assertEquals("""{"urls":["turn:host:3478"]}""", GfnSessionClient.redactIceCredentials(input))
    }
    @Test
    fun turnOtherSubdelimsInUserinfoStripped() {
        val input = """{"urls":["turn:user!name:pass&word@host:3478"]}"""
        assertEquals("""{"urls":["turn:host:3478"]}""", GfnSessionClient.redactIceCredentials(input))
    }
    @Test
    fun urlQueryEmailUntouched() {
        val input = """{"u":"https://user:pass@host/path?mail=bob@x.com"}"""
        assertEquals("""{"u":"https://host/path?mail=bob@x.com"}""", GfnSessionClient.redactIceCredentials(input))
    }
    @Test
    fun authorityEndsAtSemicolon() {
        val input = """{"u":"https://docs.example.com;alice@example.com"}"""
        assertEquals(input, GfnSessionClient.redactIceCredentials(input))
    }
    @Test
    fun authorityEndsAtComma() {
        val input = """{"u":"https://docs.example.com,alice@example.com"}"""
        assertEquals(input, GfnSessionClient.redactIceCredentials(input))
    }
}
