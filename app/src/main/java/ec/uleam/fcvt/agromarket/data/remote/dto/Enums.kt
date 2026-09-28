package ec.uleam.fcvt.agromarket.data.remote.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class EstadoRepartidor {
    @SerialName("no_postulado") NO_POSTULADO,
    @SerialName("pendiente") PENDIENTE,
    @SerialName("aprobado") APROBADO,
    @SerialName("rechazado") RECHAZADO, DESCONOCIDO
}

@Serializable
enum class EstadoPedido {
    @SerialName("pendiente_pago") PENDIENTE_PAGO,
    @SerialName("pendiente_validacion") PENDIENTE_VALIDACION,
    @SerialName("rechazado") RECHAZADO,
    @SerialName("preparando") PREPARANDO,
    @SerialName("listo_para_delivery") LISTO_PARA_DELIVERY,
    @SerialName("en_camino") EN_CAMINO,
    @SerialName("entregado") ENTREGADO,
    @SerialName("cancelado") CANCELADO,
    DESCONOCIDO
}

@Serializable
enum class MetodoEntrega {
    @SerialName("retiro") RETIRO,
    @SerialName("delivery") DELIVERY,
    DESCONOCIDO
}