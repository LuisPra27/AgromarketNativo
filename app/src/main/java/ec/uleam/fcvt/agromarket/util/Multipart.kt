package ec.uleam.fcvt.agromarket.util

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody

// Un campo de texto dentro de un formulario multipart.
fun String.comoParte(): RequestBody = toRequestBody("text/plain".toMediaType())