package ec.uleam.fcvt.agromarket.util

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.math.BigDecimal
import java.math.RoundingMode

// Un campo de texto dentro de un formulario multipart.
fun String.comoParte(): RequestBody = toRequestBody("text/plain".toMediaType())

// Un porcentaje del mapa (pin_x / pin_y) listo para enviar: dos decimales,
// que es lo que el backend guarda. Sin esto se mandaba el toString() del
// Float, con su ruido de coma flotante.
fun Float.comoPorcentaje(): String =
    BigDecimal(toDouble()).setScale(2, RoundingMode.HALF_UP).toPlainString()