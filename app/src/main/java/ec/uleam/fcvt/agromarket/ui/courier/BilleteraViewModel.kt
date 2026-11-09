package ec.uleam.fcvt.agromarket.ui.courier

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import ec.uleam.fcvt.agromarket.data.remote.RepartidorApi
import ec.uleam.fcvt.agromarket.data.remote.dto.LiquidacionDto
import ec.uleam.fcvt.agromarket.data.realtime.EventoRealtime
import ec.uleam.fcvt.agromarket.data.realtime.RealtimeClient
import ec.uleam.fcvt.agromarket.data.remote.dto.PedidoDto
import ec.uleam.fcvt.agromarket.data.session.EstadoSesion
import ec.uleam.fcvt.agromarket.data.session.SessionRepository
import ec.uleam.fcvt.agromarket.util.mensajeApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import java.math.BigDecimal
import javax.inject.Inject

data class BilleteraUiState(
    val liquidaciones: List<LiquidacionDto> = emptyList(),
    // Los viajes entregados, ya partidos en dos por quien los pide. La
    // division se hace aqui y no en la pantalla para que la UI no tenga que
    // saber que significa un liquidacion_id nulo.
    val viajesPendientes: List<PedidoDto> = emptyList(),
    val viajesCobrados: List<PedidoDto> = emptyList(),
    val cargandoInicial: Boolean = true,
    val refrescando: Boolean = false,
    val error: String? = null
)

@HiltViewModel
class BilleteraViewModel @Inject constructor(
    private val repartidorApi: RepartidorApi,
    private val sessionRepository: SessionRepository,
    private val realtimeClient: RealtimeClient,
    private val json: Json
) : ViewModel() {

    init {
        // El BALANCE no hace falta recargarlo aqui: sale de la sesion, y
        // SessionRepository ya llama a refrescarUsuario() con este mismo
        // evento. Lo que si hay que recargar son las LISTAS, porque tras un
        // pago los viajes cambian de "realizados" a "cobrados", y eso solo lo
        // sabe el servidor.
        viewModelScope.launch {
            realtimeClient.eventos.collect { evento ->
                if (evento is EventoRealtime.BalanceActualizado && evento.porPago) {
                    cargar()
                }
            }
        }
    }

    // El balance no se guarda aquí: se deriva de la sesión, que es la misma
    // fuente que lee el Perfil. Así nunca muestran números distintos.
    val balance: StateFlow<BigDecimal> = sessionRepository.estado
        .map { sesion ->
            when (sesion) {
                is EstadoSesion.Activa -> sesion.usuario.balance
                is EstadoSesion.PerfilIncompleto -> sesion.usuario.balance
                else -> BigDecimal.ZERO
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), BigDecimal.ZERO)

    private val _estado = MutableStateFlow(BilleteraUiState())
    val estado: StateFlow<BilleteraUiState> = _estado.asStateFlow()

    fun cargar() {
        viewModelScope.launch {
            // Tres fuentes independientes: si una falla, las otras siguen
            // sirviendo. El balance (sesion) es lo que mas importa, asi que va
            // primero y por su cuenta.
            sessionRepository.refrescarUsuario()

            try {
                val viajes = repartidorApi.misViajes()
                _estado.update {
                    it.copy(
                        // liquidacion_id nulo = entregado pero aun sin cobrar.
                        viajesPendientes = viajes.filter { viaje -> viaje.liquidacionId == null },
                        viajesCobrados = viajes.filter { viaje -> viaje.liquidacionId != null },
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
                        error = e.mensajeApi(json, "No se pudieron cargar tus viajes.")
                    )
                }
            }

            try {
                val liquidaciones = repartidorApi.misLiquidaciones()
                _estado.update {
                    it.copy(
                        liquidaciones = liquidaciones,
                        cargandoInicial = false,
                        refrescando = false
                    )
                }
            } catch (e: Exception) {
                _estado.update {
                    it.copy(
                        cargandoInicial = false,
                        refrescando = false,
                        error = e.mensajeApi(json, "No se pudo cargar el historial de pagos.")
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