package com.pictureframe.ui

import android.app.Activity
import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.pictureframe.container
import com.pictureframe.data.settings.FrameSettings
import com.pictureframe.data.settings.HiddenPhoto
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
    val signedIn: StateFlow<Boolean> = c.auth.signedIn
    val authConfigured: Boolean get() = c.auth.isConfigured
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

    fun onResume() {
        if (c.auth.completeLogin()) _route.value = Route.PICKER
    }

    fun startLogin(activity: Activity) = c.auth.startLogin(activity)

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
            c.auth.revoke()
            c.auth.signOutLocal()
            c.offline.disable()
            c.images.clear()
            c.settings.reset()
            _route.value = Route.SLIDESHOW
        }
    }

    private suspend fun loadAccount() {
        _accountName.value = runCatching { c.dropbox.accountName() }.getOrNull()
    }
}
