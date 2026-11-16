package ec.uleam.fcvt.agromarket.ui.client

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ec.uleam.fcvt.agromarket.ui.theme.coloresCabeceraCliente
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import ec.uleam.fcvt.agromarket.data.remote.dto.MetodoEntrega
import ec.uleam.fcvt.agromarket.ui.components.MapaCampus
import ec.uleam.fcvt.agromarket.util.aDinero

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CheckoutScreen(
    onAtras: () -> Unit,
    onPedidoCreado: () -> Unit,
    viewModel: CheckoutViewModel = hiltViewModel()
) {
    val estado by viewModel.estado.collectAsStateWithLifecycle()
    val items by viewModel.items.collectAsStateWithLifecycle()
    val total by viewModel.total.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    val selectorImagen = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri -> viewModel.cambiarComprobante(uri) }

    LaunchedEffect(estado.error) {
        estado.error?.let { mensaje ->
            snackbarHostState.showSnackbar(mensaje)
            viewModel.limpiarError()
        }
    }

    LaunchedEffect(estado.pedidoCreadoId) {
        if (estado.pedidoCreadoId != null) {
            onPedidoCreado()
            viewModel.navegacionConsumida()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Finalizar pedido") },
                navigationIcon = {
                    IconButton(onClick = onAtras) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Atrás")
                    }
                },
                colors = coloresCabeceraCliente()
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        // Scaffold ANIDADO dentro del de la navegacion, que ya
        // reserva el hueco de las barras del sistema. Sin esto lo
        // reserva otra vez y el hueco sale DOBLE: una banda vacia
        // entre la cabecera y el contenido.
        contentWindowInsets = WindowInsets(0)
    ) { relleno ->
        Column(
            modifier = Modifier
                .padding(relleno)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {

            Seccion(titulo = "Tu pedido") {
                items.forEach { item ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("${item.cantidad} × ${item.producto.nombre}")
                        Text(item.subtotal.aDinero())
                    }
                }

                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Total", fontWeight = FontWeight.Bold)
                    Text(total.aDinero(), fontWeight = FontWeight.Bold)
                }
            }

            Seccion(titulo = "Entrega") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = !estado.esDelivery,
                        onClick = { viewModel.cambiarMetodoEntrega(MetodoEntrega.RETIRO) },
                        label = { Text("Retiro en el local") }
                    )
                    FilterChip(
                        selected = estado.esDelivery,
                        onClick = { viewModel.cambiarMetodoEntrega(MetodoEntrega.DELIVERY) },
                        label = { Text("Delivery") }
                    )
                }

                estado.configuraciones?.costoDelivery?.let { costo ->
                    if (estado.esDelivery) {
                        Text(
                            text = "Costo de envío: ${costo.aDinero()}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                if (estado.esDelivery) {
                    OutlinedTextField(
                        value = estado.puntoEncuentro,
                        onValueChange = viewModel::cambiarPuntoEncuentro,
                        label = { Text("¿Dónde te encontramos?") },
                        placeholder = { Text("Ej: afuera del bloque de Ingeniería") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    val faltaPin = estado.pinX == null || estado.pinY == null
                    Text(
                        text = if (faltaPin) {
                            "Toca el mapa para marcar dónde estás"
                        } else {
                            "Toca otra vez para mover el punto"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        // En rojo mientras falte: es obligatorio y el boton de
                        // enviar esta desactivado hasta que se marque, asi que
                        // hay que decir POR QUE.
                        color = if (faltaPin) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.padding(top = 8.dp)
                    )
                    MapaCampus(
                        pinX = estado.pinX,
                        pinY = estado.pinY,
                        onPinCambiado = viewModel::cambiarPin
                    )
                }
            }

            Seccion(titulo = "Pago por transferencia") {
                val config = estado.configuraciones
                if (config == null) {
                    Text(
                        text = "No se pudieron cargar los datos bancarios.",
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                } else {
                    DatoCuenta("Banco", config.banco)
                    DatoCuenta("Tipo de cuenta", config.tipoCuenta)
                    DatoCuenta("Número", config.numeroCuenta)
                    DatoCuenta("Titular", config.titular)
                    DatoCuenta("Cédula", config.cedulaTitular)
                }

                OutlinedButton(
                    onClick = {
                        selectorImagen.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp)
                ) {
                    Text(if (estado.comprobante == null) "Subir comprobante" else "Cambiar comprobante")
                }

                estado.comprobante?.let { uri ->
                    AsyncImage(
                        model = uri,
                        contentDescription = "Comprobante seleccionado",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(220.dp)
                            .padding(top = 8.dp)
                    )
                }
            }

            Button(
                onClick = viewModel::crearPedido,
                enabled = estado.puedeEnviar && items.isNotEmpty(),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
            ) {
                if (estado.enviando) {
                    CircularProgressIndicator(
                        modifier = Modifier.height(22.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                } else {
                    Text("Confirmar pedido", style = MaterialTheme.typography.titleMedium)
                }
            }
        }
    }
}

@Composable
private fun Seccion(titulo: String, contenido: @Composable () -> Unit) {
    Card(shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = titulo,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary
            )
            contenido()
        }
    }
}

@Composable
private fun DatoCuenta(etiqueta: String, valor: String?) {
    if (valor.isNullOrBlank()) return
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(etiqueta, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(valor, style = MaterialTheme.typography.bodyMedium)
    }
}