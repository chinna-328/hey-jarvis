package com.screentalk

import android.app.Application
import android.content.Context
import com.screentalk.di.AppContainer

/** Application entry point; owns the [AppContainer]. */
class JarvisApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        Thread({
            container.retention.run()
            container.calendarTrigger.check()
        }, "startup-checks").start()
    }
}

/** The app's dependency container, from any context. */
val Context.appContainer: AppContainer
    get() = (applicationContext as JarvisApplication).container
