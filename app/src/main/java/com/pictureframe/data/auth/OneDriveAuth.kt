package com.pictureframe.data.auth

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.pictureframe.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import net.openid.appauth.AuthorizationException
import net.openid.appauth.AuthorizationRequest
import net.openid.appauth.AuthorizationResponse
import net.openid.appauth.AuthorizationService
import net.openid.appauth.AuthorizationServiceConfiguration
import net.openid.appauth.ResponseTypeValues
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** The Microsoft sign-in was refused or the refresh token no longer works. */
class OneDriveAuthException(message: String) : IOException(message)

/**
 * Microsoft sign-in for OneDrive: OAuth 2 authorization code with PKCE in a browser tab
 * (no client secret on the device). The refresh token is stored encrypted, like Dropbox's.
 */
class OneDriveAuth(context: Context, private val tokens: TokenStore) : CloudAuth {
    private val app = context.applicationContext
    private val service by lazy { AuthorizationService(app) }
    private val mutex = Mutex()

    private val _signedIn = MutableStateFlow(tokens.load() != null)
    override val signedIn: StateFlow<Boolean> = _signedIn.asStateFlow()

    override val isConfigured: Boolean get() = CLIENT_ID.isNotBlank()

    @Volatile private var token: String? = null
    @Volatile private var tokenExpiresAt = 0L

    /** Intent for the Microsoft sign-in page; launch it for a result. */
    fun loginIntent(): Intent {
        val request = AuthorizationRequest.Builder(CONFIG, CLIENT_ID, ResponseTypeValues.CODE, Uri.parse(REDIRECT))
            .setScopes(SCOPES)
            .setPrompt("select_account")
            .build()
        return service.getAuthorizationRequestIntent(request)
    }

    /** Finishes sign-in with the result of [loginIntent]. Throws if it was cancelled or failed. */
    suspend fun completeLogin(data: Intent?) {
        val response = data?.let { AuthorizationResponse.fromIntent(it) }
        if (response == null) {
            val error = data?.let { AuthorizationException.fromIntent(it) }
            throw OneDriveAuthException(error?.errorDescription ?: error?.error ?: "Sign-in was cancelled")
        }
        val result = suspendCancellableCoroutine { cont ->
            service.performTokenRequest(response.createTokenExchangeRequest()) { r, e ->
                when {
                    r != null -> cont.resume(r)
                    else -> cont.resumeWithException(
                        OneDriveAuthException(e?.errorDescription ?: e?.error ?: "Sign-in failed"),
                    )
                }
            }
        }
        val refresh = result.refreshToken ?: throw OneDriveAuthException("Microsoft returned no refresh token")
        tokens.save(refresh)
        mutex.withLock {
            token = result.accessToken
            tokenExpiresAt = result.accessTokenExpirationTime ?: (System.currentTimeMillis() + 3_000_000L)
        }
        _signedIn.value = true
    }

    /** A current access token; refreshed when missing, within 5 minutes of expiry, or [forceRefresh]. */
    suspend fun accessToken(forceRefresh: Boolean = false): String = mutex.withLock {
        val now = System.currentTimeMillis()
        token?.let { if (!forceRefresh && tokenExpiresAt - now > 5 * 60_000L) return@withLock it }
        val refresh = tokens.load() ?: throw NotSignedInException("OneDrive")
        val json = withContext(Dispatchers.IO) { refresh(refresh) }
        val access = json.getString("access_token")
        // Microsoft rotates refresh tokens: keep the newest.
        json.optString("refresh_token").takeIf { it.isNotBlank() && it != refresh }?.let(tokens::save)
        token = access
        tokenExpiresAt = now + json.optLong("expires_in", 3600L) * 1000L
        access
    }

    private fun refresh(refreshToken: String): JSONObject {
        val body = listOf(
            "client_id" to CLIENT_ID,
            "grant_type" to "refresh_token",
            "refresh_token" to refreshToken,
            "scope" to SCOPES.joinToString(" "),
        ).joinToString("&") { (k, v) -> "$k=${URLEncoder.encode(v, "UTF-8")}" }
        val conn = URL(TOKEN_URL).openConnection() as HttpURLConnection
        try {
            conn.requestMethod = "POST"
            conn.doOutput = true
            conn.connectTimeout = 20_000
            conn.readTimeout = 30_000
            conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            conn.outputStream.use { it.write(body.toByteArray()) }
            val code = conn.responseCode
            val text = (if (code in 200..299) conn.inputStream else conn.errorStream)
                ?.use { it.readBytes().toString(Charsets.UTF_8) }.orEmpty()
            val json = runCatching { JSONObject(text) }.getOrElse { JSONObject() }
            if (code in 200..299) return json
            val error = json.optString("error")
            if (code == 400 || code == 401) {
                // invalid_grant: revoked, expired or password changed. Sign in again.
                if (error == "invalid_grant" || error == "interaction_required" || error == "invalid_client") {
                    signOutLocal()
                }
                throw OneDriveAuthException(json.optString("error_description").ifBlank { error.ifBlank { "HTTP $code" } })
            }
            throw IOException("Microsoft sign-in error $code")
        } finally {
            conn.disconnect()
        }
    }

    // Microsoft has no endpoint to revoke a single refresh token; forgetting it is enough.
    override suspend fun revoke() = Unit

    override fun signOutLocal() {
        tokens.clear()
        token = null
        tokenExpiresAt = 0L
        _signedIn.value = false
    }

    override fun markSignedInForTest() {
        _signedIn.value = true
    }

    private companion object {
        val CLIENT_ID: String = BuildConfig.ONEDRIVE_CLIENT_ID
        // "common" accepts personal Microsoft accounts and work or school accounts.
        const val AUTH_URL = "https://login.microsoftonline.com/common/oauth2/v2.0/authorize"
        const val TOKEN_URL = "https://login.microsoftonline.com/common/oauth2/v2.0/token"
        const val REDIRECT = "com.pictureframe://oauth2redirect"
        val SCOPES = listOf("Files.Read", "User.Read", "offline_access")
        val CONFIG = AuthorizationServiceConfiguration(Uri.parse(AUTH_URL), Uri.parse(TOKEN_URL))
    }
}
