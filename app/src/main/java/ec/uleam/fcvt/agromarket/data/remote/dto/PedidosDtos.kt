package ec.uleam.fcvt.agromarket.data.remote.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.math.BigDecimal

@Serializable
data class DetallePedidoDto(
    val id: Int,
    @SerialName("producto_id") val productoId: Int,
    val cantidad: Int,
    @Serializable(with = FlexibleBigDecimalSerializer::class)
    @SerialName("precio_unitario") val precioUnitario: BigDecimal,
    @Serializable(with = FlexibleBigDecimalSerializer::class)
    val subtotal: BigDecimal,
    val producto: ProductoDto? = null
)

@Serializable
data class PedidoDto(
    val id: Int,
    @SerialName("numero_orden_cliente") val numeroOrden: Int? = null,
    @SerialName("repartidor_id") val repartidorId: Int? = null,
    // El pago que cubrio este viaje, null mientras el repartidor no haya
    // cobrado por el. Lo sella el administrador al liquidar el balance, y es
    // lo que permite partir el historial de la billetera en dos listas.
    @SerialName("liquidacion_id") val liquidacionId: Int? = null,
    @Serializable(with = FlexibleBigDecimalSerializer::class)
    val total: BigDecimal,
    @SerialName("metodo_entrega") val metodoEntrega: MetodoEntrega = MetodoEntrega.DESCONOCIDO,
    val estado: EstadoPedido = EstadoPedido.DESCONOCIDO,
    @SerialName("comprobante_pago_url") val comprobanteUrl: String? = null,
    @SerialName("codigo_qr_hash") val codigoQrHash: String? = null,
    @SerialName("punto_encuentro") val puntoEncuentro: String? = null,
    @Serializable(with = FlexibleBigDecimalNullableSerializer::class)
    @SerialName("pin_x") val pinX: BigDecimal? = null,
    @Serializable(with = FlexibleBigDecimalNullableSerializer::class)
    @SerialName("pin_y") val pinY: BigDecimal? = null,
    @SerialName("motivo_cancelacion") val motivoCancelacion: String? = null,
    // Solicitud del repartidor para devolver el viaje. Mientras esta pendiente
    // el pedido SIGUE en_camino y a su nombre: quien lo devuelve al tablero es
    // el administrador, cuando recibe la mercancia de vuelta.
    @SerialName("devolucion_motivo") val devolucionMotivo: String? = null,
    @SerialName("devolucion_solicitada_en") val devolucionSolicitadaEn: String? = null,
    @SerialName("created_at") val creadoEn: String? = null,
    @SerialName("updated_at") val actualizadoEn: String? = null,
    val detalles: List<DetallePedidoDto> = emptyList(),
    val cliente: UsuarioDto? = null,
    val repartidor: UsuarioDto? = null
)

@Serializable
data class ConfiguracionesPublicasDto(
    @SerialName("cuenta_banco") val banco: String? = null,
    @SerialName("cuenta_tipo") val tipoCuenta: String? = null,
    @SerialName("cuenta_numero") val numeroCuenta: String? = null,
    @SerialName("cuenta_titular") val titular: String? = null,
    @SerialName("cuenta_cedula") val cedulaTitular: String? = null,
    @Serializable(with = FlexibleBigDecimalNullableSerializer::class)
    @SerialName("costo_delivery") val costoDelivery: BigDecimal? = null,
    @Serializable(with = FlexibleBigDecimalNullableSerializer::class)
    @SerialName("incentivo_repartidor") val incentivoRepartidor: BigDecimal? = null

)

@Serializable
data class CrearPedidoResponse(
    val message: String? = null,
    val pedido: PedidoDto
)