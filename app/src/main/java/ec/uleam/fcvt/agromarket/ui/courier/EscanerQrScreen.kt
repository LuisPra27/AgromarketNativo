package ec.uleam.fcvt.agromarket.ui.courier

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.camera.core.CameraSelector
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.lifecycle.awaitInstance
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.google.mlkit.vision.barcode.BarcodeScanner
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import java.util.concurrent.Executors

@Composable
fun EscanerQrScreen(
    onIrABilletera: () -> Unit,
    viewModel: EscanerQrViewModel = hiltViewModel()
) {

    val estado by viewModel.estado.collectAsStateWithLifecycle()
    val contexto = LocalContext.current

    var permisoConcedido by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(contexto, Manifest.permission.CAMERA) ==
                    PackageManager.PERMISSION_GRANTED
        )
    }

    val pedirPermiso = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { concedido -> permisoConcedido = concedido }

    LaunchedEffect(Unit) {
        if (!permisoConcedido) pedirPermiso.launch(Manifest.permission.CAMERA)
    }

    if (!permisoConcedido) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = "Necesitamos la cámara para escanear el código QR del cliente.",
                textAlign = TextAlign.Center
            )
            Button(
                onClick = { pedirPermiso.launch(Manifest.permission.CAMERA) },
                modifier = Modifier.padding(top = 16.dp)
            ) { Text("Dar permiso") }
        }
        return
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    val vistaPrevia = remember { PreviewView(contexto) }
    val ejecutor = remember { Executors.newSingleThreadExecutor() }
    val lector = remember {
        BarcodeScanning.getClient(
            BarcodeScannerOptions.Builder()
                .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
                .build()
        )
    }

    DisposableEffect(Unit) {
        onDispose {
            ejecutor.shutdown()
            lector.close()
        }
    }

    LaunchedEffect(Unit) {
        val proveedor = ProcessCameraProvider.awaitInstance(contexto)

        val previsualizacion = Preview.Builder().build().also {
            it.surfaceProvider = vistaPrevia.surfaceProvider
        }

        val analisis = ImageAnalysis.Builder()
            // Si el análisis no da abasto, se descartan fotogramas en vez de
            // acumularlos: solo interesa el más reciente.
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .build()
            .also { it.setAnalyzer(ejecutor) { imagen -> analizar(imagen, lector, viewModel::procesarCodigo) } }

        proveedor.unbindAll()
        proveedor.bindToLifecycle(
            lifecycleOwner,
            CameraSelector.DEFAULT_BACK_CAMERA,
            previsualizacion,
            analisis
        )
    }

    Box(modifier = Modifier.fillMaxSize()) {
        AndroidView(factory = { vistaPrevia }, modifier = Modifier.fillMaxSize())

        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.45f))
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = if (estado.procesando) "Procesando..." else "Apunta al código QR del cliente",
                color = Color.White,
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center
            )

            Box(
                modifier = Modifier
                    .padding(vertical = 24.dp)
                    .size(250.dp)
                    .border(3.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(16.dp)),
                contentAlignment = Alignment.Center
            ) {
                if (estado.procesando) {
                    CircularProgressIndicator(color = Color.White)
                }
            }

            if (estado.pendientes > 0) {
                Text(
                    text = "${estado.pendientes} entrega(s) guardada(s) sin conexión. " +
                            "Se enviarán solas al recuperar la red.",
                    color = Color.White,
                    style = MaterialTheme.typography.bodySmall,
                    textAlign = TextAlign.Center
                )
            }
        }
    }

    estado.resultado?.let { resultado ->
        val (titulo, texto) = when (resultado) {
            is ResultadoEscaneo.Entregado -> "✅ Entrega confirmada" to resultado.mensaje
            ResultadoEscaneo.GuardadoSinRed ->
                "📴 Sin conexión" to "La entrega se guardó y se enviará sola cuando vuelva la red."
            is ResultadoEscaneo.Error -> "No se pudo confirmar" to resultado.mensaje
        }

        // El boton depende del desenlace. Antes los tres decian "Escanear
        // otro", y tras una entrega correcta eso no significaba nada: el
        // repartidor acaba de terminar su viaje y no tiene otro QR que leer.
        // Ahora la entrega lleva a la billetera, que es donde se ve el
        // incentivo recien acreditado; "escanear otro" solo se ofrece cuando
        // el escaneo fallo, que es el unico caso en que hay algo que repetir.
        AlertDialog(
            onDismissRequest = viewModel::listoParaOtro,
            title = { Text(titulo) },
            text = { Text(texto) },
            confirmButton = {
                when (resultado) {
                    is ResultadoEscaneo.Entregado -> TextButton(
                        onClick = {
                            viewModel.listoParaOtro()
                            onIrABilletera()
                        }
                    ) { Text("Ir a mi billetera") }

                    ResultadoEscaneo.GuardadoSinRed ->
                        TextButton(onClick = viewModel::listoParaOtro) { Text("Entendido") }

                    is ResultadoEscaneo.Error ->
                        TextButton(onClick = viewModel::listoParaOtro) { Text("Escanear otro") }
                }
            }
        )
    }
}

@OptIn(ExperimentalGetImage::class)
private fun analizar(
    proxy: ImageProxy,
    lector: BarcodeScanner,
    onCodigo: (String) -> Unit
) {
    val imagen = proxy.image
    if (imagen == null) {
        proxy.close()
        return
    }

    lector.process(InputImage.fromMediaImage(imagen, proxy.imageInfo.rotationDegrees))
        .addOnSuccessListener { codigos ->
            codigos.firstNotNullOfOrNull { it.rawValue }?.let(onCodigo)
        }
        // Pase lo que pase hay que cerrar el proxy, o la cámara se congela
        // al quedarse sin buffers libres.
        .addOnCompleteListener { proxy.close() }
}