package com.pictureframe.data.auth

import android.app.Activity
import com.dropbox.core.DbxRequestConfig
import com.dropbox.core.android.Auth
import com.dropbox.core.oauth.DbxCredential
import com.dropbox.core.v2.DbxClientV2
import com.pictureframe.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

class NotSignedInException(service: String = "Dropbox") : Exception("Not signed in to $service")

/** OAuth 2 PKCE sign-in (no app secret on the device) and a lazily-built Dropbox client. */
class DropboxAuth(private val tokens: TokenStore) : CloudAuth {

    val requestConfig: DbxRequestConfig =
        DbxRequestConfig.newBuilder("PictureFrame/${BuildConfig.VERSION_NAME}").build()

    private val _signedIn = MutableStateFlow(tokens.load() != null)
    override val signedIn: StateFlow<Boolean> = _signedIn.asStateFlow()

    override val isConfigured: Boolean get() = APP_KEY.isNotBlank()

    @Volatile private var client: DbxClientV2? = null
    private var token: String? = null
    private var tokenExpiresAt = 0L
    private var loginPending = false

    fun startLogin(activity: Activity) {
        loginPending = true
        Auth.startOAuth2PKCE(activity, APP_KEY, requestConfig, SCOPES)
    }

    /** Call from onResume. Returns true if a sign-in just completed. */
    fun completeLogin(): Boolean {
        if (!loginPending) return false
        val credential = Auth.getDbxCredential() ?: return false
        val refresh = credential.refreshToken ?: return false
        loginPending = false
        tokens.save(refresh)
        synchronized(this) { client = DbxClientV2(requestConfig, credential) }
        _signedIn.value = true
        return true
    }

    @Synchronized
    fun client(): DbxClientV2 {
        client?.let { return it }
        val refresh = tokens.load() ?: throw NotSignedInException()
        // Empty, already-expired access token: the SDK refreshes it on first use.
        return DbxClientV2(requestConfig, DbxCredential("", 0L, refresh, APP_KEY)).also { client = it }
    }

    /**
     * A current access token for calls made outside the SDK. Refreshed via the SDK when
     * missing, expiring within 5 minutes, or when [forceRefresh] (after a 401).
     */
    @Synchronized
    fun accessToken(forceRefresh: Boolean = false): String {
        val now = System.currentTimeMillis()
        token?.let { if (!forceRefresh && tokenExpiresAt - now > 5 * 60_000L) return it }
        val result = client().refreshAccessToken()
        token = result.accessToken
        tokenExpiresAt = result.expiresAt ?: (now + 3_600_000L)
        return result.accessToken
    }

    override suspend fun revoke(): Unit = withContext(Dispatchers.IO) {
        runCatching { client?.auth()?.tokenRevoke() }
        Unit
    }

    @androidx.annotation.VisibleForTesting
    override fun markSignedInForTest() {
        _signedIn.value = true
    }

    override fun signOutLocal() {
        tokens.clear()
        synchronized(this) {
            client = null
            token = null
            tokenExpiresAt = 0L
        }
        _signedIn.value = false
    }

    private companion object {
        val APP_KEY: String = BuildConfig.DROPBOX_APP_KEY
        val SCOPES = listOf("account_info.read", "files.metadata.read", "files.content.read")
    }
}
