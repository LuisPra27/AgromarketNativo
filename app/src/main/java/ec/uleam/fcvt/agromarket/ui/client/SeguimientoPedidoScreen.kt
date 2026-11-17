package ec.uleam.fcvt.agromarket.ui.client

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import ec.uleam.fcvt.agromarket.ui.theme.coloresCabeceraCliente
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ec.uleam.fcvt.agromarket.data.remote.dto.EstadoPedido
import androidx.compose.ui.graphics.Color
import ec.uleam.fcvt.agromarket.data.remote.dto.MetodoEntrega
import ec.uleam.fcvt.agromarket.data.remote.dto.PedidoDto
import ec.uleam.fcvt.agromarket.ui.components.ETIQUETA_ATRASADO
import ec.uleam.fcvt.agromarket.ui.components.estaAtrasado
import ec.uleam.fcvt.agromarket.ui.components.color
import ec.uleam.fcvt.agromarket.ui.components.etiqueta
import ec.uleam.fcvt.agromarket.util.aDinero
import ec.uleam.fcvt.agromarket.util.fechaComoTitulo
import ec.uleam.fcvt.agromarket.util.generarQr
import ec.uleam.fcvt.agromarket.util.INTERVALO_REFRESCO
import kotlinx.coroutines.delay

// La línea de tiempo del pedido. pendiente_pago, rechazado y cancelado quedan fuera a propósito.
private val PASOS = listOf(
    EstadoPedido.PENDIENTE_VALIDACION,
    EstadoPedido.PREPARANDO,
    EstadoPedido.LISTO_PARA_DELIVERY,
    EstadoPedido.EN_CAMINO,
    EstadoPedido.ENTREGADO
)

private val ESTADOS_CON_QR = setOf(
    EstadoPedido.PREPARANDO,
    EstadoPedido.LISTO_PARA_DELIVERY,
    EstadoPedido.EN_CAMINO
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SeguimientoPedidoScreen(
    pedidoId: Int,
    onAtras: () -> Unit,
    viewModel: SeguimientoPedidoViewModel = hiltViewModel()
) {
    val estado by viewModel.estado.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(pedidoId, estado.esEstadoFinal) {
        if (estado.esEstadoFinal) return@LaunchedEffect
        while (true) {
            viewModel.cargar(pedidoId)
            delay(INTERVALO_REFRESCO)
        }
    }

    LaunchedEffect(estado.error) {
        estado.error?.let { snackbarHostState.showSnackbar(it) }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Seguimiento del pedido") },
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

        val pedido = estado.pedido

        if (pedido == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(relleno),
                contentAlignment = Alignment.Center
            ) {
                if (estado.cargando) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                } else {
                    Text("No se pudo cargar el pedido.")
                }
            }
            return@Scaffold
        }

        Column(
            modifier = Modifier
                .padding(relleno)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Cabecera(pedido)

            // El QR SOLO sirve en delivery. En un pedido de retiro nadie acepta
            // el viaje, asi que repartidor_id queda null y el complete del
            // backend exige que el que escanea sea el repartidor asignado: el
            // escaneo daria 403 siempre. Mostrarlo era ofrecer un codigo
            // imposible de usar.
            if (pedido.metodoEntrega == MetodoEntrega.DELIVERY &&
                pedido.codigoQrHash != null &&
                pedido.estado in ESTADOS_CON_QR
            ) {
                TarjetaQr(pedidoId = pedido.id, hash = pedido.codigoQrHash)
            }

            if (pedido.metodoEntrega == MetodoEntrega.RETIRO &&
                pedido.estado == EstadoPedido.LISTO_PARA_DELIVERY
            ) {
                TarjetaAviso(
                    titulo = "🏪 Listo para retirar",
                    detalle = "Tu pedido ya está preparado. Acércate al punto de " +
                            "venta del Agromarket para retirarlo.",
                    contenedor = MaterialTheme.colorScheme.secondaryContainer,
                    contenido = MaterialTheme.colorScheme.onSecondaryContainer
                )
            }

            if (pedido.estaAtrasado) {
                TarjetaAviso(
                    titulo = ETIQUETA_ATRASADO,
                    detalle = "El repartidor tuvo un inconveniente y no podrá " +
                            "completar la entrega. El Agromarket está reasignando " +
                            "tu pedido a otro repartidor."
                )
            }

            when (pedido.estado) {
                EstadoPedido.RECHAZADO -> TarjetaAviso(
                    titulo = "❌ Pedido rechazado",
                    detalle = "El comprobante no fue validado. Contacta al administrador."
                )

                EstadoPedido.CANCELADO -> TarjetaAviso(
                    titulo = "🚫 Pedido cancelado",
                    detalle = pedido.motivoCancelacion ?: "El pedido fue cancelado por el administrador."
                )

                else -> LineaDeTiempo(pedido.estado, pedido.metodoEntrega)
            }

            TarjetaProductos(pedido)
        }
    }
}

@Composable
private fun Cabecera(pedido: PedidoDto) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                // Ver el comentario de MisPedidosScreen: el numero por
                // cliente saltaba y no coincidia con el del admin.
                text = fechaComoTitulo(pedido.creadoEn),
                style = MaterialTheme.typography.bodyMedium
            )
            Text(
                text = pedido.total.aDinero(),
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = if (pedido.metodoEntrega == MetodoEntrega.DELIVERY) "🛵 Delivery" else "🏪 Retiro en local",
                style = MaterialTheme.typography.bodyMedium
            )
            pedido.puntoEncuentro?.takeIf { it.isNotBlank() }?.let {
                Text(text = "📍 $it", style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun TarjetaQr(pedidoId: Int, hash: String) {
    val qr = remember(pedidoId, hash) { generarQr("$pedidoId:$hash") }

    Card(shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text("Tu código QR", style = MaterialTheme.typography.titleMedium)
            Text(
                text = "Muéstraselo al repartidor para confirmar la entrega",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )

            if (qr != null) {
                Image(
                    bitmap = qr,
                    contentDescription = "Código QR del pedido",
                    modifier = Modifier.size(240.dp)
                )
            } else {
                Text("No se pudo generar el código.", color = MaterialTheme.colorScheme.error)
            }

            Text(
                text = hash,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun TarjetaAviso(
    titulo: String,
    detalle: String,
    // Rojo por defecto, porque los dos primeros usos son rechazo y
    // cancelacion. El aviso de "listo para retirar" es una buena noticia y
    // pide el color de marca.
    contenedor: Color = MaterialTheme.colorScheme.errorContainer,
    contenido: Color = MaterialTheme.colorScheme.onErrorContainer
) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = contenedor,
            contentColor = contenido
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(titulo, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Text(detalle, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun LineaDeTiempo(estadoActual: EstadoPedido, metodo: MetodoEntrega) {
    // En un pedido de retiro nunca hay un repartidor en camino, así que ese
    // paso no debe aparecer ni como pendiente.
    val pasos = if (metodo == MetodoEntrega.DELIVERY) PASOS
    else PASOS.filterNot { it == EstadoPedido.EN_CAMINO }

    val indiceActual = pasos.indexOf(estadoActual)

    Card(shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp)
        ) {
            Text(
                text = "Estado del pedido",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(bottom = 12.dp)
            )

            pasos.forEachIndexed { indice, paso ->
                val completado = indiceActual >= 0 && indice <= indiceActual
                val esActual = indice == indiceActual
                val colorPunto = if (completado) paso.color else MaterialTheme.colorScheme.surfaceVariant

                Row(verticalAlignment = Alignment.Top) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(
                            modifier = Modifier
                                .size(if (esActual) 16.dp else 12.dp)
                                .clip(CircleShape)
                                .background(colorPunto)
                        )
                        if (indice < pasos.lastIndex) {
                            Box(
                                modifier = Modifier
                                    .width(2.dp)
                                    .height(28.dp)
                                    .background(
                                        if (completado) paso.color
                                        else MaterialTheme.colorScheme.surfaceVariant
                                    )
                            )
                        }
                    }

                    Spacer(Modifier.width(12.dp))

                    Text(
                        text = paso.etiqueta(metodo),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = if (esActual) FontWeight.Bold else FontWeight.Normal,
                        color = if (completado) MaterialTheme.colorScheme.onSurface
                        else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun TarjetaProductos(pedido: PedidoDto) {
    Card(shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = "Productos",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary
            )

            pedido.detalles.forEach { detalle ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("${detalle.producto?.nombre ?: "Producto"} × ${detalle.cantidad}")
                    Text(detalle.subtotal.aDinero())
                }
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Total", fontWeight = FontWeight.Bold)
                Text(pedido.total.aDinero(), fontWeight = FontWeight.Bold)
            }
        }
    }
}