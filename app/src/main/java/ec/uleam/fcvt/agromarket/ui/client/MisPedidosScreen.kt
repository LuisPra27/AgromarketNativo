package ec.uleam.fcvt.agromarket.ui.client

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
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ec.uleam.fcvt.agromarket.data.remote.dto.MetodoEntrega
import ec.uleam.fcvt.agromarket.data.remote.dto.PedidoDto
import ec.uleam.fcvt.agromarket.ui.components.ETIQUETA_ATRASADO
import ec.uleam.fcvt.agromarket.ui.components.estaAtrasado
import ec.uleam.fcvt.agromarket.ui.components.color
import ec.uleam.fcvt.agromarket.ui.components.etiqueta
import ec.uleam.fcvt.agromarket.util.aDinero
import ec.uleam.fcvt.agromarket.util.fechaComoTitulo

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MisPedidosScreen(
    onAbrirPedido: (Int) -> Unit,
    viewModel: MisPedidosViewModel = hiltViewModel()
) {
    val estado by viewModel.estado.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(Unit) { viewModel.cargar() }

    LaunchedEffect(estado.error) {
        estado.error?.let { snackbarHostState.showSnackbar(it) }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        // Este Scaffold esta DENTRO del de NavegacionCliente y solo existe
        // para el snackbar. Sin esto reserva POR SU CUENTA el hueco de la
        // barra de estado, que la cabecera verde de fuera ya esta ocupando,
        // y el hueco sale dos veces: una banda vacia bajo la cabecera.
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
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                }
            }

            if (estado.pedidos.isEmpty() && !estado.cargandoInicial) {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Text("📋", fontSize = 64.sp)
                    Text("Sin pedidos aún", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = "Tus pedidos aparecerán aquí",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(estado.pedidos, key = { it.id }) { pedido ->
                    TarjetaPedido(pedido = pedido, onClick = { onAbrirPedido(pedido.id) })
                }
            }
        }
    }
}

@Composable
private fun TarjetaPedido(pedido: PedidoDto, onClick: () -> Unit) {
    Card(
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // La FECHA encabeza la tarjeta, no un numero. El antiguo
                // "Pedido #N" salia de numero_orden_cliente, que (a) saltaba
                // numeros, porque es un max()+1 y al borrar un pedido ese
                // numero no se reutiliza, y (b) NO coincide con el que ve el
                // administrador en Filament, que muestra el id: un cliente que
                // dijera "mi pedido #5" mandaba al admin al pedido de otra
                // persona. La fecha no tiene huecos, no miente, y es como la
                // gente se refiere a un pedido de verdad.
                Text(
                    text = fechaComoTitulo(pedido.creadoEn),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Surface(
                    color = pedido.estado.color.copy(alpha = 0.15f),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text(
                        text = pedido.estado.etiqueta(pedido.metodoEntrega),
                        style = MaterialTheme.typography.labelLarge,
                        color = pedido.estado.color,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }

                if (pedido.estaAtrasado) {
                    Surface(
                        color = MaterialTheme.colorScheme.error.copy(alpha = 0.15f),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(
                            text = ETIQUETA_ATRASADO,
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (pedido.metodoEntrega == MetodoEntrega.DELIVERY) "🛵 Delivery" else "🏪 Retiro",
                    style = MaterialTheme.typography.bodySmall
                )
                Text(
                    text = pedido.total.aDinero(),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}