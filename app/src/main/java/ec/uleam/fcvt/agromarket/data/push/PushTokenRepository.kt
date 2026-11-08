package ec.uleam.fcvt.agromarket.data.push

import android.content.Context
import android.util.Log
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.datastore.preferences.core.intPreferencesKey
import com.google.firebase.messaging.FirebaseMessaging
import dagger.hilt.android.qualifiers.ApplicationContext
import ec.uleam.fcvt.agromarket.data.remote.AuthApi
import ec.uleam.fcvt.agromarket.data.remote.dto.PushTokenRequest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.suspendCancellableCoroutine
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

private val Context.dataStorePush by preferencesDataStore(name = "push")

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
        val token = tokenActual() ?: return

        val preferencias = context.dataStorePush.data.first()
        val yaEnviado = preferencias[claveEnviado] == token &&
                preferencias[claveUsuarioEnviado] == usuarioId
        if (yaEnviado) return

        // Que falle no es grave: la app sirve igual sin push, y en el
        // siguiente arranque con sesion se vuelve a intentar.
        runCatching { authApi.registrarPushToken(PushTokenRequest(token)) }
            .onSuccess {
                context.dataStorePush.edit {
                    it[claveEnviado] = token
                    it[claveUsuarioEnviado] = usuarioId
                }
            }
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
        context.dataStorePush.edit {
            it.remove(claveEnviado)
            it.remove(claveUsuarioEnviado)
        }
    }
}
