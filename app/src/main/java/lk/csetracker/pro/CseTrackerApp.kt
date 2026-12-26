package lk.csetracker.pro

import android.app.Application
import lk.csetracker.pro.di.AppContainer

class CseTrackerApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        container.notifier.ensureChannel()
    }
}
