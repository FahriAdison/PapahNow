package com.papahchan.papahnow.auth

import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

class GfnAuthManagerTest {
    @Test
    fun exchangeSucceedsAndSkipsNonceVerificationWhenIdTokenIsAbsent() = runBlocking {
        val prefs = InMemorySharedPreferences()
        prefs.edit().putString("pkce_nonce", "expected-nonce").apply()
        val manager = manager(prefs, """{"access_token":"access-token"}""")

        val result = manager.exchangeAuthorizationCode("authorization-code", "verifier")

        assertTrue(result.isSuccess)
        assertEquals("access-token", result.getOrNull()?.accessToken)
        assertNull(prefs.getString("pkce_nonce", null))
    }

    @Test
    fun exchangeSucceedsWhenIdTokenNonceMatches() = runBlocking {
        val prefs = InMemorySharedPreferences()
        prefs.edit().putString("pkce_nonce", "expected-nonce").apply()
        val body = """{"access_token":"access-token","id_token":"${idToken("expected-nonce")}"}"""

        val result = manager(prefs, body).exchangeAuthorizationCode("authorization-code", "verifier")

        assertTrue(result.isSuccess)
    }

    @Test
    fun exchangeFailsWhenIdTokenNonceDoesNotMatch() = runBlocking {
        val prefs = InMemorySharedPreferences()
        prefs.edit().putString("pkce_nonce", "expected-nonce").apply()
        val body = """{"access_token":"access-token","id_token":"${idToken("different-nonce")}"}"""

        val result = manager(prefs, body).exchangeAuthorizationCode("authorization-code", "verifier")

        assertTrue(result.isFailure)
        assertEquals("ID token nonce mismatch", result.exceptionOrNull()?.message)
    }

    @Test
    fun verifyStateConsumesMatchingStateAfterOneUse() {
        val prefs = InMemorySharedPreferences()
        prefs.edit().putString("pkce_state", "one-time-state").apply()
        val manager = GfnAuthManager(preferencesOverride = prefs)

        assertTrue(manager.verifyState("one-time-state"))
        assertFalse(manager.verifyState("one-time-state"))
    }

    @Test
    fun verifyIdTokenNonceAcceptsMatchingNonceWithFakePreferences() {
        val prefs = InMemorySharedPreferences()
        prefs.edit().putString("pkce_nonce", "expected-nonce").apply()
        val manager = GfnAuthManager(preferencesOverride = prefs)

        assertEquals(true, manager.verifyIdTokenNonce(idToken("expected-nonce")))
    }

    @Test
    fun verifyIdTokenNonceRejectsMismatchWithFakePreferences() {
        val prefs = InMemorySharedPreferences()
        prefs.edit().putString("pkce_nonce", "expected-nonce").apply()
        val manager = GfnAuthManager(preferencesOverride = prefs)

        assertEquals(false, manager.verifyIdTokenNonce(idToken("different-nonce")))
        assertNull(manager.verifyIdTokenNonce(null))
    }

    private fun manager(prefs: InMemorySharedPreferences, responseBody: String): GfnAuthManager {
        val client = OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(responseBody.toResponseBody("application/json".toMediaType()))
                    .build()
            })
            .build()
        return GfnAuthManager(preferencesOverride = prefs, httpClient = client)
    }

    private fun idToken(nonce: String): String {
        val payload = Base64.getUrlEncoder().withoutPadding()
            .encodeToString("""{"nonce":"$nonce"}""".toByteArray(Charsets.UTF_8))
        return "header.$payload.signature"
    }
}
