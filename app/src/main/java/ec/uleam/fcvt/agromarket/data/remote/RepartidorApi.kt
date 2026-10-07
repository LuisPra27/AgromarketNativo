package ec.uleam.fcvt.agromarket.data.remote

import ec.uleam.fcvt.agromarket.data.remote.dto.AceptarViajeResponse
import ec.uleam.fcvt.agromarket.data.remote.dto.CompletarEntregaRequest
import ec.uleam.fcvt.agromarket.data.remote.dto.LiquidacionDto
import ec.uleam.fcvt.agromarket.data.remote.dto.MensajeDto
import ec.uleam.fcvt.agromarket.data.remote.dto.PedidoDto
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Path

interface RepartidorApi {

    @GET("repartidor/disponibles")
    suspend fun disponibles(): List<PedidoDto>

    // Devuelve null literal cuando no hay viaje en curso, no un 404.
    @GET("repartidor/viaje-actual")
    suspend fun viajeActual(): PedidoDto?

    @GET("repartidor/mis-liquidaciones")
    suspend fun misLiquidaciones(): List<LiquidacionDto>

    @POST("repartidor/{pedidoId}/accept")
    suspend fun aceptar(@Path("pedidoId") pedidoId: Int): AceptarViajeResponse

    @POST("repartidor/{pedidoId}/complete")
    suspend fun completar(
        @Path("pedidoId") pedidoId: Int,
        @Body request: CompletarEntregaRequest
    ): MensajeDto
}