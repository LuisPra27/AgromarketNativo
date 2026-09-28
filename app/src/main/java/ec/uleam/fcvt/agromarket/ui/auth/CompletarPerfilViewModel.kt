package ec.uleam.fcvt.agromarket.ui.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import ec.uleam.fcvt.agromarket.data.remote.AuthApi
import ec.uleam.fcvt.agromarket.data.remote.dto.CompletarPerfilRequest
import ec.uleam.fcvt.agromarket.data.session.SessionRepository
import ec.uleam.fcvt.agromarket.util.mensajeApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import javax.inject.Inject

data class CompletarPerfilUiState(
    val cedula: String = "",
    val telefono: String = "",
    val cargando: Boolean = false,
    val error: String? = null
) {
    val puedeContinuar: Boolean
        get() = cedula.length == 10 && telefono.isNotBlank() && !cargando
}

@HiltViewModel
class CompletarPerfilViewModel @Inject constructor(
    private val authApi: AuthApi,
    private val sessionRepository: SessionRepository,
    private val json: Json
) : ViewModel() {

    private val _estado = MutableStateFlow(CompletarPerfilUiState())
    val estado: StateFlow<CompletarPerfilUiState> = _estado.asStateFlow()

    fun cambiarCedula(valor: String) {
        _estado.update { it.copy(cedula = valor.filter(Char::isDigit).take(10)) }
    }

    fun cambiarTelefono(valor: String) {
        _estado.update { it.copy(telefono = valor.filter(Char::isDigit).take(15)) }
    }

    fun guardar() {
        val actual = _estado.value
        if (!actual.puedeContinuar) return

        viewModelScope.launch {
            _estado.update { it.copy(cargando = true, error = null) }
            try {
                val respuesta = authApi.completarPerfil(
                    CompletarPerfilRequest(cedula = actual.cedula, telefono = actual.telefono)
                )
                sessionRepository.actualizarUsuario(respuesta.usuario)
            } catch (e: Exception) {
                _estado.update {
                    it.copy(cargando = false, error = e.mensajeApi(json, "No se pudo guardar la información."))
                }
            }
        }
    }

    fun limpiarError() {
        _estado.update { it.copy(error = null) }
    }
}