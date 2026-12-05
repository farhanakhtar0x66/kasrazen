package app.kasrazen

import android.app.Application
import app.kasrazen.data.AppContainer

class KasrazenApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
