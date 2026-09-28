package ec.uleam.fcvt.agromarket.data.session

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import ec.uleam.fcvt.agromarket.data.carrito.CarritoRepository
import ec.uleam.fcvt.agromarket.data.remote.AuthApi
import ec.uleam.fcvt.agromarket.data.remote.dto.UsuarioDto
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

private val Context.dataStore by preferencesDataStore(name = "sesion")

@Singleton
class SessionRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val json: Json,
    private val tokenHolder: TokenHolder,
    private val sessionEvents: SessionEvents,
    private val authApi: AuthApi,
    private val carritoRepository: CarritoRepository
) {

    private val claveToken = stringPreferencesKey("token")
    private val claveUsuario = stringPreferencesKey("usuario")

    private val alcance = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _estado = MutableStateFlow<EstadoSesion>(EstadoSesion.Cargando)
    val estado: StateFlow<EstadoSesion> = _estado.asStateFlow()

    init {
        alcance.launch { cargarSesion() }
        alcance.launch {
            sessionEvents.sesionExpirada.collect { limpiarLocal() }
        }
    }

    private suspend fun cargarSesion() {
        val preferencias = context.dataStore.data.first()
        val token = preferencias[claveToken]
        val usuarioGuardado = preferencias[claveUsuario]

        if (token == null || usuarioGuardado == null) {
            _estado.value = EstadoSesion.SinSesion
            return
        }

        val usuario = runCatching { json.decodeFromString<UsuarioDto>(usuarioGuardado) }.getOrNull()
        if (usuario == null) {
            limpiarLocal()
            return
        }

        tokenHolder.actualizar(token)
        _estado.value = estadoPara(usuario)
    }

    suspend fun iniciarSesion(token: String, usuario: UsuarioDto) {
        tokenHolder.actualizar(token)
        context.dataStore.edit {
            it[claveToken] = token
            it[claveUsuario] = json.encodeToString(usuario)
        }
        _estado.value = estadoPara(usuario)
    }

    suspend fun actualizarUsuario(usuario: UsuarioDto) {
        context.dataStore.edit { it[claveUsuario] = json.encodeToString(usuario) }
        _estado.value = estadoPara(usuario)
    }

    suspend fun refrescarUsuario(): UsuarioDto? =
        runCatching { authApi.me() }
            .onSuccess { actualizarUsuario(it) }
            .getOrNull()

    suspend fun cerrarSesion() {
        runCatching { authApi.logout() }
        limpiarLocal()
    }

    private suspend fun limpiarLocal() {
        carritoRepository.vaciar()
        tokenHolder.actualizar(null)
        context.dataStore.edit { it.clear() }
        _estado.value = EstadoSesion.SinSesion
    }

    private fun estadoPara(usuario: UsuarioDto): EstadoSesion =
        if (usuario.cedula.isNullOrBlank()) EstadoSesion.PerfilIncompleto(usuario)
        else EstadoSesion.Activa(usuario)
}