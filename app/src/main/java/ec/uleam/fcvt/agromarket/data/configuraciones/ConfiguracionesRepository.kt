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

    // Devuelve null si nunca se pudo traer. Cada pantalla ya sabe qué hacer
    // sin estos datos: el Checkout suma cero de delivery y las de repartidor
    // muestran un texto genérico en vez del monto.
    suspend fun obtener(): ConfiguracionesPublicasDto? {
        cache?.let { return it }

        return candado.withLock {
            // Otra corrutina pudo traerlas mientras esperábamos el candado.
            cache ?: runCatching { pedidoApi.configuracionesPublicas() }
                .getOrNull()
                ?.also { cache = it }
        }
    }

    // Un fallo no se cachea, así que el siguiente intento vuelve a pedirlas.
    // Esto es solo para cuando se sabe que cambiaron en el panel admin.
    fun olvidar() {
        cache = null
    }
}
