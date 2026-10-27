package ec.uleam.fcvt.agromarket

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import androidx.core.content.getSystemService
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

@HiltAndroidApp
class AgromarketApp : Application(), Configuration.Provider {

    @Inject lateinit var workerFactory: HiltWorkerFactory

    override fun onCreate() {
        super.onCreate()
        crearCanalDeNotificaciones()
    }

    // Un canal es la "categoria" que el usuario ve en los ajustes del sistema
    // para silenciar unos avisos y no otros. Desde API 26 toda notificacion
    // tiene que pertenecer a uno. Crearlo es idempotente: si ya existe con ese
    // id, esta llamada no hace nada, asi que se puede ejecutar en cada arranque.
    // OJO: la importancia de un canal solo se puede BAJAR despues de creado.
    private fun crearCanalDeNotificaciones() {
        val canal = NotificationChannel(
            getString(R.string.canal_pedidos_id),
            getString(R.string.canal_pedidos_nombre),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = getString(R.string.canal_pedidos_descripcion)
        }
        getSystemService<NotificationManager>()?.createNotificationChannel(canal)
    }

    // WorkManager crea los Workers por su cuenta; esta fábrica es la que le
    // permite inyectarles dependencias con Hilt. El manifest desactiva su
    // inicializador automático justamente para que se use esta configuración.
    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(workerFactory)
            .build()
}
