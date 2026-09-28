package ec.uleam.fcvt.agromarket.data.remote

import ec.uleam.fcvt.agromarket.data.remote.dto.ConfiguracionesPublicasDto
import ec.uleam.fcvt.agromarket.data.remote.dto.CrearPedidoResponse
import ec.uleam.fcvt.agromarket.data.remote.dto.PedidoDto
import okhttp3.MultipartBody
import okhttp3.RequestBody
import retrofit2.http.GET
import retrofit2.http.Multipart
import retrofit2.http.POST
import retrofit2.http.Part
import retrofit2.http.PartMap
import retrofit2.http.Path

interface PedidoApi {

    @GET("pedidos")
    suspend fun pedidos(): List<PedidoDto>

    @GET("pedidos/{id}")
    suspend fun pedido(@Path("id") id: Int): PedidoDto

    @GET("configuraciones/publicas")
    suspend fun configuracionesPublicas(): ConfiguracionesPublicasDto

    @Multipart
    @POST("pedidos")
    suspend fun crearPedido(
        @Part("metodo_entrega") metodoEntrega: RequestBody,
        @Part comprobante: MultipartBody.Part,
        @PartMap items: Map<String, @JvmSuppressWildcards RequestBody>,
        @Part("punto_encuentro") puntoEncuentro: RequestBody? = null,
        @Part("pin_x") pinX: RequestBody? = null,
        @Part("pin_y") pinY: RequestBody? = null
    ): CrearPedidoResponse
}