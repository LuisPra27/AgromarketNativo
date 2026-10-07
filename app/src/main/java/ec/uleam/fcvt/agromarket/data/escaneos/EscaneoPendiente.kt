package ec.uleam.fcvt.agromarket.data.escaneos

import kotlinx.serialization.Serializable

@Serializable
data class EscaneoPendiente(
    val pedidoId: Int,
    val codigoQr: String,
    val creadoEn: Long = System.currentTimeMillis()
)