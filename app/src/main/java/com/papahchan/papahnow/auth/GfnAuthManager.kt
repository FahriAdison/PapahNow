package com.papahchan.papahnow.auth

import android.content.Context
import android.net.Uri
import android.util.Base64
import android.util.Log
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import java.security.MessageDigest
import java.security.SecureRandom

@Serializable
data class AuthTokens(
    @SerialName("access_token") val accessToken: String,
    @SerialName("id_token") val idToken: String? = null,
    @SerialName("client_token") val clientToken: String? = null,
    @SerialName("token_type") val tokenType: String? = null,
    @SerialName("expires_in") val expiresIn: Long? = null
)

class GfnAuthManager(
    private val context: Context? = null,
    private val clientId: String = "Lgg_4meEdcNzoj7z2grMvEzUN1iB7g8VEdyYaUrvhms",
    private val redirectUri: String = "nvidia://auth_redirect",
    private val scope: String = "openid consent email tk_client age"
) {
    companion object {
        private const val TAG = "GfnAuthManager"
        private const val AUTH_ENDPOINT = "https://login.nvidia.com/authorize"
        private const val TOKEN_ENDPOINT = "https://login.nvidia.com/token"
        private const val PREFS_NAME = "pkce_secure_prefs"
        private const val KEY_VERIFIER = "pkce_verifier"
        private const val KEY_STATE = "pkce_state"
    }

    private val memoryPrefs = InMemorySharedPreferences()

    private val httpClient = OkHttpClient()
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private fun securePrefs(): android.content.SharedPreferences {
        val ctx = context ?: return memoryPrefs
        return try {
            val masterKey = MasterKey.Builder(ctx)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            EncryptedSharedPreferences.create(
                ctx,
                PREFS_NAME,
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
        } catch (e: Exception) {
            Log.e(TAG, "Failed to open encrypted PKCE prefs; using in-memory fallback", e)
            memoryPrefs
        }
    }

    /**
     * Generates PKCE parameters and constructs the OAuth2 authorization URL.
     */
    fun createAuthorizationUrl(): String {
        val verifier = generateCodeVerifier()
        val state = generateRandomString(32)
        val nonce = generateRandomString(16)
        securePrefs().edit()
            ?.putString(KEY_VERIFIER, verifier)
            ?.putString(KEY_STATE, state)
            ?.apply()

        val challenge = generateCodeChallenge(verifier)

        val uri = Uri.parse(AUTH_ENDPOINT).buildUpon()
            .appendQueryParameter("response_type", "code")
            .appendQueryParameter("device_id", "gfnclient")
            .appendQueryParameter("scope", scope)
            .appendQueryParameter("client_id", clientId)
            .appendQueryParameter("redirect_uri", redirectUri)
            .appendQueryParameter("state", state)
            .appendQueryParameter("nonce", nonce)
            .appendQueryParameter("prompt", "select_account")
            .appendQueryParameter("code_challenge", challenge)
            .appendQueryParameter("code_challenge_method", "S256")
            .build()

        Log.i(TAG, "Generated OAuth URL (length=${uri.toString().length})")
        return uri.toString()
    }

    fun getActiveCodeVerifier(): String? =
        securePrefs().getString(KEY_VERIFIER, null)

    fun getActiveState(): String? =
        securePrefs().getString(KEY_STATE, null)

    fun verifyState(state: String?): Boolean {
        val stored = getActiveState() ?: return false
        return !state.isNullOrBlank() && stored == state
    }

    fun setManualCodeVerifier(verifier: String) {
        securePrefs().edit()?.putString(KEY_VERIFIER, verifier)?.apply()
    }

    fun clearPkce() {
        securePrefs().edit()?.remove(KEY_VERIFIER)?.remove(KEY_STATE)?.apply()
    }

    /**
     * Exchanges the authorization code received from redirect for OAuth tokens.
     */
    suspend fun exchangeAuthorizationCode(
        code: String,
        verifier: String? = getActiveCodeVerifier()
    ): Result<AuthTokens> = withContext(Dispatchers.IO) {
        val codeVerifier = verifier ?: run {
            return@withContext Result.failure(IllegalStateException("No code verifier found for PKCE exchange"))
        }

        try {
            val formBody = FormBody.Builder()
                .add("grant_type", "authorization_code")
                .add("code", code)
                .add("redirect_uri", redirectUri)
                .add("client_id", clientId)
                .add("code_verifier", codeVerifier)
                .build()

            val request = Request.Builder()
                .url(TOKEN_ENDPOINT)
                .post(formBody)
                .addHeader("Content-Type", "application/x-www-form-urlencoded")
                .build()

            Log.i(TAG, "Exchanging authorization code with $TOKEN_ENDPOINT...")
            val response = httpClient.newCall(request).execute()
            val body = response.body?.string() ?: ""

            if (!response.isSuccessful) {
                Log.e(TAG, "Token exchange failed: HTTP ${response.code}")
                clearPkce()
                return@withContext Result.failure(Exception("HTTP ${response.code}"))
            }

            val tokens = json.decodeFromString<AuthTokens>(body)
            Log.i(TAG, "OAuth tokens acquired successfully! (accessToken length: ${tokens.accessToken.length})")
            clearPkce()
            Result.success(tokens)
        } catch (e: Exception) {
            Log.e(TAG, "Exception during token exchange")
            clearPkce()
            Result.failure(e)
        }
    }

    private fun generateCodeVerifier(): String {
        val bytes = ByteArray(64)
        SecureRandom().nextBytes(bytes)
        return Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
    }

    private fun generateCodeChallenge(verifier: String): String {
        val bytes = verifier.toByteArray(Charsets.US_ASCII)
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return Base64.encodeToString(digest, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
    }

    private fun generateRandomString(length: Int): String {
        val allowedChars = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789"
        val random = SecureRandom()
        return (1..length)
            .map { allowedChars[random.nextInt(allowedChars.length)] }
            .joinToString("")
    }
}

class InMemorySharedPreferences : android.content.SharedPreferences {
    private val data = mutableMapOf<String, Any?>()
    override fun getAll(): MutableMap<String, *> = data.toMutableMap()
    override fun getString(key: String?, defValue: String?): String? = data[key] as? String ?: defValue
    override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? = (data[key] as? MutableSet<String>) ?: defValues
    override fun getInt(key: String?, defValue: Int): Int = data[key] as? Int ?: defValue
    override fun getLong(key: String?, defValue: Long): Long = data[key] as? Long ?: defValue
    override fun getFloat(key: String?, defValue: Float): Float = data[key] as? Float ?: defValue
    override fun getBoolean(key: String?, defValue: Boolean): Boolean = data[key] as? Boolean ?: defValue
    override fun contains(key: String?): Boolean = data.containsKey(key)
    override fun edit(): android.content.SharedPreferences.Editor = EditorImpl()
    override fun registerOnSharedPreferenceChangeListener(listener: android.content.SharedPreferences.OnSharedPreferenceChangeListener?) {}
    override fun unregisterOnSharedPreferenceChangeListener(listener: android.content.SharedPreferences.OnSharedPreferenceChangeListener?) {}

    inner class EditorImpl : android.content.SharedPreferences.Editor {
        private val pending = mutableMapOf<String, Any?>()
        private var clear = false
        override fun putString(key: String?, value: String?): android.content.SharedPreferences.Editor { pending[key!!] = value; return this }
        override fun putStringSet(key: String?, values: MutableSet<String>?): android.content.SharedPreferences.Editor { pending[key!!] = values; return this }
        override fun putInt(key: String?, value: Int): android.content.SharedPreferences.Editor { pending[key!!] = value; return this }
        override fun putLong(key: String?, value: Long): android.content.SharedPreferences.Editor { pending[key!!] = value; return this }
        override fun putFloat(key: String?, value: Float): android.content.SharedPreferences.Editor { pending[key!!] = value; return this }
        override fun putBoolean(key: String?, value: Boolean): android.content.SharedPreferences.Editor { pending[key!!] = value; return this }
        override fun remove(key: String?): android.content.SharedPreferences.Editor { pending[key!!] = null; data.remove(key); return this }
        override fun clear(): android.content.SharedPreferences.Editor { clear = true; return this }
        override fun commit(): Boolean { apply(); return true }
        override fun apply() {
            if (clear) data.clear()
            for ((k, v) in pending) {
                if (v == null) data.remove(k) else data[k] = v
            }
        }
    }
}
