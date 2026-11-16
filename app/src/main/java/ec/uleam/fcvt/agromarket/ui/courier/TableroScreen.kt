package ec.uleam.fcvt.agromarket.ui.courier

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ec.uleam.fcvt.agromarket.data.remote.dto.PedidoDto
import ec.uleam.fcvt.agromarket.util.aDinero
import ec.uleam.fcvt.agromarket.util.INTERVALO_REFRESCO
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TableroScreen(
    onIrAViajeActual: () -> Unit,
    viewModel: TableroViewModel = hiltViewModel()
) {
    val estado by viewModel.estado.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var pedidoAConfirmar by remember { mutableStateOf<PedidoDto?>(null) }

    // Mientras la pantalla esté visible, refresca cada 10 s. Al salir, la
    // corrutina muere sola.
    LaunchedEffect(Unit) {
        while (true) {
            viewModel.cargar()
            delay(INTERVALO_REFRESCO)
        }
    }

    LaunchedEffect(estado.error, estado.mensaje) {
        val aviso = estado.error ?: estado.mensaje
        if (aviso != null) {
            snackbarHostState.showSnackbar(aviso)
            viewModel.limpiarAvisos()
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
            when {
                estado.cargandoInicial -> Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.secondary)
                }

                estado.viajeActivo != null -> ViajeEnCurso(
                    pedido = estado.viajeActivo!!,
                    onIrAViajeActual = onIrAViajeActual
                )

                // Lista vacia: hay que distinguir "no hay viajes" de "no se
                // pudieron cargar". Antes se afirmaba lo primero aunque la
                // peticion hubiera fallado, y chocaba con el snackbar del
                // error. Mismo criterio que CatalogoScreen.
                estado.disponibles.isEmpty() -> EstadoSinLista(
                    icono = if (estado.cargaFallida) "📡" else "🛵",
                    titulo = if (estado.cargaFallida) {
                        "No se pudieron cargar los viajes"
                    } else {
                        "No hay viajes disponibles"
                    },
                    detalle = if (estado.cargaFallida) {
                        "Revisa tu conexión y desliza hacia abajo para reintentar."
                    } else {
                        "Aparecerán aquí en cuanto el admin apruebe un pedido con delivery"
                    }
                )

                else -> LazyColumn(
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(estado.disponibles, key = { it.id }) { pedido ->
                        TarjetaViaje(
                            pedido = pedido,
                            textoIncentivo = estado.incentivo
                                ?.let { "💰 Ganarás ${it.aDinero()} por esta entrega" }
                                ?: "💰 Ganarás un incentivo por esta entrega",
                            aceptando = estado.aceptandoId == pedido.id,
                            onAceptar = { pedidoAConfirmar = pedido }
                        )
                    }
                }
            }
        }
    }

    pedidoAConfirmar?.let { pedido ->
        AlertDialog(
            onDismissRequest = { pedidoAConfirmar = null },
            title = { Text("Aceptar viaje") },
            text = {
                Text(
                    "Vas a entregar el pedido #${pedido.id} " +
                            "de ${pedido.cliente?.nombreCompleto ?: "un cliente"}.\n\n" +
                            "Destino: ${pedido.puntoEncuentro ?: "sin punto de encuentro"}"
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        pedidoAConfirmar = null
                        viewModel.aceptar(pedido)
                    }
                ) { Text("Aceptar viaje") }
            },
            dismissButton = {
                TextButton(onClick = { pedidoAConfirmar = null }) { Text("Cancelar") }
            }
        )
    }
}

// Un solo sitio para los dos estados sin lista: asi no pueden pintarse a la
// vez ni se duplica el Column de centrado.
@Composable
private fun EstadoSinLista(icono: String, titulo: String, detalle: String) {
    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(icono, fontSize = 56.sp)
        Text(text = titulo, style = MaterialTheme.typography.titleMedium)
        Text(
            text = detalle,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 32.dp)
        )
    }
}

@Composable
private fun ViajeEnCurso(pedido: PedidoDto, onIrAViajeActual: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer
            ),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Ya tienes un viaje en curso",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Pedido #${pedido.id} · ${pedido.total.aDinero()}",
                    style = MaterialTheme.typography.bodyMedium
                )
                Text(
                    text = "Complétalo antes de aceptar otro.",
                    style = MaterialTheme.typography.bodySmall,
                    textAlign = TextAlign.Center
                )
                Button(
                    onClick = onIrAViajeActual,
                    modifier = Modifier.padding(top = 8.dp)
                ) { Text("Ver viaje actual") }
            }
        }
    }
}

@Composable
private fun TarjetaViaje(
    pedido: PedidoDto,
    textoIncentivo: String,
    aceptando: Boolean,
    onAceptar: () -> Unit
) {
    Card(shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Pedido #${pedido.id}",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = pedido.total.aDinero(),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            Text("👤 ${pedido.cliente?.nombreCompleto ?: "Cliente"}")

            pedido.puntoEncuentro?.takeIf { it.isNotBlank() }?.let {
                Text("📍 $it", style = MaterialTheme.typography.bodySmall)
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

            pedido.detalles.forEach { detalle ->
                Text(
                    text = "• ${detalle.producto?.nombre ?: "Producto"} × ${detalle.cantidad}",
                    style = MaterialTheme.typography.bodySmall
                )
            }

            Text(
                text = textoIncentivo,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(top = 4.dp)
            )

            Button(
                onClick = onAceptar,
                enabled = !aceptando,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.secondary,
                    contentColor = MaterialTheme.colorScheme.onSecondary
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            ) {
                if (aceptando) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onSecondary
                    )
                } else {
                    Text("Aceptar viaje")
                }
            }
        }
    }
}