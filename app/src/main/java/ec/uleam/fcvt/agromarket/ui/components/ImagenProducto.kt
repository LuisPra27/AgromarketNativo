package ec.uleam.fcvt.agromarket.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import ec.uleam.fcvt.agromarket.R
import ec.uleam.fcvt.agromarket.util.urlArchivo

// Un solo sitio decide cómo se ve un producto sin foto, o con una foto rota.
@Composable
fun ImagenProducto(
    imagenUrl: String?,
    descripcion: String,
    modifier: Modifier = Modifier
) {
    val url = urlArchivo(imagenUrl)

    // Se reinicia si cambia la url: en una lista reciclada, el fallo de un
    // producto no debe heredarlo el siguiente.
    var fallo by remember(url) { mutableStateOf(false) }

    if (url == null || fallo) {
        val contexto = LocalContext.current

        // El logo se pide a Coil con un tamaño pequeño: el PNG original es de
        // 1076 px y decodificarlo entero costaría unos 4,6 MB de memoria para
        // un hueco de 80 dp.
        val logo = remember(contexto) {
            ImageRequest.Builder(contexto)
                .data(R.drawable.logo)
                .size(240)
                .build()
        }

        Box(
            modifier = modifier.background(MaterialTheme.colorScheme.surface),
            contentAlignment = Alignment.Center
        ) {
            AsyncImage(
                model = logo,
                contentDescription = "Producto sin foto",
                contentScale = ContentScale.Fit,
                alpha = 0.55f,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(6.dp)
            )
        }
    } else {
        AsyncImage(
            model = url,
            contentDescription = descripcion,
            contentScale = ContentScale.Crop,
            onError = { fallo = true },
            modifier = modifier
        )
    }
}
