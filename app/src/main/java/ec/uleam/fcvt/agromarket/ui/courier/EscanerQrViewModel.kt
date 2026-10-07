package ec.uleam.fcvt.agromarket.ui.courier

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import ec.uleam.fcvt.agromarket.data.escaneos.EscaneoPendiente
import ec.uleam.fcvt.agromarket.data.escaneos.EscaneosPendientesRepository
import ec.uleam.fcvt.agromarket.data.escaneos.SincronizacionEscaneos
import ec.uleam.fcvt.agromarket.data.remote.PedidoApi
import ec.uleam.fcvt.agromarket.data.remote.RepartidorApi
import ec.uleam.fcvt.agromarket.data.remote.dto.CompletarEntregaRequest
import ec.uleam.fcvt.agromarket.util.aDinero
import ec.uleam.fcvt.agromarket.util.mensajeApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import java.io.IOException
import java.math.BigDecimal
import javax.inject.Inject

sealed interface ResultadoEscaneo {
    data class Entregado(val mensaje: String) : ResultadoEscaneo
    data object GuardadoSinRed : ResultadoEscaneo
    data class Error(val mensaje: String) : ResultadoEscaneo
}

data class EscanerUiState(
    val procesando: Boolean = false,
    val resultado: ResultadoEscaneo? = null,
    val pendientes: Int = 0
)

@HiltViewModel
class EscanerQrViewModel @Inject constructor(
    private val repartidorApi: RepartidorApi,
    private val pedidoApi: PedidoApi,
    private val escaneosPendientes: EscaneosPendientesRepository,
    private val sincronizacion: SincronizacionEscaneos,
    private val json: Json
) : ViewModel() {

    private val _estado = MutableStateFlow(EscanerUiState())
    val estado: StateFlow<EscanerUiState> = _estado.asStateFlow()

    private var incentivo: BigDecimal? = null

    init {
        // Por si quedó algo de una sesión anterior sin red.
        sincronizacion.programar()

        viewModelScope.launch {
            incentivo = runCatching { pedidoApi.configuracionesPublicas() }
                .getOrNull()
                ?.incentivoRepartidor
        }

        viewModelScope.launch {
            escaneosPendientes.pendientes.collect { lista ->
                _estado.update { it.copy(pendientes = lista.size) }
            }
        }
    }

    // El QR del cliente trae "{pedidoId}:{hash}".
    fun procesarCodigo(texto: String) {
        if (_estado.value.procesando || _estado.value.resultado != null) return

        val partes = texto.split(":")
        val pedidoId = partes.firstOrNull()?.trim()?.toIntOrNull()
        val codigo = partes.drop(1).joinToString(":").trim()

        if (pedidoId == null || codigo.isBlank()) {
            _estado.update {
                it.copy(resultado = ResultadoEscaneo.Error("Este código no es de un pedido de Agromarket."))
            }
            return
        }

        completar(pedidoId, codigo)
    }

    private fun completar(pedidoId: Int, codigo: String) {
        viewModelScope.launch {
            _estado.update { it.copy(procesando = true) }
            try {
                repartidorApi.completar(
                    pedidoId = pedidoId,
                    request = CompletarEntregaRequest(codigoQr = codigo)
                )
                val mensaje = incentivo
                    ?.let { "Se acreditaron ${it.aDinero()} a tu billetera." }
                    ?: "El incentivo se acreditó a tu billetera."

                _estado.update {
                    it.copy(procesando = false, resultado = ResultadoEscaneo.Entregado(mensaje))
                }
            } catch (e: IOException) {
                // Sin red: a la cola, y que WorkManager lo reintente.
                escaneosPendientes.agregar(EscaneoPendiente(pedidoId = pedidoId, codigoQr = codigo))
                sincronizacion.programar()
                _estado.update {
                    it.copy(procesando = false, resultado = ResultadoEscaneo.GuardadoSinRed)
                }
            } catch (e: Exception) {
                _estado.update {
                    it.copy(
                        procesando = false,
                        resultado = ResultadoEscaneo.Error(
                            e.mensajeApi(json, "No se pudo confirmar la entrega.")
                        )
                    )
                }
            }
        }
    }

    fun listoParaOtro() {
        _estado.update { it.copy(resultado = null) }
    }
}