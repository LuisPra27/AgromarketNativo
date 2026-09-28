package ec.uleam.fcvt.agromarket.ui.auth

import android.app.Activity
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import ec.uleam.fcvt.agromarket.data.auth.MicrosoftAuthClient
import ec.uleam.fcvt.agromarket.data.auth.MicrosoftCancelado
import ec.uleam.fcvt.agromarket.data.remote.AuthApi
import ec.uleam.fcvt.agromarket.data.remote.dto.ApiErrorDto
import ec.uleam.fcvt.agromarket.data.remote.dto.MicrosoftLoginRequest
import ec.uleam.fcvt.agromarket.data.session.SessionRepository
import ec.uleam.fcvt.agromarket.util.mensajeApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import retrofit2.HttpException
import java.io.IOException
import javax.inject.Inject

data class LoginUiState(
    val cargando: Boolean = false,
    val error: String? = null
)

@HiltViewModel
class LoginViewModel @Inject constructor(
    private val microsoftAuthClient: MicrosoftAuthClient,
    private val authApi: AuthApi,
    private val sessionRepository: SessionRepository,
    private val json: Json
) : ViewModel() {

    private val _estado = MutableStateFlow(LoginUiState())
    val estado: StateFlow<LoginUiState> = _estado.asStateFlow()

    fun iniciarSesionConMicrosoft(activity: Activity) {
        if (_estado.value.cargando) return

        viewModelScope.launch {
            _estado.value = LoginUiState(cargando = true)
            try {
                val accessToken = microsoftAuthClient.iniciarSesion(activity)
                val respuesta = authApi.microsoft(MicrosoftLoginRequest(accessToken))
                sessionRepository.iniciarSesion(respuesta.token, respuesta.usuario)
            } catch (e: MicrosoftCancelado) {
                _estado.value = LoginUiState()
            } catch (e: Exception) {
                _estado.value = LoginUiState(
                    error = e.mensajeApi(json, "No se pudo completar el inicio de sesión con Microsoft.")
                )
            }
        }
    }

    fun limpiarError() {
        _estado.value = _estado.value.copy(error = null)
    }

    private fun mensajeDeError(e: Throwable): String = when (e) {
        is HttpException -> e.response()?.errorBody()?.string()
            ?.let { cuerpo -> runCatching { json.decodeFromString<ApiErrorDto>(cuerpo).message }.getOrNull() }
            ?: "No se pudo iniciar sesión."

        is IOException -> "Sin conexión con el servidor."

        else -> "No se pudo completar el inicio de sesión con Microsoft."
    }
}