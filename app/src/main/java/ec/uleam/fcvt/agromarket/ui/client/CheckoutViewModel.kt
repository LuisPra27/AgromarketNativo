package ec.uleam.fcvt.agromarket.ui.client

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import ec.uleam.fcvt.agromarket.data.carrito.CarritoRepository
import ec.uleam.fcvt.agromarket.data.configuraciones.ConfiguracionesRepository
import ec.uleam.fcvt.agromarket.data.remote.PedidoApi
import ec.uleam.fcvt.agromarket.data.remote.dto.ConfiguracionesPublicasDto
import ec.uleam.fcvt.agromarket.data.remote.dto.MetodoEntrega
import ec.uleam.fcvt.agromarket.util.comoParte
import ec.uleam.fcvt.agromarket.util.comoParteDeArchivo
import ec.uleam.fcvt.agromarket.util.comoPorcentaje
import ec.uleam.fcvt.agromarket.util.mensajeApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.RequestBody
import java.math.BigDecimal
import javax.inject.Inject

data class CheckoutUiState(
    val metodoEntrega: MetodoEntrega = MetodoEntrega.RETIRO,
    val puntoEncuentro: String = "",
    val pinX: Float? = null,
    val pinY: Float? = null,
    val comprobante: Uri? = null,
    val configuraciones: ConfiguracionesPublicasDto? = null,
    val enviando: Boolean = false,
    val error: String? = null,
    val pedidoCreadoId: Int? = null
) {
    val esDelivery: Boolean get() = metodoEntrega == MetodoEntrega.DELIVERY

    // En delivery el pin es OBLIGATORIO, no solo el texto: sin el, el
    // repartidor se queda con lo que el cliente haya escrito, que puede ser
    // cualquier cosa. El servidor lo exige tambien (required_if en store), que
    // es el control de verdad; esto solo evita el viaje de ida y vuelta.
    val puedeEnviar: Boolean
        get() = comprobante != null &&
                (!esDelivery || (puntoEncuentro.isNotBlank() && pinX != null && pinY != null)) &&
                !enviando
}

@HiltViewModel
class CheckoutViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val pedidoApi: PedidoApi,
    private val configuracionesRepository: ConfiguracionesRepository,
    private val carritoRepository: CarritoRepository,
    private val json: Json
) : ViewModel() {

    private val _estado = MutableStateFlow(CheckoutUiState())
    val estado: StateFlow<CheckoutUiState> = _estado.asStateFlow()

    val items = carritoRepository.items

    val total: StateFlow<BigDecimal> =
        combine(carritoRepository.total, _estado) { subtotal, actual ->
            if (actual.esDelivery) {
                subtotal + (actual.configuraciones?.costoDelivery ?: BigDecimal.ZERO)
            } else {
                subtotal
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), BigDecimal.ZERO)

    init {
        viewModelScope.launch {
            _estado.update { it.copy(configuraciones = configuracionesRepository.obtener()) }
        }
    }

    fun cambiarMetodoEntrega(metodo: MetodoEntrega) {
        _estado.update { it.copy(metodoEntrega = metodo) }
    }

    fun cambiarPuntoEncuentro(valor: String) {
        _estado.update { it.copy(puntoEncuentro = valor.take(500)) }
    }

    fun cambiarPin(x: Float, y: Float) {
        _estado.update { it.copy(pinX = x, pinY = y) }
    }

    fun cambiarComprobante(uri: Uri?) {
        _estado.update { it.copy(comprobante = uri) }
    }

    fun limpiarError() {
        _estado.update { it.copy(error = null) }
    }

    // pedidoCreadoId es un EVENTO, no un estado: se consume al navegar. Sin
    // esto, cualquier recreacion de la pantalla (una rotacion, o que Navigation
    // restaure la pila) volvia a disparar el LaunchedEffect y mandaba otra vez
    // a Mis pedidos. Mismo patron que onDestinoConsumido en MainActivity.
    fun navegacionConsumida() {
        _estado.update { it.copy(pedidoCreadoId = null) }
    }

    fun crearPedido() {
        val actual = _estado.value
        val comprobante = actual.comprobante ?: return
        val lista = carritoRepository.items.value
        if (!actual.puedeEnviar || lista.isEmpty()) return

        viewModelScope.launch {
            _estado.update { it.copy(enviando = true, error = null) }
            try {
                val respuesta = withContext(Dispatchers.IO) {
                    val partesItems = buildMap<String, RequestBody> {
                        lista.forEachIndexed { indice, item ->
                            put("items[$indice][producto_id]", item.producto.id.toString().comoParte())
                            put("items[$indice][cantidad]", item.cantidad.toString().comoParte())
                        }
                    }

                    pedidoApi.crearPedido(
                        metodoEntrega = (if (actual.esDelivery) "delivery" else "retiro").comoParte(),
                        comprobante = context.comoParteDeArchivo(comprobante, "comprobante"),
                        items = partesItems,
                        puntoEncuentro = actual.puntoEncuentro
                            .takeIf { actual.esDelivery && it.isNotBlank() }
                            ?.comoParte(),
                        // Los pines nacen como Float, que es lo que dan los
                        // gestos del mapa. Enviar su toString() mandaba el
                        // ruido de la coma flotante ("33.333332"); el backend
                        // los guarda como decimal(5,2), así que se redondea
                        // aquí y lo que viaja es lo que se va a almacenar.
                        pinX = actual.pinX?.takeIf { actual.esDelivery }?.comoPorcentaje()?.comoParte(),
                        pinY = actual.pinY?.takeIf { actual.esDelivery }?.comoPorcentaje()?.comoParte()
                    )
                }

                carritoRepository.vaciar()
                _estado.update { it.copy(enviando = false, pedidoCreadoId = respuesta.pedido.id) }
            } catch (e: Exception) {
                _estado.update {
                    it.copy(
                        enviando = false,
                        error = e.mensajeApi(json, "No se pudo crear el pedido.")
                    )
                }
            }
        }
    }
}