package ec.uleam.fcvt.agromarket.ui.components

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Place
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import android.graphics.Bitmap
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.bitmapConfig
import ec.uleam.fcvt.agromarket.R
import kotlin.math.roundToInt

// Proporción real de la imagen del campus: 3778 x 3191 px.
// Al reemplazar el mapa hay que actualizar esta constante con sus medidas.
private const val RELACION_MAPA = 3778f / 3191f

// Coil decodifica al tamaño en que se dibuja (el ancho de la pantalla), y eso se ve
// borroso al hacer zoom. Pedimos una decodificación más grande a propósito.
// 2400 x 2027 en RGB_565 (2 bytes por píxel) son ~9,7 MB; en ARGB_8888 serían ~19,5.
private const val ANCHO_DECODIFICADO = 2400

@Composable
fun MapaCampus(
    pinX: Float?,
    pinY: Float?,
    // null = solo lectura: se ve el pin y se puede hacer zoom, pero no se mueve.
    onPinCambiado: ((Float, Float) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    var escala by remember { mutableFloatStateOf(1f) }
    var desplazamiento by remember { mutableStateOf(Offset.Zero) }
    var tamanio by remember { mutableStateOf(IntSize.Zero) }

    val contexto = LocalContext.current
    val peticionMapa = remember(contexto) {
        ImageRequest.Builder(contexto)
            .data(R.drawable.mapa_campus)
            .size(ANCHO_DECODIFICADO, (ANCHO_DECODIFICADO / RELACION_MAPA).roundToInt())
            .bitmapConfig(Bitmap.Config.RGB_565)
            .build()
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(RELACION_MAPA)
            .clip(RoundedCornerShape(12.dp))
            .onSizeChanged { tamanio = it }
            .pointerInput(Unit) {
                detectTransformGestures { _, arrastre, zoom, _ ->
                    escala = (escala * zoom).coerceIn(1f, 4f)
                    val maximoX = tamanio.width * (escala - 1f) / 2f
                    val maximoY = tamanio.height * (escala - 1f) / 2f
                    desplazamiento = Offset(
                        x = (desplazamiento.x + arrastre.x).coerceIn(-maximoX, maximoX),
                        y = (desplazamiento.y + arrastre.y).coerceIn(-maximoY, maximoY)
                    )
                }
            }
            .then(
                if (onPinCambiado == null) {
                    Modifier
                } else {
                    Modifier.pointerInput(tamanio, escala, desplazamiento) {
                        detectTapGestures { punto ->
                            if (tamanio.width == 0 || tamanio.height == 0) return@detectTapGestures

                            val centro = Offset(tamanio.width / 2f, tamanio.height / 2f)
                            val enContenido = (punto - centro - desplazamiento) / escala + centro

                            val x = (enContenido.x / tamanio.width * 100f).coerceIn(0f, 100f)
                            val y = (enContenido.y / tamanio.height * 100f).coerceIn(0f, 100f)

                            onPinCambiado(
                                (x * 10f).roundToInt() / 10f,
                                (y * 10f).roundToInt() / 10f
                            )
                        }
                    }
                }
            )
    ) {
        AsyncImage(
            model = peticionMapa,
            contentDescription = "Mapa del campus",
            contentScale = ContentScale.FillBounds,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = escala
                    scaleY = escala
                    translationX = desplazamiento.x
                    translationY = desplazamiento.y
                }
        )

        if (pinX != null && pinY != null && tamanio.width > 0) {
            val x = (pinX / 100f * tamanio.width - tamanio.width / 2f) * escala +
                    tamanio.width / 2f + desplazamiento.x
            val y = (pinY / 100f * tamanio.height - tamanio.height / 2f) * escala +
                    tamanio.height / 2f + desplazamiento.y

            Icon(
                imageVector = Icons.Default.Place,
                contentDescription = "Tu ubicación",
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier
                    .size(32.dp)
                    .offset {
                        IntOffset(
                            x = (x - 16.dp.toPx()).roundToInt(),
                            y = (y - 32.dp.toPx()).roundToInt()
                        )
                    }
            )
        }
    }
}