package com.papahchan.papahnow.auth

import android.content.Context
import android.net.Uri
import android.util.Base64
import android.util.Log
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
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
) {
    fun sessionToken(): String = clientToken?.takeIf { it.isNotBlank() } ?: accessToken

    override fun toString(): String = "AuthTokens(accessToken=<redacted>, idToken=<redacted>, clientToken=<redacted>)"
}

data class GfnUserProfile(val displayName: String) {
    val initial: String
        get() = displayName.trim().firstOrNull()?.uppercase() ?: "?"
}

data class StoredAuthSession(val sessionToken: String, val profile: GfnUserProfile) {
    override fun toString(): String = "StoredAuthSession(sessionToken=<redacted>, profile=$profile)"
}

class GfnAuthManager(
    private val context: Context? = null,
    private val clientId: String = "Lgg_4meEdcNzoj7z2grMvEzUN1iB7g8VEdyYaUrvhms",
    private val redirectUri: String = "nvidia://auth_redirect",
    private val scope: String = "openid consent email tk_client age",
    private val preferencesOverride: android.content.SharedPreferences? = null,
    private val httpClient: OkHttpClient = OkHttpClient()
) {
    companion object {
        private const val TAG = "GfnAuthManager"
        private const val AUTH_ENDPOINT = "https://login.nvidia.com/authorize"
        private const val TOKEN_ENDPOINT = "https://login.nvidia.com/token"
        private const val USERINFO_ENDPOINT = "https://login.nvidia.com/userinfo"
        private const val PREFS_NAME = "pkce_secure_prefs"
        private const val KEY_VERIFIER = "pkce_verifier"
        private const val KEY_STATE = "pkce_state"
        private const val KEY_NONCE = "pkce_nonce"
        private const val KEY_SESSION_TOKEN = "session_token"
        private const val KEY_PROFILE_NAME = "profile_display_name"
    }

    private val memoryPrefs = InMemorySharedPreferences()

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    // MasterKey + Tink + disk I/O are expensive; rebuilding this on every auth
    // call (including on the Main thread in onCreate) janks the UI. Build once.
    private val cachedEncryptedPrefs: android.content.SharedPreferences? by lazy {
        val ctx = context?.applicationContext ?: return@lazy null
        try {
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
            Log.e(TAG, "Encrypted auth storage is unavailable")
            null
        }
    }

    private fun encryptedPrefs(): android.content.SharedPreferences? = cachedEncryptedPrefs

    private fun securePrefs(): android.content.SharedPreferences = preferencesOverride ?: encryptedPrefs() ?: memoryPrefs

    suspend fun saveSession(tokens: AuthTokens, profile: GfnUserProfile): Boolean = withContext(Dispatchers.IO) {
        val prefs = encryptedPrefs() ?: return@withContext false
        val sessionToken = tokens.sessionToken().takeIf { it.isNotBlank() } ?: return@withContext false
        try {
            prefs.edit()
                .putString(KEY_SESSION_TOKEN, sessionToken)
                .putString(KEY_PROFILE_NAME, profile.displayName)
                .commit()
        } catch (e: Exception) {
            Log.e(TAG, "Unable to save encrypted login session")
            false
        }
    }

    fun loadSavedSession(): StoredAuthSession? {
        val prefs = encryptedPrefs() ?: return null
        return try {
            val token = prefs.getString(KEY_SESSION_TOKEN, null)?.takeIf { it.isNotBlank() } ?: return null
            val displayName = prefs.getString(KEY_PROFILE_NAME, null)?.takeIf { it.isNotBlank() } ?: "NVIDIA"
            StoredAuthSession(token, GfnUserProfile(displayName))
        } catch (_: Exception) {
            Log.e(TAG, "Unable to read encrypted login session")
            null
        }
    }

    fun clearSavedSession() {
        encryptedPrefs()?.edit()?.remove(KEY_SESSION_TOKEN)?.remove(KEY_PROFILE_NAME)?.apply()
        memoryPrefs.edit().remove(KEY_SESSION_TOKEN).remove(KEY_PROFILE_NAME).apply()
    }

    suspend fun fetchUserProfile(accessToken: String, idToken: String? = null): GfnUserProfile = withContext(Dispatchers.IO) {
        try {
            val request = Request.Builder()
                .url(USERINFO_ENDPOINT)
                .header("Authorization", "Bearer $accessToken")
                .header("Origin", "https://nvfile")
                .get()
                .build()
            httpClient.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    GfnUserProfile(idTokenDisplayName(idToken) ?: "NVIDIA")
                } else {
                    val user = json.parseToJsonElement(body).jsonObject
                    fun field(name: String): String? = user[name]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
                    val emailName = field("email")?.substringBefore('@')
                    val displayName = field("preferred_username")
                        ?: field("name")
                        ?: emailName
                        ?: field("given_name")
                        ?: idTokenDisplayName(idToken)
                        ?: "NVIDIA"
                    GfnUserProfile(displayName)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Unable to load account profile")
            GfnUserProfile(idTokenDisplayName(idToken) ?: "NVIDIA")
        }
    }

    private fun idTokenDisplayName(idToken: String?): String? {
        val parts = idToken?.split('.') ?: return null
        if (parts.size != 3) return null
        return try {
            val claims = String(
                Base64.decode(parts[1], Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING),
                Charsets.UTF_8
            )
            val user = json.parseToJsonElement(claims).jsonObject
            fun field(name: String): String? = user[name]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
            field("preferred_username") ?: field("name") ?: field("email")?.substringBefore('@') ?: field("given_name")
        } catch (_: Exception) {
            null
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
            ?.putString(KEY_NONCE, nonce)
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
        val prefs = securePrefs()
        val stored = prefs.getString(KEY_STATE, null) ?: return false
        val matches = !state.isNullOrBlank() && stored == state
        if (matches) prefs.edit().remove(KEY_STATE).apply()
        return matches
    }

    internal fun verifyIdTokenNonce(idToken: String?): Boolean? {
        if (idToken == null) return null
        val expected = securePrefs().getString(KEY_NONCE, null) ?: return false
        return try {
            val parts = idToken.split('.')
            if (parts.size != 3) return false
            val claims = String(
                java.util.Base64.getUrlDecoder().decode(parts[1]),
                Charsets.UTF_8
            )
            json.parseToJsonElement(claims).jsonObject["nonce"]?.jsonPrimitive?.contentOrNull == expected
        } catch (_: Exception) {
            false
        }
    }

    fun setManualCodeVerifier(verifier: String) {
        securePrefs().edit()?.putString(KEY_VERIFIER, verifier)?.apply()
    }

    fun clearPkce() {
        securePrefs().edit()?.remove(KEY_VERIFIER)?.remove(KEY_STATE)?.remove(KEY_NONCE)?.apply()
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
            val (responseCode, body, isSuccessful) = httpClient.newCall(request).execute().use { response ->
                Triple(response.code, response.body?.string().orEmpty(), response.isSuccessful)
            }

            if (!isSuccessful) {
                Log.e(TAG, "Token exchange failed: HTTP $responseCode")
                clearPkce()
                return@withContext Result.failure(Exception("HTTP $responseCode"))
            }

            val tokens = json.decodeFromString<AuthTokens>(body)
            when (verifyIdTokenNonce(tokens.idToken)) {
                null -> Log.w(TAG, "id_token tidak tersedia; verifikasi nonce dilewati")
                false -> {
                    clearPkce()
                    return@withContext Result.failure(IllegalStateException("ID token nonce mismatch"))
                }
                true -> Unit
            }
            Log.i(TAG, "OAuth tokens acquired successfully! (accessToken length: ${tokens.accessToken.length})")
            clearPkce()
            Result.success(tokens)
        } catch (e: CancellationException) {
            clearPkce()
            throw e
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
    // Read from Main and Dispatchers.IO: ConcurrentHashMap keeps reads/writes safe.
    private val data = java.util.concurrent.ConcurrentHashMap<String, Any?>()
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
        private val pending = java.util.concurrent.ConcurrentHashMap<String, Any?>()
        private val clear = java.util.concurrent.atomic.AtomicBoolean(false)
        override fun putString(key: String?, value: String?): android.content.SharedPreferences.Editor { pending[key!!] = value; return this }
        override fun putStringSet(key: String?, values: MutableSet<String>?): android.content.SharedPreferences.Editor { pending[key!!] = values; return this }
        override fun putInt(key: String?, value: Int): android.content.SharedPreferences.Editor { pending[key!!] = value; return this }
        override fun putLong(key: String?, value: Long): android.content.SharedPreferences.Editor { pending[key!!] = value; return this }
        override fun putFloat(key: String?, value: Float): android.content.SharedPreferences.Editor { pending[key!!] = value; return this }
        override fun putBoolean(key: String?, value: Boolean): android.content.SharedPreferences.Editor { pending[key!!] = value; return this }
        // Defer the removal to apply()/commit(): remove() must not mutate data
        // before the caller finishes chaining writes.
        override fun remove(key: String?): android.content.SharedPreferences.Editor { pending[key!!] = null; return this }
        override fun clear(): android.content.SharedPreferences.Editor { clear.set(true); return this }
        override fun commit(): Boolean { apply(); return true }
        override fun apply() {
            if (clear.getAndSet(false)) data.clear()
            for ((k, v) in pending) {
                if (v == null) data.remove(k) else data[k] = v
            }
            pending.clear()
        }
    }
}
