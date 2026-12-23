package mx.ulew.drivesync

import android.app.Application
import mx.ulew.drivesync.di.AppContainer

class DriveSyncApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
