package ec.uleam.fcvt.agromarket.ui.client

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import ec.uleam.fcvt.agromarket.data.remote.PedidoApi
import ec.uleam.fcvt.agromarket.data.remote.dto.EstadoPedido
import ec.uleam.fcvt.agromarket.data.remote.dto.PedidoDto
import ec.uleam.fcvt.agromarket.util.mensajeApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import javax.inject.Inject

data class SeguimientoUiState(
    val pedido: PedidoDto? = null,
    val cargando: Boolean = true,
    val error: String? = null
) {
    // Ya no va a cambiar más: no tiene sentido seguir preguntando al servidor.
    val esEstadoFinal: Boolean
        get() = pedido?.estado in setOf(
            EstadoPedido.ENTREGADO,
            EstadoPedido.RECHAZADO,
            EstadoPedido.CANCELADO
        )
}

@HiltViewModel
class SeguimientoPedidoViewModel @Inject constructor(
    private val pedidoApi: PedidoApi,
    private val json: Json
) : ViewModel() {

    private val _estado = MutableStateFlow(SeguimientoUiState())
    val estado: StateFlow<SeguimientoUiState> = _estado.asStateFlow()

    fun cargar(pedidoId: Int) {
        viewModelScope.launch {
            try {
                val pedido = pedidoApi.pedido(pedidoId)
                _estado.update { it.copy(pedido = pedido, cargando = false, error = null) }
            } catch (e: Exception) {
                _estado.update {
                    it.copy(
                        cargando = false,
                        error = e.mensajeApi(json, "No se pudo cargar el pedido.")
                    )
                }
            }
        }
    }
}
