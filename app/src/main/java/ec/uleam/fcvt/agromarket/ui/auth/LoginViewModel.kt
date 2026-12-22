package ec.uleam.fcvt.agromarket.ui.auth

import android.app.Activity
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import ec.uleam.fcvt.agromarket.data.auth.MicrosoftAuthClient
import ec.uleam.fcvt.agromarket.data.auth.MicrosoftCancelado
import ec.uleam.fcvt.agromarket.data.remote.AuthApi
import ec.uleam.fcvt.agromarket.data.remote.dto.MicrosoftLoginRequest
import ec.uleam.fcvt.agromarket.data.session.SessionRepository
import ec.uleam.fcvt.agromarket.util.mensajeApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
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

                // HAY QUE SOLTAR cargando TAMBIEN EN EL CAMINO BUENO, aunque
                // parezca que no hace falta porque la pantalla desaparece sola
                // al pasar la sesion a Activa. Este ViewModel NO muere con ella:
                // LoginScreen se dibuja en el `when` de MainActivity y no dentro
                // de un NavHost, asi que su hiltViewModel() cuelga del
                // ViewModelStore de la ACTIVITY y vive mientras viva la Activity.
                // Sin esta linea, el estado se quedaba en cargando para siempre y
                // al volver al login (al cerrar sesion, o tras un 401) reaparecia
                // la MISMA instancia con el boton deshabilitado: no se podia
                // volver a entrar sin matar la app. Se veia como una rueda girando
                // eternamente, que es lo que lo disfrazaba de "esta cargando".
                _estado.value = LoginUiState()
            } catch (e: MicrosoftCancelado) {
                _estado.value = LoginUiState()
            } catch (e: Exception) {
                // Si el backend rechaza la cuenta (403 por no ser de la ULEAM),
                // hay que soltarla en MSAL. Con account_mode SINGLE queda
                // cacheada, y el siguiente intento reutilizaria la misma sin
                // dejar elegir otra: el usuario se quedaria encerrado.
                microsoftAuthClient.cerrarSesionMicrosoft()
                _estado.value = LoginUiState(
                    error = e.mensajeApi(json, "No se pudo completar el inicio de sesión con Microsoft.")
                )
            }
        }
    }

    fun limpiarError() {
        _estado.value = _estado.value.copy(error = null)
    }
}