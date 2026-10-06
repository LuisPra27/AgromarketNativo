package ec.uleam.fcvt.agromarket.ui.client

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import ec.uleam.fcvt.agromarket.data.remote.AuthApi
import ec.uleam.fcvt.agromarket.data.remote.dto.PostularRepartidorRequest
import ec.uleam.fcvt.agromarket.data.remote.dto.UsuarioDto
import ec.uleam.fcvt.agromarket.data.session.EstadoSesion
import ec.uleam.fcvt.agromarket.data.session.SessionRepository
import ec.uleam.fcvt.agromarket.util.FACULTADES_RESPALDO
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
import javax.inject.Inject

data class PerfilUiState(
    val facultades: List<String> = emptyList(),
    val facultadSeleccionada: String? = null,
    val postulando: Boolean = false,
    val refrescando: Boolean = false,
    val error: String? = null,
    val mensaje: String? = null
)

@HiltViewModel
class PerfilViewModel @Inject constructor(
    private val authApi: AuthApi,
    private val sessionRepository: SessionRepository,
    private val json: Json
) : ViewModel() {

    val usuario: StateFlow<UsuarioDto?> = sessionRepository.estado
        .map { sesion ->
            when (sesion) {
                is EstadoSesion.Activa -> sesion.usuario
                is EstadoSesion.PerfilIncompleto -> sesion.usuario
                else -> null
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _estado = MutableStateFlow(PerfilUiState())
    val estado: StateFlow<PerfilUiState> = _estado.asStateFlow()

    init {
        viewModelScope.launch {
            val facultades = runCatching { authApi.facultades() }
                .getOrNull()
                ?.takeIf { it.isNotEmpty() }
                ?: FACULTADES_RESPALDO

            _estado.update { it.copy(facultades = facultades) }
        }
    }

    fun refrescar() {
        viewModelScope.launch {
            _estado.update { it.copy(refrescando = true) }
            sessionRepository.refrescarUsuario()
            _estado.update { it.copy(refrescando = false) }
        }
    }

    fun seleccionarFacultad(facultad: String) {
        _estado.update { it.copy(facultadSeleccionada = facultad) }
    }

    fun postular() {
        val facultad = _estado.value.facultadSeleccionada ?: return
        if (_estado.value.postulando) return

        viewModelScope.launch {
            _estado.update { it.copy(postulando = true, error = null) }
            try {
                val respuesta = authApi.postularRepartidor(PostularRepartidorRequest(facultad))
                sessionRepository.actualizarUsuario(respuesta.usuario)
                _estado.update {
                    it.copy(
                        postulando = false,
                        mensaje = "Solicitud enviada. El administrador la revisará."
                    )
                }
            } catch (e: Exception) {
                _estado.update {
                    it.copy(
                        postulando = false,
                        error = e.mensajeApi(json, "No se pudo enviar la solicitud.")
                    )
                }
            }
        }
    }

    fun limpiarAvisos() {
        _estado.update { it.copy(error = null, mensaje = null) }
    }
}