package ec.uleam.fcvt.agromarket.util

import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel

// Genera el QR como imagen. Devuelve null si el contenido no se puede codificar.
// Negro y blanco puros a propósito: un QR de color baja el contraste y cuesta más escanear.
fun generarQr(contenido: String, tamanio: Int = 512): ImageBitmap? = runCatching {
    val matriz = QRCodeWriter().encode(
        contenido,
        BarcodeFormat.QR_CODE,
        tamanio,
        tamanio,
        mapOf(
            // Nivel M: el código se recupera de un 15% dañado (pantalla rayada, poco brillo).
            EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M,
            // Sin "zona tranquila" alrededor, muchos escáneres no detectan el código.
            EncodeHintType.MARGIN to 1
        )
    )

    val pixeles = IntArray(tamanio * tamanio)
    for (y in 0 until tamanio) {
        val inicioFila = y * tamanio
        for (x in 0 until tamanio) {
            pixeles[inicioFila + x] = if (matriz[x, y]) Color.BLACK else Color.WHITE
        }
    }

    Bitmap.createBitmap(tamanio, tamanio, Bitmap.Config.ARGB_8888)
        .apply { setPixels(pixeles, 0, tamanio, 0, 0, tamanio, tamanio) }
        .asImageBitmap()
}.getOrNull()
