package ec.uleam.fcvt.agromarket.data.session

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import ec.uleam.fcvt.agromarket.data.carrito.CarritoRepository
import ec.uleam.fcvt.agromarket.data.push.PushTokenRepository
import ec.uleam.fcvt.agromarket.data.realtime.EventoRealtime
import ec.uleam.fcvt.agromarket.data.realtime.RealtimeClient
import ec.uleam.fcvt.agromarket.data.remote.AuthApi
import ec.uleam.fcvt.agromarket.data.remote.dto.UsuarioDto
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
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
    private val carritoRepository: CarritoRepository,
    private val pushTokenRepository: PushTokenRepository,
    private val realtimeClient: RealtimeClient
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
        // Equivale al registro de push que el Expo hacia desde AuthContext.
        // Aqui y no en la UI: asi tambien se registra cuando la app arranca
        // con una sesion ya guardada, sin que ninguna pantalla intervenga.
        // distinctUntilChanged sobre el id evita remandarlo en cada
        // actualizarUsuario (refrescar perfil, postular a repartidor...).
        alcance.launch {
            estado
                .map { (it as? EstadoSesion.Activa)?.usuario?.id }
                .distinctUntilChanged()
                .collect { id ->
                    if (id != null) {
                        pushTokenRepository.registrar(id)
                        // El WebSocket vive mientras hay sesion: necesita el id
                        // para suscribirse al canal privado usuario.{id}.
                        realtimeClient.conectar(id)
                    } else {
                        realtimeClient.desconectar()
                    }
                }
        }
        // Cuando el admin resuelve la postulacion, el usuario en memoria se
        // queda viejo: su estado_repartidor es lo que decide si existe el modo
        // repartidor. Refrescarlo hace que el Perfil y el acceso al modo
        // cambien sin que el usuario toque nada.
        alcance.launch {
            realtimeClient.eventos.collect { evento ->
                when (evento) {
                    EventoRealtime.RepartidorAprobado,
                    EventoRealtime.RepartidorRechazado -> refrescarUsuario()

                    // El balance vive en el usuario de la sesion, asi que
                    // refrescarlo actualiza a la vez el Perfil y la Billetera
                    // sin que ninguna pantalla tenga que pedir nada. Es lo que
                    // hace que un pago hecho en Filament se vea al instante.
                    is EventoRealtime.BalanceActualizado -> refrescarUsuario()
                    // Los pedidos listos los escucha el Tablero, no la sesion.
                    is EventoRealtime.PedidoListoParaDelivery -> Unit
                }
            }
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
        // Este orden importa y es el que el Expo hacia mal: primero soltar el
        // token push (el Bearer todavia vale), despues logout, al final
        // limpiar local. Al reves, el servidor seguiria mandando avisos de
        // este usuario a este telefono.
        pushTokenRepository.limpiarEnServidor()
        runCatching { authApi.logout() }
        limpiarLocal()
    }

    private suspend fun limpiarLocal() {
        pushTokenRepository.olvidarLocal()
        carritoRepository.vaciar()
        tokenHolder.actualizar(null)
        context.dataStore.edit { it.clear() }
        _estado.value = EstadoSesion.SinSesion
    }

    private fun estadoPara(usuario: UsuarioDto): EstadoSesion =
        if (usuario.cedula.isNullOrBlank()) EstadoSesion.PerfilIncompleto(usuario)
        else EstadoSesion.Activa(usuario)
}