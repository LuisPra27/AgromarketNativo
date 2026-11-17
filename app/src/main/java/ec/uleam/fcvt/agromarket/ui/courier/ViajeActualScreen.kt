package ec.uleam.fcvt.agromarket.ui.courier

import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ec.uleam.fcvt.agromarket.data.remote.dto.PedidoDto
import ec.uleam.fcvt.agromarket.ui.components.MapaCampus
import ec.uleam.fcvt.agromarket.util.aDinero
import ec.uleam.fcvt.agromarket.util.INTERVALO_REFRESCO
import kotlinx.coroutines.delay
import java.math.BigDecimal

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ViajeActualScreen(
    onIrAEscanear: () -> Unit,
    viewModel: ViajeActualViewModel = hiltViewModel()
) {
    val estado by viewModel.estado.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(Unit) {
        while (true) {
            viewModel.cargar()
            delay(INTERVALO_REFRESCO)
        }
    }

    LaunchedEffect(estado.error) {
        estado.error?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.limpiarError()
        }
    }

    LaunchedEffect(estado.aviso) {
        estado.aviso?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.limpiarAviso()
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        // Scaffold ANIDADO dentro del de la navegacion, que ya
        // reserva el hueco de las barras del sistema. Sin esto lo
        // reserva otra vez y el hueco sale DOBLE: una banda vacia
        // entre la cabecera y el contenido.
        contentWindowInsets = WindowInsets(0)
    ) { relleno ->
        PullToRefreshBox(
            isRefreshing = estado.refrescando,
            onRefresh = viewModel::refrescar,
            modifier = Modifier
                .fillMaxSize()
                .padding(relleno)
        ) {
            val pedido = estado.pedido

            when {
                estado.cargandoInicial -> Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.secondary)
                }

                pedido == null -> Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Text("🛵", fontSize = 56.sp)
                    Text("Sin viaje activo", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = "Cuando aceptes un viaje aparecerá aquí con los datos del cliente",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }

                else -> DetalleViaje(
                    pedido = pedido,
                    incentivo = estado.incentivo,
                    devolucionPendiente = estado.devolucionPendiente,
                    enviandoSolicitud = estado.enviandoSolicitud,
                    onIrAEscanear = onIrAEscanear,
                    onSolicitarCancelacion = viewModel::solicitarCancelacion
                )
            }
        }
    }
}

@Composable
private fun DetalleViaje(
    pedido: PedidoDto,
    incentivo: BigDecimal?,
    devolucionPendiente: Boolean,
    enviandoSolicitud: Boolean,
    onIrAEscanear: () -> Unit,
    onSolicitarCancelacion: (String) -> Unit
) {
    var pidiendoDevolucion by rememberSaveable { mutableStateOf(false) }
    var motivo by rememberSaveable { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.secondary,
                contentColor = MaterialTheme.colorScheme.onSecondary
            ),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Viaje en curso", style = MaterialTheme.typography.labelLarge)
                    Text("Pedido #${pedido.id}")
                }
                Text(
                    text = pedido.total.aDinero(),
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = incentivo
                        ?.let { "💰 Ganarás ${it.aDinero()} al completar la entrega" }
                        ?: "💰 Ganarás un incentivo al completar la entrega",
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }

        Seccion("👤 Cliente") {
            Text(
                text = pedido.cliente?.nombreCompleto ?: "Sin datos del cliente",
                style = MaterialTheme.typography.titleSmall
            )
            pedido.cliente?.correo?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            pedido.cliente?.telefono?.let { telefono ->
                val portapapeles = LocalClipboardManager.current
                val contexto = LocalContext.current

                Text(
                    text = "📞 $telefono",
                    style = MaterialTheme.typography.bodySmall,
                    // En color de marca del modo repartidor para que se vea que
                    // es pulsable; un texto igual que los de al lado no invita
                    // a tocarlo y la funcion se queda sin descubrir.
                    color = MaterialTheme.colorScheme.secondary,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.clickable {
                        portapapeles.setText(AnnotatedString(telefono))
                        // Desde Android 13 el SISTEMA muestra su propio aviso al
                        // copiar, asi que el nuestro saldria duplicado. Debajo
                        // de esa version no hay ninguno y sin aviso el toque
                        // parece no haber hecho nada.
                        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                            Toast.makeText(
                                contexto,
                                "Teléfono copiado",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    }
                )
            }
            pedido.cliente?.cedula?.let {
                Text("C.I. $it", style = MaterialTheme.typography.bodySmall)
            }
        }

        pedido.puntoEncuentro?.takeIf { it.isNotBlank() }?.let { punto ->
            Seccion("📍 Punto de encuentro") {
                Text(punto, style = MaterialTheme.typography.bodyMedium)

                val x = pedido.pinX?.toFloat()
                val y = pedido.pinY?.toFloat()
                if (x != null && y != null) {
                    MapaCampus(
                        pinX = x,
                        pinY = y,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                }
            }
        }

        Seccion("🛍️ Productos a entregar") {
            pedido.detalles.forEach { detalle ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(detalle.producto?.nombre ?: "Producto")
                    Text("× ${detalle.cantidad}", fontWeight = FontWeight.Bold)
                }
            }
            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Total del pedido", fontWeight = FontWeight.Bold)
                Text(pedido.total.aDinero(), fontWeight = FontWeight.Bold)
            }
        }

        Seccion("¿Cómo completar la entrega?") {
            Text("1. Ve al punto de encuentro indicado", style = MaterialTheme.typography.bodySmall)
            Text("2. Entrega el pedido al cliente", style = MaterialTheme.typography.bodySmall)
            Text("3. Escanea el código QR que te muestre", style = MaterialTheme.typography.bodySmall)
            Text(
                text = "4. El incentivo se acredita solo a tu billetera",
                style = MaterialTheme.typography.bodySmall
            )
        }

        Button(
            onClick = onIrAEscanear,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Escanear QR del cliente")
        }

        if (devolucionPendiente) {
            // El viaje SIGUE siendo suyo mientras el administrador no acepte,
            // asi que el boton de escanear se queda disponible a proposito: si
            // al final consigue entregarlo, no hay nada que deshacer.
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.errorContainer
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 16.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "Devolución solicitada",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onErrorContainer
                    )
                    pedido.devolucionMotivo?.let {
                        Text(
                            text = it,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                    }
                    Text(
                        text = "Lleva el pedido al administrador. El viaje sigue a tu " +
                            "nombre hasta que confirme que lo recibió.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer
                    )
                }
            }
        } else {
            OutlinedButton(
                onClick = { pidiendoDevolucion = true },
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.outlinedButtonColors(
                    contentColor = MaterialTheme.colorScheme.error
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 16.dp)
            ) {
                Text("No puedo entregar este pedido")
            }
        }
    }

    if (pidiendoDevolucion) {
        AlertDialog(
            onDismissRequest = { if (!enviandoSolicitud) pidiendoDevolucion = false },
            title = { Text("Devolver el viaje") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        "El administrador tiene que aprobarlo.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    // En rojo y subrayado porque es la OBLIGACION que asume al
                    // enviar la solicitud, no una explicacion mas: el pedido es
                    // fisico y alguien tiene que hacerse cargo de el.
                    Text(
                        "Si ya recogiste el pedido, llévalo de vuelta al local y entrégaselo.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        textDecoration = TextDecoration.Underline
                    )
                    OutlinedTextField(
                        value = motivo,
                        onValueChange = { motivo = it },
                        label = { Text("¿Por qué no puedes entregarlo?") },
                        singleLine = false,
                        minLines = 2,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(
                    // El servidor exige 5 caracteres: validarlo aqui tambien
                    // evita un viaje a la red para que lo rechacen en ingles.
                    enabled = motivo.trim().length >= 5 && !enviandoSolicitud,
                    onClick = {
                        onSolicitarCancelacion(motivo)
                        pidiendoDevolucion = false
                        motivo = ""
                    }
                ) { Text("Enviar solicitud") }
            },
            dismissButton = {
                TextButton(
                    enabled = !enviandoSolicitud,
                    onClick = { pidiendoDevolucion = false }
                ) { Text("Cancelar") }
            }
        )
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