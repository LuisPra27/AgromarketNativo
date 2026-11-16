package ec.uleam.fcvt.agromarket.ui.courier

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ec.uleam.fcvt.agromarket.data.remote.dto.PedidoDto
import ec.uleam.fcvt.agromarket.util.aDinero
import ec.uleam.fcvt.agromarket.util.formatearFecha

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BilleteraScreen(viewModel: BilleteraViewModel = hiltViewModel()) {

    val estado by viewModel.estado.collectAsStateWithLifecycle()
    val balance by viewModel.balance.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    // rememberSaveable y no remember: al girar el telefono o al volver a la
    // pestania, lo que el usuario abrio sigue abierto. Los pendientes empiezan
    // desplegados porque son los que explican el balance de arriba; los ya
    // cobrados son historial y estorban.
    var pendientesAbierto by rememberSaveable { mutableStateOf(true) }
    var cobradosAbierto by rememberSaveable { mutableStateOf(false) }

    // Sin bucle a propósito. El balance solo cambia cuando ESTE repartidor
    // completa una entrega, y al volver del escáner esta pantalla se vuelve a
    // componer y carga de nuevo. Preguntar cada 15 s era pedir el usuario
    // entero (GET auth/me) en bucle para leer un campo que no se mueve.
    LaunchedEffect(Unit) { viewModel.cargar() }

    LaunchedEffect(estado.error) {
        estado.error?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.limpiarError()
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
            if (estado.cargandoInicial) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.secondary)
                }
            }

            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                item {
                    Card(
                        shape = RoundedCornerShape(20.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.secondary,
                            contentColor = MaterialTheme.colorScheme.onSecondary
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text("Balance acumulado", style = MaterialTheme.typography.labelLarge)
                            Text(
                                text = balance.aDinero(),
                                style = MaterialTheme.typography.displaySmall,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "El administrador procesará el pago periódicamente",
                                style = MaterialTheme.typography.bodySmall,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }

                item {
                    CabeceraDesplegable(
                        titulo = "Viajes realizados",
                        detalle = if (estado.viajesPendientes.isEmpty()) {
                            "Sin viajes pendientes de cobro"
                        } else {
                            "${estado.viajesPendientes.size} sin cobrar"
                        },
                        abierto = pendientesAbierto,
                        onClick = { pendientesAbierto = !pendientesAbierto }
                    )
                }

                items(
                    items = if (pendientesAbierto) estado.viajesPendientes else emptyList(),
                    key = { "pendiente-${it.id}" }
                ) { viaje -> FilaViaje(viaje, cobrado = false) }

                item {
                    CabeceraDesplegable(
                        titulo = "Viajes cobrados",
                        detalle = if (estado.viajesCobrados.isEmpty()) {
                            "Todavia no te han pagado ninguno"
                        } else {
                            "${estado.viajesCobrados.size} ya pagados"
                        },
                        abierto = cobradosAbierto,
                        onClick = { cobradosAbierto = !cobradosAbierto }
                    )
                }

                items(
                    items = if (cobradosAbierto) estado.viajesCobrados else emptyList(),
                    key = { "cobrado-${it.id}" }
                ) { viaje -> FilaViaje(viaje, cobrado = true) }

                item {
                    Text(
                        text = "Historial de pagos",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                }

                if (estado.liquidaciones.isEmpty() && !estado.cargandoInicial) {
                    item {
                        Text(
                            text = "Aún no has recibido pagos. Lo que entregues se acumula arriba.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                items(estado.liquidaciones, key = { it.id }) { liquidacion ->
                    Card(shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(
                                    text = formatearFecha(liquidacion.creadoEn),
                                    style = MaterialTheme.typography.bodyMedium
                                )
                                Text(
                                    text = liquidacion.observaciones ?: "Pago procesado por el administrador",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Text(
                                text = liquidacion.montoPagado.aDinero(),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }
        }
    }
}

// Cabecera de seccion que se puede plegar. Toda la fila es pulsable, no solo
// la flecha: un objetivo de 24 dp es incomodo con el pulgar.
@Composable
private fun CabeceraDesplegable(
    titulo: String,
    detalle: String,
    abierto: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column {
            Text(
                text = titulo,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                text = detalle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Icon(
            imageVector = Icons.Default.KeyboardArrowDown,
            contentDescription = if (abierto) "Contraer" else "Desplegar",
            // Una sola flecha girada en vez de dos iconos distintos: asi no
            // hay que importar KeyboardArrowUp solo para esto.
            modifier = Modifier.rotate(if (abierto) 180f else 0f),
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun FilaViaje(viaje: PedidoDto, cobrado: Boolean) {
    Card(shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = viaje.cliente?.nombreCompleto ?: "Cliente",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    // updated_at es cuando paso a entregado; created_at seria
                    // cuando el cliente hizo el pedido, que no es la fecha del
                    // viaje.
                    text = formatearFecha(viaje.actualizadoEn ?: viaje.creadoEn),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                viaje.puntoEncuentro?.let { punto ->
                    Text(
                        text = punto,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Text(
                text = if (cobrado) "Pagado" else "Por cobrar",
                style = MaterialTheme.typography.labelMedium,
                color = if (cobrado) {
                    MaterialTheme.colorScheme.onSurfaceVariant
                } else {
                    MaterialTheme.colorScheme.secondary
                }
            )
        }
    }
}
