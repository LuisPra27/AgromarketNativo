package ec.uleam.fcvt.agromarket.ui.courier

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import ec.uleam.fcvt.agromarket.data.configuraciones.ConfiguracionesRepository
import ec.uleam.fcvt.agromarket.data.remote.RepartidorApi
import ec.uleam.fcvt.agromarket.data.remote.viajeActualONulo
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

data class ViajeActualUiState(
    val pedido: PedidoDto? = null,
    val incentivo: BigDecimal? = null,
    val cargandoInicial: Boolean = true,
    val refrescando: Boolean = false,
    val error: String? = null
)

@HiltViewModel
class ViajeActualViewModel @Inject constructor(
    private val repartidorApi: RepartidorApi,
    private val configuraciones: ConfiguracionesRepository,
    private val json: Json
) : ViewModel() {

    private val _estado = MutableStateFlow(ViajeActualUiState())
    val estado: StateFlow<ViajeActualUiState> = _estado.asStateFlow()

    init {
        viewModelScope.launch {
            val incentivo = configuraciones.obtener()?.incentivoRepartidor
            _estado.update { it.copy(incentivo = incentivo) }
        }
    }

    fun cargar() {
        viewModelScope.launch {
            try {
                val pedido = repartidorApi.viajeActualONulo()
                _estado.update {
                    it.copy(
                        pedido = pedido,
                        cargandoInicial = false,
                        refrescando = false,
                        error = null
                    )
                }
            } catch (e: Exception) {
                // No borramos el pedido que ya se mostraba: si falla la red,
                // el repartidor sigue viendo a quién tiene que entregar.
                _estado.update {
                    it.copy(
                        cargandoInicial = false,
                        refrescando = false,
                        error = e.mensajeApi(json, "No se pudo actualizar el viaje.")
                    )
                }
            }
        }
    }

    fun refrescar() {
        _estado.update { it.copy(refrescando = true) }
        cargar()
    }

    fun limpiarError() {
        _estado.update { it.copy(error = null) }
    }
}