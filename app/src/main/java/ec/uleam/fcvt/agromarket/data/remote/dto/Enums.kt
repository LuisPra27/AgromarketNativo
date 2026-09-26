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