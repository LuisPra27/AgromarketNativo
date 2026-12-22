package ec.uleam.fcvt.agromarket.data.remote.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.math.BigDecimal

@Serializable
data class LoginResponse(
    val token: String,
    val usuario: UsuarioDto
)

@Serializable
data class UsuarioDto(
    val id: Int,
    val cedula: String? = null,
    @SerialName("nombre_completo") val nombreCompleto: String,
    // correo tiene valor por defecto desde el 22-dic-2026 porque este mismo DTO
    // describe DOS cosas: el usuario de la sesion, donde siempre viene, y el
    // cliente anidado dentro de un pedido, donde repartidor/disponibles lo
    // oculta a proposito (en el Tablero el viaje aun no se ha aceptado). Sin el
    // valor por defecto, kotlinx.serialization lanzaria al faltar la clave y la
    // pantalla del Tablero se caeria entera.
    val correo: String = "",
    val telefono: String? = null,
    val rol: String,
    @Serializable(with = FlexibleBigDecimalSerializer::class) val balance: BigDecimal,
    @SerialName("estado_repartidor") val estadoRepartidor: EstadoRepartidor = EstadoRepartidor.DESCONOCIDO,
    val facultad: String? = null
)

@Serializable
data class ApiErrorDto(
    val message: String? = null,
    val errors: Map<String, List<String>>? = null
)

@Serializable
data class MensajeDto(
    val message: String? = null
)
@Serializable
data class MicrosoftLoginRequest(
    @SerialName("access_token") val accessToken: String
)
@Serializable
data class CompletarPerfilRequest(
    val cedula: String,
    val telefono: String
)

@Serializable
data class PostularRepartidorRequest(
    val facultad: String
)

// Nullable porque limpiar al cerrar sesion manda null.
@Serializable
data class PushTokenRequest(
    @SerialName("fcm_token") val token: String?
)