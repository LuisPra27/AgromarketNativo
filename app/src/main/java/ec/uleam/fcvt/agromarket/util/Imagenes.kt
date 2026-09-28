package ec.uleam.fcvt.agromarket.util

import ec.uleam.fcvt.agromarket.BuildConfig

// Las imágenes se sirven fuera de /api: {host}/archivos/{nombre}
fun urlArchivo(nombre: String?): String? =
    nombre?.takeIf { it.isNotBlank() }?.let { "${BuildConfig.API_HOST}/archivos/$it" }