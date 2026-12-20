package `in`.paadraksha.app

import android.app.Application
import kotlinx.coroutines.launch

class PaadRakshaApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        container.appScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            `in`.paadraksha.app.data.CsvFiles.prune(java.io.File(cacheDir,"outgoing"), System.currentTimeMillis())
        }
    }
}
