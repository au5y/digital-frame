package com.pictureframe

import android.app.Application
import com.pictureframe.data.auth.DropboxAuth
import com.pictureframe.data.auth.TokenStore
import com.pictureframe.data.dropbox.DropboxRepository
import com.pictureframe.data.dropbox.MediaSource
import com.pictureframe.data.media.MetadataResolver
import com.pictureframe.data.offline.OfflineStore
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
    val auth = DropboxAuth(TokenStore(app))
    val dropbox: MediaSource = source ?: DropboxRepository(auth)
    val offline = OfflineStore(app, dropbox, appScope)
    val images = FrameImageLoader(app, dropbox, offline, appScope)
    val metadata = MetadataResolver(app, dropbox)
    val previews = PreviewLoader(dropbox)
    val wakeScheduler = WakeScheduler(app)
}
