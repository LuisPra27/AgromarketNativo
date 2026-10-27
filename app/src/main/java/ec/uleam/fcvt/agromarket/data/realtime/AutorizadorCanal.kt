package ec.uleam.fcvt.agromarket.data.realtime

import com.pusher.client.AuthorizationFailureException
import com.pusher.client.ChannelAuthorizer
import ec.uleam.fcvt.agromarket.BuildConfig
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

// Firma la suscripcion a un canal privado. Pusher no puede hacerlo solo: la
// firma se calcula con el SECRETO de Reverb, que solo tiene el servidor, asi
// que hay que preguntarle.
//
// Se reutiliza el OkHttpClient de la app a proposito: lleva el AuthInterceptor,
// que pone el Bearer leyendolo del TokenHolder en el momento de la llamada. Si
// usaramos el HttpChannelAuthorizer que trae la libreria, habria que fijarle
// las cabeceras una sola vez y se quedaria con un token viejo al reloguear.
//
// OJO: el endpoint es /api/broadcasting/auth, NO el /broadcasting/auth que
// registra Laravel por su cuenta: ese va con middleware 'web' (sesion de
// navegador) y a un cliente con token le responde 403.
@Singleton
class AutorizadorCanal @Inject constructor(
    private val okHttpClient: OkHttpClient
) : ChannelAuthorizer {

    // Lo llama pusher-java en un hilo propio, de forma SINCRONA: por eso aqui
    // se usa execute() y no enqueue().
    override fun authorize(channelName: String, socketId: String): String {
        val cuerpo = FormBody.Builder()
            .add("socket_id", socketId)
            .add("channel_name", channelName)
            .build()

        val peticion = Request.Builder()
            .url("${BuildConfig.API_HOST}/api/broadcasting/auth")
            .post(cuerpo)
            .build()

        try {
            okHttpClient.newCall(peticion).execute().use { respuesta ->
                // En OkHttp 5 el body ya no es nullable.
                val texto = respuesta.body.string()

                if (!respuesta.isSuccessful || texto.isBlank()) {
                    throw AuthorizationFailureException(
                        "HTTP ${respuesta.code} al autorizar $channelName"
                    )
                }

                // Laravel devuelve {"auth":"clave:firma"} y es justo lo que
                // pusher-java espera recibir tal cual, sin tocar.
                return texto
            }
        } catch (e: IOException) {
            throw AuthorizationFailureException("Sin conexion al autorizar $channelName", e)
        }
    }
}
