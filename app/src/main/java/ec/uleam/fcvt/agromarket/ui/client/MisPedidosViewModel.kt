package ec.uleam.fcvt.agromarket.ui.client

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import ec.uleam.fcvt.agromarket.data.remote.PedidoApi
import ec.uleam.fcvt.agromarket.data.remote.dto.PedidoDto
import ec.uleam.fcvt.agromarket.util.mensajeApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import javax.inject.Inject

data class MisPedidosUiState(
    val pedidos: List<PedidoDto> = emptyList(),
    val cargandoInicial: Boolean = true,
    val refrescando: Boolean = false,
    val error: String? = null
)

@HiltViewModel
class MisPedidosViewModel @Inject constructor(
    private val pedidoApi: PedidoApi,
    private val json: Json
) : ViewModel() {

    private val _estado = MutableStateFlow(MisPedidosUiState())
    val estado: StateFlow<MisPedidosUiState> = _estado.asStateFlow()

    fun refrescar() {
        _estado.update { it.copy(refrescando = true) }
        cargar()
    }

    fun cargar() {
        viewModelScope.launch {
            try {
                val pedidos = pedidoApi.pedidos()
                _estado.update {
                    it.copy(
                        pedidos = pedidos,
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
                        error = e.mensajeApi(json, "No se pudieron cargar tus pedidos.")
                    )
                }
            }
        }
    }
}