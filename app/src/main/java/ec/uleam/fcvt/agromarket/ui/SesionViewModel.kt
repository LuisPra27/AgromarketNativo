package ec.uleam.fcvt.agromarket.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import ec.uleam.fcvt.agromarket.data.auth.MicrosoftAuthClient
import ec.uleam.fcvt.agromarket.data.session.EstadoSesion
import ec.uleam.fcvt.agromarket.data.session.SessionRepository
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SesionViewModel @Inject constructor(
    private val sessionRepository: SessionRepository,
    private val microsoftAuthClient: MicrosoftAuthClient
) : ViewModel() {

    val estado: StateFlow<EstadoSesion> = sessionRepository.estado

    fun cerrarSesion() {
        viewModelScope.launch {
            sessionRepository.cerrarSesion()
            microsoftAuthClient.cerrarSesionMicrosoft()
        }
    }
}