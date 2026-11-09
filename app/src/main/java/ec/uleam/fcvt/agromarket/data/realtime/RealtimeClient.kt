package ec.uleam.fcvt.agromarket.data.realtime

import android.util.Log
import com.pusher.client.Pusher
import com.pusher.client.PusherOptions
import com.pusher.client.channel.PrivateChannelEventListener
import com.pusher.client.channel.PusherEvent
import com.pusher.client.connection.ConnectionEventListener
import com.pusher.client.connection.ConnectionStateChange
import ec.uleam.fcvt.agromarket.BuildConfig
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import javax.inject.Inject
import javax.inject.Singleton

// Cliente de Reverb. Reverb habla el protocolo de Pusher, asi que vale la
// libreria oficial de Pusher apuntada a nuestro host.
//
// El equivalente del realtime.ts del Expo, con dos diferencias: el host se
// deriva de API_HOST en tiempo de compilacion (alli eran dos variables que se
// desincronizaban) y los eventos salen por un SharedFlow en vez de por
// callbacks, para que cada pantalla decida si escucha.
@Singleton
class RealtimeClient @Inject constructor(
    private val autorizador: AutorizadorCanal,
    private val json: Json
) {

    // replay = 0: un evento perdido no se reentrega, y esta bien. El Tablero
    // recarga desde la API, asi que el evento es solo un "mira otra vez".
    private val _eventos = MutableSharedFlow<EventoRealtime>(extraBufferCapacity = 32)
    val eventos: SharedFlow<EventoRealtime> = _eventos.asSharedFlow()

    private val cerrojo = Any()
    private var pusher: Pusher? = null
    private var usuarioConectado: Int? = null

    fun conectar(usuarioId: Int) = synchronized(cerrojo) {
        // Mismo usuario y ya conectado: no hay nada que hacer.
        if (usuarioConectado == usuarioId && pusher != null) return@synchronized

        desconectarInterno()

        val opciones = PusherOptions().apply {
            setHost(BuildConfig.WS_HOST)
            setWsPort(BuildConfig.WS_PORT)
            // Reverb local va sin TLS (ver REVERB_SCHEME=http en el .env del
            // backend). En produccion habra que ponerlo a true y usar wss.
            setUseTLS(false)
            setChannelAuthorizer(autorizador)
        }

        val nuevo = Pusher(BuildConfig.WS_KEY, opciones)

        nuevo.connect(
            object : ConnectionEventListener {
                override fun onConnectionStateChange(cambio: ConnectionStateChange) {
                    registrar("estado: ${cambio.previousState} -> ${cambio.currentState}")
                }

                override fun onError(mensaje: String?, codigo: String?, e: Exception?) {
                    // Una conexion WS fallida NO rompe nada visible: la app
                    // sigue funcionando y el usuario simplemente no recibe
                    // avisos en vivo. Este log es la unica forma de notarlo.
                    // La excepcion va incluida: sin ella, "An exception was
                    // thrown by the websocket" no dice absolutamente nada.
                    if (BuildConfig.DEBUG) {
                        Log.w(ETIQUETA, "error de conexion: $mensaje (codigo $codigo)", e)
                    }
                }
            }
        )

        nuevo.subscribePrivate(CANAL_REPARTIDORES, escuchaRepartidores, EVENTO_PEDIDO_LISTO)
        nuevo.subscribePrivate(
            "private-usuario.$usuarioId",
            escuchaUsuario,
            EVENTO_APROBADO,
            EVENTO_RECHAZADO,
            EVENTO_BALANCE
        )

        pusher = nuevo
        usuarioConectado = usuarioId
    }

    fun desconectar() = synchronized(cerrojo) {
        desconectarInterno()
    }

    private fun desconectarInterno() {
        pusher?.disconnect()
        pusher = null
        usuarioConectado = null
    }

    private val escuchaRepartidores = object : PrivateChannelEventListener {
        override fun onSubscriptionSucceeded(canal: String) {
            registrar("suscrito a $canal")
        }

        // Este canal es privado, asi que puede fallar la autorizacion: el
        // backend responde 403 si estado_repartidor no es 'aprobado'. No es un
        // error, es lo normal para un cliente que no es repartidor, y por eso
        // solo se registra.
        override fun onAuthenticationFailure(mensaje: String?, e: Exception?) {
            registrar("sin acceso al canal de repartidores: $mensaje")
        }

        override fun onEvent(evento: PusherEvent) {
            val pedidoId = idDe(evento.data) ?: return
            _eventos.tryEmit(EventoRealtime.PedidoListoParaDelivery(pedidoId))
        }
    }

    private val escuchaUsuario = object : PrivateChannelEventListener {
        override fun onSubscriptionSucceeded(canal: String) {
            registrar("suscrito a $canal")
        }

        override fun onAuthenticationFailure(mensaje: String?, e: Exception?) {
            registrar("fallo la autorizacion del canal privado: $mensaje")
        }

        override fun onEvent(evento: PusherEvent) {
            when (evento.eventName) {
                EVENTO_APROBADO -> _eventos.tryEmit(EventoRealtime.RepartidorAprobado)
                EVENTO_RECHAZADO -> _eventos.tryEmit(EventoRealtime.RepartidorRechazado)
                EVENTO_BALANCE -> _eventos.tryEmit(
                    EventoRealtime.BalanceActualizado(porPago = motivoDe(evento.data) == "liquidacion")
                )
            }
        }
    }

    // El payload de PedidoListoParaDelivery::broadcastWith trae {"id":3,...}.
    // Si cambiara el formato, devolver null es lo correcto: mejor no avisar que
    // reventar en el hilo de la libreria.
    private fun idDe(datos: String?): Int? = runCatching {
        json.parseToJsonElement(datos ?: return null).jsonObject["id"]?.jsonPrimitive?.int
    }.getOrNull()

    // El "motivo" del evento de balance: "entrega" o "liquidacion". Si no
    // viene o no se puede leer, se devuelve null y el cliente lo trata como
    // una entrega, que es el caso conservador: refresca el usuario pero no
    // asume que los viajes hayan cambiado de lista.
    private fun motivoDe(datos: String?): String? = runCatching {
        json.parseToJsonElement(datos ?: return null)
            .jsonObject["motivo"]?.jsonPrimitive?.content
    }.getOrNull()

    private fun registrar(mensaje: String) {
        if (BuildConfig.DEBUG) Log.d(ETIQUETA, mensaje)
    }

    private companion object {
        const val ETIQUETA = "Realtime"

        // El prefijo "private-" es parte del nombre del canal en el protocolo
        // de Pusher, no un detalle de la libreria: es lo que hace que el
        // cliente pida la firma al endpoint de autorizacion. Laravel lo pone
        // solo al usar PrivateChannel('repartidores').
        const val CANAL_REPARTIDORES = "private-repartidores"

        // Nombres REALES del backend. El Expo escuchaba ".pedido.listo", que
        // no existe: el evento se llama pedido.listo_para_delivery desde
        // siempre (ver app/Events/PedidoListoParaDelivery::broadcastAs).
        const val EVENTO_PEDIDO_LISTO = "pedido.listo_para_delivery"
        const val EVENTO_APROBADO = "repartidor.aprobado"
        const val EVENTO_RECHAZADO = "repartidor.rechazado"
        const val EVENTO_BALANCE = "balance.actualizado"
    }
}
