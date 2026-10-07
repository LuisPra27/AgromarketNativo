package ec.uleam.fcvt.agromarket.data.escaneos

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import ec.uleam.fcvt.agromarket.data.remote.RepartidorApi
import ec.uleam.fcvt.agromarket.data.remote.dto.CompletarEntregaRequest
import retrofit2.HttpException

@HiltWorker
class SincronizarEscaneosWorker @AssistedInject constructor(
    @Assisted contexto: Context,
    @Assisted parametros: WorkerParameters,
    private val repartidorApi: RepartidorApi,
    private val repositorio: EscaneosPendientesRepository
) : CoroutineWorker(contexto, parametros) {

    override suspend fun doWork(): Result {
        val pendientes = repositorio.leer()
        if (pendientes.isEmpty()) return Result.success()

        var quedaronPendientes = false

        for (escaneo in pendientes) {
            try {
                repartidorApi.completar(
                    pedidoId = escaneo.pedidoId,
                    request = CompletarEntregaRequest(codigoQr = escaneo.codigoQr)
                )
                repositorio.quitar(escaneo.pedidoId)
            } catch (e: HttpException) {
                // 4xx: el servidor lo rechazó por una razón que no va a cambiar
                // (QR incorrecto, pedido ya entregado, token vencido). Reintentarlo
                // eternamente solo gastaría batería, así que se descarta.
                if (e.code() in 400..499) {
                    repositorio.quitar(escaneo.pedidoId)
                } else {
                    quedaronPendientes = true
                }
            } catch (e: Exception) {
                // Sin red o servidor caído: esto sí se reintenta.
                quedaronPendientes = true
            }
        }

        return if (quedaronPendientes) Result.retry() else Result.success()
    }
}