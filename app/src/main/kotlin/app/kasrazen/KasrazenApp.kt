package app.kasrazen

import android.app.Application
import app.kasrazen.data.AppContainer

class KasrazenApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        // Crashes are written to the share outbox (only if the user opted in) and sent at the next start.
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            runCatching { container.share.crash(e) }
            previous?.uncaughtException(t, e)
        }
        container.share.daily()
    }
}
