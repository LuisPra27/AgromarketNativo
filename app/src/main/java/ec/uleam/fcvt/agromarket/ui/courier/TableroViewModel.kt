package ec.uleam.fcvt.agromarket.ui.courier

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import ec.uleam.fcvt.agromarket.data.realtime.EventoRealtime
import ec.uleam.fcvt.agromarket.data.realtime.RealtimeClient
import ec.uleam.fcvt.agromarket.data.remote.PedidoApi
import ec.uleam.fcvt.agromarket.data.remote.RepartidorApi
import ec.uleam.fcvt.agromarket.data.remote.dto.PedidoDto
import ec.uleam.fcvt.agromarket.util.mensajeApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import java.math.BigDecimal
import javax.inject.Inject

data class TableroUiState(
    val viajeActivo: PedidoDto? = null,
    val disponibles: List<PedidoDto> = emptyList(),
    val incentivo: BigDecimal? = null,
    val cargandoInicial: Boolean = true,
    val refrescando: Boolean = false,
    val aceptandoId: Int? = null,
    val error: String? = null,
    val mensaje: String? = null
)

@HiltViewModel
class TableroViewModel @Inject constructor(
    private val repartidorApi: RepartidorApi,
    private val pedidoApi: PedidoApi,
    private val realtimeClient: RealtimeClient,
    private val json: Json
) : ViewModel() {

    private val _estado = MutableStateFlow(TableroUiState())
    val estado: StateFlow<TableroUiState> = _estado.asStateFlow()

    init {
        viewModelScope.launch {
            val incentivo = runCatching { pedidoApi.configuracionesPublicas() }
                .getOrNull()
                ?.incentivoRepartidor
            _estado.update { it.copy(incentivo = incentivo) }
        }

        // Tiempo real: el evento solo dice "mira otra vez", no trae la lista.
        // Recargar desde la API es mas simple y no deja la pantalla
        // desincronizada si se perdio algun evento mientras no habia red.
        // Si ya hay un viaje en curso no se recarga: el backend no dejaria
        // aceptar otro y la lista de disponibles no se muestra.
        viewModelScope.launch {
            realtimeClient.eventos.collect { evento ->
                if (evento is EventoRealtime.PedidoListoParaDelivery &&
                    _estado.value.viajeActivo == null
                ) {
                    cargar()
                }
            }
        }
    }

    fun cargar() {
        viewModelScope.launch {
            try {
                // Primero el viaje en curso: si lo hay, los disponibles no se
                // muestran, porque el backend no dejaría aceptar otro.
                val viaje = repartidorApi.viajeActual()
                val disponibles = if (viaje == null) repartidorApi.disponibles() else emptyList()

                _estado.update {
                    it.copy(
                        viajeActivo = viaje,
                        disponibles = disponibles,
                        cargandoInicial = false,
                        refrescando = false,
                        error = null
                    )
                }
            } catch (e: Exception) {
                _estado.update {
                    it.copy(
                        cargandoInicial = false,
                        refrescando = false,
                        error = e.mensajeApi(json, "No se pudieron cargar los viajes.")
                    )
                }
            }
        }
    }

    fun refrescar() {
        _estado.update { it.copy(refrescando = true) }
        cargar()
    }

    fun aceptar(pedido: PedidoDto) {
        if (_estado.value.aceptandoId != null) return

        viewModelScope.launch {
            _estado.update { it.copy(aceptandoId = pedido.id, error = null) }
            try {
                val respuesta = repartidorApi.aceptar(pedido.id)
                _estado.update {
                    it.copy(
                        aceptandoId = null,
                        viajeActivo = respuesta.pedido,
                        disponibles = emptyList(),
                        mensaje = "Viaje aceptado. Ve a buscar el pedido."
                    )
                }
            } catch (e: Exception) {
                _estado.update {
                    it.copy(
                        aceptandoId = null,
                        error = e.mensajeApi(json, "No se pudo aceptar el viaje.")
                    )
                }
                // 409: otro repartidor se adelantó. La lista que ve ya no es
                // la realidad, así que se recarga.
                cargar()
            }
        }
    }

    fun limpiarAvisos() {
        _estado.update { it.copy(error = null, mensaje = null) }
    }
}