package com.pictureframe

import android.app.Application
import com.pictureframe.data.RoutingSource
import com.pictureframe.data.auth.Accounts
import com.pictureframe.data.auth.DropboxAuth
import com.pictureframe.data.auth.OneDriveAuth
import com.pictureframe.data.auth.TokenStore
import com.pictureframe.data.dropbox.DropboxRepository
import com.pictureframe.data.dropbox.MediaSource
import com.pictureframe.data.media.MetadataResolver
import com.pictureframe.data.offline.OfflineStore
import com.pictureframe.data.onedrive.OneDriveRepository
import com.pictureframe.data.settings.SettingsRepository
import com.pictureframe.image.FrameImageLoader
import com.pictureframe.image.PreviewLoader
import com.pictureframe.schedule.WakeScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/** Manual dependency container; one instance per process. */
class AppContainer(app: Application, source: MediaSource? = null) {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val settings = SettingsRepository(app)
    val dropboxAuth = DropboxAuth(TokenStore(app))
    val oneDriveAuth = OneDriveAuth(app, TokenStore(app, "auth_onedrive", "onedrive_refresh_token"))
    val accounts = Accounts(app, appScope, dropboxAuth, oneDriveAuth)
    /** The signed-in cloud drive (Dropbox or OneDrive). */
    val source: MediaSource = source
        ?: RoutingSource(accounts, DropboxRepository(dropboxAuth), OneDriveRepository(oneDriveAuth))
    val offline = OfflineStore(app, this.source, appScope)
    val images = FrameImageLoader(app, this.source, offline, appScope)
    val metadata = MetadataResolver(app, this.source)
    val previews = PreviewLoader(this.source)
    val wakeScheduler = WakeScheduler(app)
}
