package ec.uleam.fcvt.agromarket.util

import ec.uleam.fcvt.agromarket.data.remote.dto.ApiErrorDto
import kotlinx.serialization.json.Json
import retrofit2.HttpException
import java.io.IOException

// Traduce una excepción de red a un mensaje que se le pueda enseñar al usuario.
fun Throwable.mensajeApi(
    json: Json,
    porDefecto: String = "Ocurrió un error inesperado."
): String = when (this) {

    is HttpException -> {
        val cuerpo = runCatching { response()?.errorBody()?.string() }.getOrNull()
        val error = cuerpo?.let {
            runCatching { json.decodeFromString<ApiErrorDto>(it) }.getOrNull()
        }
        error?.errors?.values?.firstOrNull()?.firstOrNull()
            ?: error?.message
            ?: porDefecto
    }

    is IOException -> "Sin conexión con el servidor."

    else -> porDefecto
}