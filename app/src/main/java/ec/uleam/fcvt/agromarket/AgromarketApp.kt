package ec.uleam.fcvt.agromarket

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

@HiltAndroidApp
class AgromarketApp : Application(), Configuration.Provider {

    @Inject lateinit var workerFactory: HiltWorkerFactory

    // WorkManager crea los Workers por su cuenta; esta fábrica es la que le
    // permite inyectarles dependencias con Hilt. El manifest desactiva su
    // inicializador automático justamente para que se use esta configuración.
    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(workerFactory)
            .build()
}
