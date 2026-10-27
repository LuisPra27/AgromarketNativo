package ec.uleam.fcvt.agromarket.data.remote

import ec.uleam.fcvt.agromarket.data.remote.dto.CompletarPerfilRequest
import ec.uleam.fcvt.agromarket.data.remote.dto.LoginRequest
import ec.uleam.fcvt.agromarket.data.remote.dto.LoginResponse
import ec.uleam.fcvt.agromarket.data.remote.dto.MensajeDto
import ec.uleam.fcvt.agromarket.data.remote.dto.MicrosoftLoginRequest
import ec.uleam.fcvt.agromarket.data.remote.dto.PostularRepartidorRequest
import ec.uleam.fcvt.agromarket.data.remote.dto.PushTokenRequest
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import ec.uleam.fcvt.agromarket.data.remote.dto.UsuarioDto
import ec.uleam.fcvt.agromarket.data.remote.dto.UsuarioResponse

interface AuthApi {

    @POST("auth/login")
    suspend fun login(@Body request: LoginRequest): LoginResponse

    @GET("auth/me")
    suspend fun me(): UsuarioDto

    @POST("auth/logout")
    suspend fun logout(): MensajeDto

    @POST("auth/microsoft")
    suspend fun microsoft(@Body request: MicrosoftLoginRequest): LoginResponse

    @POST("auth/completar-perfil")
    suspend fun completarPerfil(@Body request: CompletarPerfilRequest): UsuarioResponse

    @GET("facultades")
    suspend fun facultades(): List<String>
    @POST("auth/postular-repartidor")
    suspend fun postularRepartidor(@Body request: PostularRepartidorRequest): UsuarioResponse

    @POST("auth/push-token")
    suspend fun registrarPushToken(@Body request: PushTokenRequest): MensajeDto
}
