package ec.uleam.fcvt.agromarket.data.push

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject

// Reintenta el POST auth/push-token cuando vuelva la red, aunque la app este
// cerrada.
//
// Antes esto no existia y el fallo era silencioso de la peor forma: el
// disparador de SessionRepository usa distinctUntilChanged sobre el id del
// usuario, asi que si el primer intento fallaba por falta de red NO se
// reintentaba hasta el siguiente arranque con sesion. En una app de pedidos eso
// significa un usuario que no recibe el aviso de que le aprobaron el pedido.
@HiltWorker
class RegistrarPushTokenWorker @AssistedInject constructor(
    @Assisted contexto: Context,
    @Assisted parametros: WorkerParameters,
    private val repositorio: PushTokenRepository
) : CoroutineWorker(contexto, parametros) {

    override suspend fun doWork(): Result {
        // El usuario viaja en los datos del trabajo y NO se lee de la sesion a
        // proposito: el token pertenece al usuario que estaba dentro cuando se
        // programo el reintento. Si entretanto entra otro, su propio registro
        // se encola por separado.
        val usuarioId = inputData.getInt(CLAVE_USUARIO, -1)
        if (usuarioId <= 0) return Result.failure()

        return when (repositorio.intentarRegistrar(usuarioId)) {
            ResultadoRegistro.OK -> Result.success()
            ResultadoRegistro.REINTENTAR -> Result.retry()
            // El servidor lo rechazo por algo que no va a cambiar reintentando
            // (sesion caducada, token mal formado). Insistir solo gasta
            // bateria, igual que en SincronizarEscaneosWorker.
            ResultadoRegistro.DESCARTAR -> Result.success()
        }
    }

    companion object {
        const val CLAVE_USUARIO = "usuario_id"
        const val NOMBRE_TRABAJO = "registrar-push-token"
    }
}
