package ec.uleam.fcvt.agromarket.data.remote.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.math.BigDecimal

@Serializable
data class LoginRequest(
    val correo: String,
    val clave: String
)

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
    val correo: String,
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
)@Serializable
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
data class UsuarioResponse(
    val usuario: UsuarioDto
)

@Serializable
data class PostularRepartidorRequest(
    val facultad: String
)

// La clave sigue siendo expo_push_token porque es el nombre de la columna en
// la BD y de lo que valida el backend. Renombrarla exigiria migracion y tocar
// Usuario.php, tres Resource de Filament y el servicio de envio: ningun
// beneficio funcional. Lo que viaja dentro ya es un token de FCM.
// Nullable porque limpiar al cerrar sesion manda null.
@Serializable
data class PushTokenRequest(
    @SerialName("expo_push_token") val token: String?
)