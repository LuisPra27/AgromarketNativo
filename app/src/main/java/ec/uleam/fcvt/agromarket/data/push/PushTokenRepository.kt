package ec.uleam.fcvt.agromarket.data.push

import android.content.Context
import android.util.Log
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.google.firebase.messaging.FirebaseMessaging
import dagger.hilt.android.qualifiers.ApplicationContext
import ec.uleam.fcvt.agromarket.data.remote.AuthApi
import ec.uleam.fcvt.agromarket.data.remote.dto.PushTokenRequest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.suspendCancellableCoroutine
import retrofit2.HttpException
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

private val Context.dataStorePush by preferencesDataStore(name = "push")

// Los tres finales posibles de un intento de registro. Existen porque "fallo"
// no es una sola cosa: un 401 no se arregla esperando y un fallo de red si.
enum class ResultadoRegistro { OK, REINTENTAR, DESCARTAR }

@Singleton
class PushTokenRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val authApi: AuthApi
) {

    private val claveToken = stringPreferencesKey("token_fcm")
    private val claveEnviado = stringPreferencesKey("token_enviado")
    private val claveUsuarioEnviado = intPreferencesKey("usuario_enviado")

    suspend fun guardarTokenLocal(token: String) {
        context.dataStorePush.edit { it[claveToken] = token }
    }

    // El token lo genera el SDK, no nosotros. onNewToken solo avisa cuando
    // CAMBIA (reinstalacion, borrado de datos, restauracion). Si la app nunca
    // lo ha visto, hay que pedirlo explicitamente.
    suspend fun tokenActual(): String? {
        context.dataStorePush.data.first()[claveToken]?.let { return it }

        val nuevo = runCatching { pedirTokenAFirebase() }.getOrNull() ?: return null
        guardarTokenLocal(nuevo)
        return nuevo
    }

    // FirebaseMessaging devuelve un Task (la promesa de Google Play Services).
    // Lo envolvemos en suspend igual que hicimos con MSAL en
    // MicrosoftAuthClient, para no arrastrar kotlinx-coroutines-play-services
    // solo por esta llamada.
    //
    // DEPRECADO A PROPOSITO: desde messaging 25.1.0, Firebase sustituye el
    // registration token por el Firebase Installation ID (register() /
    // onRegistered()). Los dos modelos son EXCLUYENTES: con el meta-data
    // firebase_messaging_installation_id_enabled=true, getToken() lanza
    // IllegalStateException, y sin el, register() tambien. Nos quedamos en el
    // modelo de token porque message.token sigue vivo en HTTP v1, no hay fecha
    // de apagado, y la migracion obliga a cambiar app y backend a la vez.
    @Suppress("DEPRECATION")
    private suspend fun pedirTokenAFirebase(): String =
        suspendCancellableCoroutine { continuacion ->
            FirebaseMessaging.getInstance().token
                .addOnSuccessListener { continuacion.resume(it) }
                .addOnFailureListener { continuacion.resumeWithException(it) }
        }

    // Se llama cada vez que hay sesion activa. Es barato: si el token y el
    // usuario son los mismos que la ultima vez que el servidor dijo OK, no
    // hay red. El usuario entra en la comparacion porque el token es del
    // DISPOSITIVO: si sale A y entra B en el mismo telefono, hay que
    // remandarlo aunque el token no haya cambiado.
    suspend fun registrar(usuarioId: Int) {
        if (intentarRegistrar(usuarioId) == ResultadoRegistro.REINTENTAR) {
            programarReintento(usuarioId)
        }
    }

    // El intento en si, separado de la decision de reintentar, para que el
    // Worker pueda llamarlo sin encolarse a si mismo en bucle.
    suspend fun intentarRegistrar(usuarioId: Int): ResultadoRegistro {
        // Sin token no hay nada que mandar, y volver a intentarlo con red no
        // lo va a arreglar: o Play Services fallo, o el dispositivo no tiene
        // Firebase. DESCARTAR y no REINTENTAR.
        val token = tokenActual() ?: return ResultadoRegistro.DESCARTAR

        val preferencias = context.dataStorePush.data.first()
        val yaEnviado = preferencias[claveEnviado] == token &&
                preferencias[claveUsuarioEnviado] == usuarioId
        if (yaEnviado) return ResultadoRegistro.OK

        return try {
            authApi.registrarPushToken(PushTokenRequest(token))
            context.dataStorePush.edit {
                it[claveEnviado] = token
                it[claveUsuarioEnviado] = usuarioId
            }
            ResultadoRegistro.OK
        } catch (e: HttpException) {
            // 4xx: el servidor lo rechazo por algo que no cambia con el
            // tiempo (sesion caducada, token mal formado). 5xx si se
            // reintenta: el servidor puede estar reiniciandose.
            if (e.code() in 400..499) ResultadoRegistro.DESCARTAR
            else ResultadoRegistro.REINTENTAR
        } catch (e: Exception) {
            // Sin red o servidor caido.
            ResultadoRegistro.REINTENTAR
        }
    }

    private fun programarReintento(usuarioId: Int) {
        val trabajo = OneTimeWorkRequestBuilder<RegistrarPushTokenWorker>()
            // Android lo ejecuta cuando haya red, aunque la app este cerrada.
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build()
            )
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .setInputData(
                workDataOf(RegistrarPushTokenWorker.CLAVE_USUARIO to usuarioId)
            )
            .build()

        // REPLACE y no KEEP, al contrario que en los escaneos: alli cada
        // escaneo pendiente es un dato distinto que hay que conservar, pero
        // aqui solo importa el ultimo usuario que necesita registro. Un
        // reintento encolado para el usuario anterior ya no sirve de nada.
        WorkManager.getInstance(context).enqueueUniqueWork(
            RegistrarPushTokenWorker.NOMBRE_TRABAJO,
            ExistingWorkPolicy.REPLACE,
            trabajo
        )
    }

    // Se llama ANTES del logout, con el token de sesion todavia valido: al
    // reves el servidor seguiria mandando avisos de este usuario a este
    // telefono. El null suelta el dispositivo de verdad, porque
    // updatePushToken valida 'nullable|string' y escribe lo que reciba.
    // (Con el 'required|string' de antes esto devolvia 422 SIEMPRE, y solo
    // funcionaba de rebote porque logout() tambien pone la columna a null.)
    suspend fun limpiarEnServidor() {
        runCatching { authApi.registrarPushToken(PushTokenRequest(null)) }
        olvidarLocal()
    }

    // Solo borra las marcas de "ya enviado", sin red. Es lo que se usa cuando
    // la sesion caduca por un 401: ahi el token de sesion ya no vale.
    suspend fun olvidarLocal() {
        // Y cancela el reintento pendiente, si lo hay. Sin esto, un trabajo
        // encolado antes de cerrar sesion se ejecutaria al volver la red y
        // volveria a atar este telefono al usuario que acaba de salir.
        WorkManager.getInstance(context)
            .cancelUniqueWork(RegistrarPushTokenWorker.NOMBRE_TRABAJO)

        context.dataStorePush.edit {
            it.remove(claveEnviado)
            it.remove(claveUsuarioEnviado)
        }
    }
}
