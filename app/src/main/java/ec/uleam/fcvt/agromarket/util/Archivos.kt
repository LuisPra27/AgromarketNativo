package ec.uleam.fcvt.agromarket.util

import android.content.Context
import android.net.Uri
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.asRequestBody
import java.io.File

// Copia lo que apunta el Uri a un archivo temporal y lo envuelve como parte multipart.
fun Context.comoParteDeArchivo(uri: Uri, nombreCampo: String): MultipartBody.Part {
    val tipo = contentResolver.getType(uri) ?: "image/jpeg"
    val extension = when (tipo) {
        "image/png" -> "png"
        "application/pdf" -> "pdf"
        else -> "jpg"
    }

    val archivo = File.createTempFile("comprobante_", ".$extension", cacheDir)

    val entrada = contentResolver.openInputStream(uri)
        ?: error("No se pudo leer el archivo seleccionado.")
    entrada.use { origen ->
        archivo.outputStream().use { destino -> origen.copyTo(destino) }
    }

    return MultipartBody.Part.createFormData(
        nombreCampo,
        archivo.name,
        archivo.asRequestBody(tipo.toMediaType())
    )
}