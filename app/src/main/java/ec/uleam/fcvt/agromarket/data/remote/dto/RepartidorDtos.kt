package ec.uleam.fcvt.agromarket.data.remote.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.math.BigDecimal

@Serializable
data class AceptarViajeResponse(
    val message: String? = null,
    val pedido: PedidoDto
)

@Serializable
data class CompletarEntregaRequest(
    @SerialName("codigo_qr") val codigoQr: String
)

@Serializable
data class LiquidacionDto(
    val id: Int,
    @Serializable(with = FlexibleBigDecimalSerializer::class)
    @SerialName("monto_pagado") val montoPagado: BigDecimal,
    val observaciones: String? = null,
    @SerialName("created_at") val creadoEn: String? = null
)