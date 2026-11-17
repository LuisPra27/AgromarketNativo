package ec.uleam.fcvt.agromarket.ui.courier

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import ec.uleam.fcvt.agromarket.data.configuraciones.ConfiguracionesRepository
import ec.uleam.fcvt.agromarket.data.remote.RepartidorApi
import ec.uleam.fcvt.agromarket.data.remote.viajeActualONulo
import ec.uleam.fcvt.agromarket.data.remote.dto.PedidoDto
import ec.uleam.fcvt.agromarket.data.remote.dto.SolicitarCancelacionRequest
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
    val enviandoSolicitud: Boolean = false,
    val aviso: String? = null,
    val error: String? = null
) {
    // Derivado y no un Boolean suelto: la verdad la tiene el pedido que vino
    // del servidor, asi que la pantalla no puede quedarse mostrando "pendiente"
    // despues de que el administrador resuelva la solicitud.
    val devolucionPendiente: Boolean get() = pedido?.devolucionSolicitadaEn != null
}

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

    fun solicitarCancelacion(motivo: String) {
        val pedido = _estado.value.pedido ?: return
        if (_estado.value.enviandoSolicitud) return

        _estado.update { it.copy(enviandoSolicitud = true, error = null) }

        viewModelScope.launch {
            try {
                val respuesta = repartidorApi.solicitarCancelacion(
                    pedido.id,
                    SolicitarCancelacionRequest(motivo.trim())
                )
                // El pedido se toma de la RESPUESTA y no se arma a mano: asi la
                // pantalla refleja lo que quedo guardado en el servidor.
                _estado.update {
                    it.copy(
                        pedido = respuesta.pedido,
                        enviandoSolicitud = false,
                        aviso = respuesta.message
                    )
                }
            } catch (e: Exception) {
                _estado.update {
                    it.copy(
                        enviandoSolicitud = false,
                        error = e.mensajeApi(json, "No se pudo enviar la solicitud.")
                    )
                }
            }
        }
    }

    fun limpiarAviso() {
        _estado.update { it.copy(aviso = null) }
    }

    fun limpiarError() {
        _estado.update { it.copy(error = null) }
    }
}