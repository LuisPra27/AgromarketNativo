package ec.uleam.fcvt.agromarket.ui.client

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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ec.uleam.fcvt.agromarket.data.remote.dto.ProductoDto
import ec.uleam.fcvt.agromarket.ui.components.ImagenProducto
import ec.uleam.fcvt.agromarket.util.aDinero
import java.math.RoundingMode

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CatalogoScreen(viewModel: CatalogoViewModel = hiltViewModel()) {

    val estado by viewModel.estado.collectAsStateWithLifecycle()
    val idsEnCarrito by viewModel.idsEnCarrito.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(estado.error) {
        estado.error?.let { mensaje ->
            snackbarHostState.showSnackbar(mensaje)
            viewModel.limpiarError()
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        // Este Scaffold esta DENTRO del de NavegacionCliente y solo existe
        // para el snackbar. Sin esto reserva POR SU CUENTA el hueco de la
        // barra de estado, que la cabecera verde de fuera ya esta ocupando,
        // y el hueco sale dos veces: una banda vacia bajo la cabecera.
        contentWindowInsets = WindowInsets(0)
    ) { relleno ->
        Column(modifier = Modifier.padding(relleno)) {

            OutlinedTextField(
                value = estado.busqueda,
                onValueChange = viewModel::cambiarBusqueda,
                placeholder = { Text("Buscar productos...") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            )

            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(horizontal = 16.dp)
            ) {
                item {
                    FilterChip(
                        selected = estado.categoriaSeleccionada == null,
                        onClick = { viewModel.seleccionarCategoria(null) },
                        label = { Text("Todos") }
                    )
                }
                items(estado.categorias, key = { it.id }) { categoria ->
                    FilterChip(
                        selected = estado.categoriaSeleccionada == categoria.id,
                        onClick = { viewModel.seleccionarCategoria(categoria.id) },
                        label = { Text(categoria.nombre) }
                    )
                }
            }

            PullToRefreshBox(
                isRefreshing = estado.refrescando,
                onRefresh = viewModel::recargar,
                modifier = Modifier.fillMaxSize()
            ) {
                if (estado.cargandoInicial) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                    }
                }

                if (estado.productos.isEmpty() && !estado.cargandoInicial) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            text = if (estado.error != null) "No se pudo cargar el catálogo."
                            else "No hay productos disponibles.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                LazyColumn(
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(estado.productos, key = { it.id }) { producto ->
                        TarjetaProducto(
                            producto = producto,
                            enCarrito = producto.id in idsEnCarrito,
                            onAgregar = { viewModel.agregar(producto) },
                            modifier = Modifier.animateItem(
                                fadeInSpec = tween(durationMillis = 250),
                                placementSpec = spring(
                                    stiffness = Spring.StiffnessMediumLow,
                                    visibilityThreshold = IntOffset.VisibilityThreshold
                                ),
                                fadeOutSpec = tween(durationMillis = 200)
                            )
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TarjetaProducto(
    producto: ProductoDto,
    enCarrito: Boolean,
    onAgregar: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = modifier.fillMaxWidth()
    ) {
        Row {
            ImagenProducto(
                imagenUrl = producto.imagenUrl,
                descripcion = producto.nombre,
                modifier = Modifier.size(100.dp)
            )

            Column(
                modifier = Modifier
                    .padding(12.dp)
                    .fillMaxWidth()
            ) {
                Text(
                    text = producto.nombre,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = producto.categoria?.nombre.orEmpty(),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = producto.precio.aDinero(),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    TextButton(onClick = onAgregar) {
                        Text(if (enCarrito) "✓ Agregado" else "Agregar")
                    }
                }
            }
        }
    }
}

private fun precioFormateado(producto: ProductoDto): String =
    "$" + producto.precio.setScale(2, RoundingMode.HALF_UP).toPlainString()