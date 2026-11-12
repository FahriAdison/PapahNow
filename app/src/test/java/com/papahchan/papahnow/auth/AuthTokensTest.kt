package com.papahchan.papahnow.auth

import org.junit.Assert.assertEquals
import org.junit.Test

class AuthTokensTest {
    @Test
    fun prefersClientTokenForStreamingSession() {
        val tokens = AuthTokens(accessToken = "access", clientToken = "client")
        assertEquals("client", tokens.sessionToken())
    }

    @Test
    fun fallsBackToAccessTokenWhenClientTokenIsMissingOrBlank() {
        assertEquals("access", AuthTokens(accessToken = "access").sessionToken())
        assertEquals("access", AuthTokens(accessToken = "access", clientToken = " ").sessionToken())
    }

    @Test
    fun profileInitialUsesFirstNonBlankCharacter() {
        assertEquals("P", GfnUserProfile("  Papah").initial)
        assertEquals("?", GfnUserProfile("  ").initial)
    }

    @Test
    fun tokenAndSessionToStringRedactSecrets() {
        val tokens = AuthTokens(accessToken = "access-secret", idToken = "id-secret", clientToken = "client-secret")
        val stored = StoredAuthSession("session-secret", GfnUserProfile("Papah"))

        assertEquals(false, tokens.toString().contains("secret"))
        assertEquals(false, stored.toString().contains("session-secret"))
    }
}
