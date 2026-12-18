package com.pictureframe.ui

import android.app.Activity
import android.app.Application
import android.content.Intent
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.pictureframe.container
import com.pictureframe.data.auth.Provider
import com.pictureframe.data.settings.FrameSettings
import com.pictureframe.data.settings.HiddenPhoto
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class Route { SLIDESHOW, PICKER, SETTINGS }

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val c = app.container

    val settings: StateFlow<FrameSettings?> =
        c.settings.flow.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val signedIn: StateFlow<Boolean> = c.accounts.signedIn
    val provider: StateFlow<Provider> = c.accounts.provider
    val dropboxConfigured: Boolean get() = c.dropboxAuth.isConfigured
    val oneDriveConfigured: Boolean get() = c.oneDriveAuth.isConfigured
    val serviceName: String get() = c.source.serviceName
    val offlineProgress = c.offline.progress
    val offlineBytes = c.offline.usedBytes

    private val _route = MutableStateFlow(Route.SLIDESHOW)
    val route: StateFlow<Route> = _route.asStateFlow()

    private val _accountName = MutableStateFlow<String?>(null)
    val accountName: StateFlow<String?> = _accountName.asStateFlow()

    init {
        viewModelScope.launch {
            signedIn.collect { if (it) loadAccount() else _accountName.value = null }
        }
    }

    private val _loginError = MutableStateFlow<String?>(null)
    val loginError: StateFlow<String?> = _loginError.asStateFlow()

    fun onResume() {
        if (c.dropboxAuth.completeLogin()) {
            c.accounts.select(Provider.DROPBOX)
            _route.value = Route.PICKER
        }
    }

    fun startDropboxLogin(activity: Activity) {
        _loginError.value = null
        c.accounts.select(Provider.DROPBOX)
        c.dropboxAuth.startLogin(activity)
    }

    /** Intent for the Microsoft sign-in page, or null if it can't be shown. */
    fun oneDriveLoginIntent(): Intent? = try {
        _loginError.value = null
        c.oneDriveAuth.loginIntent()
    } catch (e: Exception) {
        _loginError.value = "Can't open Microsoft sign-in: ${e.message}"
        null
    }

    fun completeOneDriveLogin(data: Intent?) {
        viewModelScope.launch {
            try {
                c.oneDriveAuth.completeLogin(data)
                c.accounts.select(Provider.ONEDRIVE)
                _route.value = Route.PICKER
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _loginError.value = e.message ?: "Sign-in failed"
            }
        }
    }

    fun navigate(route: Route) {
        _route.value = route
    }

    fun update(transform: (FrameSettings) -> FrameSettings) {
        viewModelScope.launch { c.settings.update(transform) }
    }

    fun chooseFolder(path: String, display: String, includeSubfolders: Boolean) {
        viewModelScope.launch {
            c.settings.update {
                it.copy(folderPath = path, folderDisplay = display, includeSubfolders = includeSubfolders)
            }
            _route.value = Route.SLIDESHOW
        }
    }

    fun setOfflineMode(enabled: Boolean) {
        viewModelScope.launch {
            c.settings.update { it.copy(offlineMode = enabled) }
            if (!enabled) c.offline.disable()
        }
    }

    fun unhide(photo: HiddenPhoto) = update { it.copy(hidden = it.hidden - photo) }

    fun signOut() {
        viewModelScope.launch {
            c.accounts.current.revoke()
            c.accounts.current.signOutLocal()
            c.previews.clear()
            c.offline.disable()
            c.images.clear()
            c.settings.reset()
            _route.value = Route.SLIDESHOW
        }
    }

    private suspend fun loadAccount() {
        _accountName.value = runCatching { c.source.accountName() }.getOrNull()
    }
}
