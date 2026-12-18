package com.pictureframe

import android.app.Application
import android.content.Context
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

class PictureFrameApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        container.appScope.launch {
            container.settings.flow
                .distinctUntilChanged { a, b -> a.scheduleSignature() == b.scheduleSignature() }
                .collect { container.wakeScheduler.reschedule(it) }
        }
    }
}

val Context.container: AppContainer
    get() = (applicationContext as PictureFrameApp).container
