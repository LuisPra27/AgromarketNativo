package ec.uleam.fcvt.agromarket.data.escaneos

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SincronizacionEscaneos @Inject constructor(
    @ApplicationContext private val context: Context
) {

    fun programar() {
        val trabajo = OneTimeWorkRequestBuilder<SincronizarEscaneosWorker>()
            // Android lo ejecuta cuando haya red, aunque la app esté cerrada.
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build()
            )
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()

        WorkManager.getInstance(context).enqueueUniqueWork(
            "sincronizar-escaneos",
            ExistingWorkPolicy.KEEP,
            trabajo
        )
    }
}