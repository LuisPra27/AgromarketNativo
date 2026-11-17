package ec.uleam.fcvt.agromarket.data.remote

import ec.uleam.fcvt.agromarket.data.remote.dto.AceptarViajeResponse
import ec.uleam.fcvt.agromarket.data.remote.dto.CompletarEntregaRequest
import ec.uleam.fcvt.agromarket.data.remote.dto.LiquidacionDto
import ec.uleam.fcvt.agromarket.data.remote.dto.MensajeDto
import ec.uleam.fcvt.agromarket.data.remote.dto.PedidoDto
import ec.uleam.fcvt.agromarket.data.remote.dto.SolicitarCancelacionRequest
import retrofit2.HttpException
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Path

interface RepartidorApi {

    @GET("repartidor/disponibles")
    suspend fun disponibles(): List<PedidoDto>

    // Cuando no hay viaje en curso el backend responde 204 SIN cuerpo.
    //
    // Se recibe como Response<PedidoDto> y NO como PedidoDto? porque Retrofit
    // no sabe leer la nulabilidad de Kotlin en una funcion suspend: ve el
    // cuerpo vacio del 204 y lanza, aunque el tipo admita nulos. Con Response
    // la ausencia de cuerpo es un dato, no una excepcion. Ojo: Response NO
    // lanza en los errores HTTP, asi que hay que mirar isSuccessful a mano
    // (lo hace la extension viajeActualONulo de RepartidorApi).
    @GET("repartidor/viaje-actual")
    suspend fun viajeActual(): Response<PedidoDto>

    // Solo los viajes ENTREGADOS. Cada uno trae liquidacion_id, que dice si
    // ya se cobro: null = pendiente de cobro.
    @GET("repartidor/mis-viajes")
    suspend fun misViajes(): List<PedidoDto>

    @GET("repartidor/mis-liquidaciones")
    suspend fun misLiquidaciones(): List<LiquidacionDto>

    @POST("repartidor/{pedidoId}/accept")
    suspend fun aceptar(@Path("pedidoId") pedidoId: Int): AceptarViajeResponse

    @POST("repartidor/{pedidoId}/complete")
    suspend fun completar(
        @Path("pedidoId") pedidoId: Int,
        @Body request: CompletarEntregaRequest
    ): MensajeDto

    // NO suelta el viaje: deja constancia de la solicitud y su motivo. El
    // pedido vuelve al tablero cuando el administrador la acepta en Filament,
    // que es el momento en que la mercancia esta de vuelta en el local.
    @POST("repartidor/{pedidoId}/solicitar-cancelacion")
    suspend fun solicitarCancelacion(
        @Path("pedidoId") pedidoId: Int,
        @Body request: SolicitarCancelacionRequest
    ): AceptarViajeResponse
}

// El pedido en curso, o null si no hay ninguno. Centraliza el 204 en un solo
// sitio para que las pantallas no tengan que saber nada de codigos HTTP, y
// mantiene el comportamiento de antes ante un error de verdad: lanzar.
suspend fun RepartidorApi.viajeActualONulo(): PedidoDto? {
    val respuesta = viajeActual()
    if (!respuesta.isSuccessful) throw HttpException(respuesta)
    return respuesta.body()
}