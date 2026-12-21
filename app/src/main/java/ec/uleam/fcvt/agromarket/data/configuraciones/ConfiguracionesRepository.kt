package ec.uleam.fcvt.agromarket.data.configuraciones

import ec.uleam.fcvt.agromarket.data.remote.PedidoApi
import ec.uleam.fcvt.agromarket.data.remote.dto.ConfiguracionesPublicasDto
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

// GET configuraciones/publicas devuelve datos que casi no cambian: la cuenta
// bancaria, el costo del delivery y el incentivo del repartidor.
//
// Antes lo pedía cada ViewModel por su cuenta (Checkout, Tablero, ViajeActual
// y Escaner), y tres de ellos solo querían UN número: incentivo_repartidor.
// Entrar al modo repartidor y moverse entre pestañas disparaba tres peticiones
// idénticas. Aquí se pide una vez por proceso y se reparte.
@Singleton
class ConfiguracionesRepository @Inject constructor(
    private val pedidoApi: PedidoApi
) {

    private val candado = Mutex()
    private var cache: ConfiguracionesPublicasDto? = null
    private var traidasEn = 0L

    private companion object {
        // La cache existe para no repetir la MISMA peticion al moverse entre
        // pantallas, no para quedarse con el dato toda la sesion. Antes no
        // caducaba, asi que un cambio del costo de delivery en Filament no se
        // veia hasta cerrar la app por completo: olvidar() existia pero no lo
        // llamaba nadie. Cinco minutos cubre el caso real (el admin cambia un
        // valor y lo comprueba en el telefono) sin volver a las tres peticiones
        // identicas que motivaron esta clase.
        const val VALIDEZ_MS = 5 * 60 * 1000L
    }

    // Devuelve null si nunca se pudo traer. Cada pantalla ya sabe qué hacer
    // sin estos datos: el Checkout suma cero de delivery y las de repartidor
    // muestran un texto genérico en vez del monto.
    suspend fun obtener(): ConfiguracionesPublicasDto? {
        vigente()?.let { return it }

        return candado.withLock {
            // Otra corrutina pudo traerlas mientras esperábamos el candado.
            vigente() ?: runCatching { pedidoApi.configuracionesPublicas() }
                .getOrNull()
                ?.also {
                    cache = it
                    traidasEn = System.currentTimeMillis()
                }
        }
    }

    // currentTimeMillis y no elapsedRealtime a proposito: si el usuario cambia
    // la hora del telefono hacia atras, lo peor que pasa es que las
    // configuraciones se pidan de nuevo, que es el lado seguro del fallo.
    private fun vigente(): ConfiguracionesPublicasDto? =
        cache?.takeIf { System.currentTimeMillis() - traidasEn < VALIDEZ_MS }

    // Un fallo no se cachea, así que el siguiente intento vuelve a pedirlas.
    // Para forzar la relectura antes de que caduque (p. ej. tras cambiar un
    // valor en el panel admin).
    fun olvidar() {
        cache = null
        traidasEn = 0L
    }
}
