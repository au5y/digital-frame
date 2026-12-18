package com.pictureframe.data.auth

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

enum class Provider(val label: String) { DROPBOX("Dropbox"), ONEDRIVE("OneDrive") }

data class SavedFolder(val path: String, val display: String, val includeSubfolders: Boolean)

/** Sign-in state for one cloud drive. */
interface CloudAuth {
    val signedIn: StateFlow<Boolean>
    val isConfigured: Boolean
    suspend fun revoke()
    fun signOutLocal()
    fun markSignedInForTest()
}

/** Which cloud drive the frame uses. Kept apart from settings, which reset on sign-out. */
class Accounts(
    context: Context,
    scope: CoroutineScope,
    val dropbox: DropboxAuth,
    val oneDrive: OneDriveAuth,
) {
    private val prefs = context.getSharedPreferences("account", Context.MODE_PRIVATE)
    private val _provider = MutableStateFlow(
        prefs.getString(KEY, null)?.let { n -> Provider.entries.firstOrNull { it.name == n } } ?: Provider.DROPBOX,
    )
    val provider: StateFlow<Provider> = _provider.asStateFlow()

    val current: CloudAuth get() = auth(_provider.value)

    val signedIn: StateFlow<Boolean> =
        combine(_provider, dropbox.signedIn, oneDrive.signedIn) { p, d, o ->
            if (p == Provider.DROPBOX) d else o
        }.stateIn(scope, SharingStarted.Eagerly, current.signedIn.value)

    fun auth(p: Provider): CloudAuth = when (p) {
        Provider.DROPBOX -> dropbox
        Provider.ONEDRIVE -> oneDrive
    }

    fun select(p: Provider) {
        prefs.edit { putString(KEY, p.name) }
        _provider.value = p
    }

    /** The folder last played from each provider, so switching back restores it. */
    fun savedFolder(p: Provider): SavedFolder? {
        val path = prefs.getString("folder_${p.name}", null) ?: return null
        return SavedFolder(
            path,
            prefs.getString("display_${p.name}", null) ?: path,
            prefs.getBoolean("subfolders_${p.name}", false),
        )
    }

    fun saveFolder(p: Provider, folder: SavedFolder?) = prefs.edit {
        if (folder == null) {
            remove("folder_${p.name}"); remove("display_${p.name}"); remove("subfolders_${p.name}")
        } else {
            putString("folder_${p.name}", folder.path)
            putString("display_${p.name}", folder.display)
            putBoolean("subfolders_${p.name}", folder.includeSubfolders)
        }
    }

    private companion object {
        const val KEY = "provider"
    }
}
