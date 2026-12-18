package com.pictureframe

import android.app.Application
import android.content.Context
import androidx.annotation.VisibleForTesting
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

class PictureFrameApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        CrashLog.install(this)
        container = AppContainer(this)
        container.appScope.launch {
            container.settings.flow
                .distinctUntilChanged { a, b -> a.scheduleSignature() == b.scheduleSignature() }
                .collect { container.wakeScheduler.reschedule(it) }
        }
    }
}

/** Tests set this to run the app against a fake Dropbox. */
@VisibleForTesting
var testContainer: AppContainer? = null

val Context.container: AppContainer
    get() = testContainer ?: (applicationContext as PictureFrameApp).container
