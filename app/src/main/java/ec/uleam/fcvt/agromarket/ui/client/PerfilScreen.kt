package ec.uleam.fcvt.agromarket.ui.client

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ec.uleam.fcvt.agromarket.data.remote.dto.EstadoRepartidor
import ec.uleam.fcvt.agromarket.ui.components.color
import ec.uleam.fcvt.agromarket.ui.components.etiqueta
import ec.uleam.fcvt.agromarket.ui.components.puedePostular
import ec.uleam.fcvt.agromarket.util.aDinero

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PerfilScreen(
    onCerrarSesion: () -> Unit,
    onIrARepartidor: () -> Unit,
    viewModel: PerfilViewModel = hiltViewModel()
) {
    val usuario by viewModel.usuario.collectAsStateWithLifecycle()
    val estado by viewModel.estado.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    var eligiendoFacultad by remember { mutableStateOf(false) }
    var confirmandoPostulacion by remember { mutableStateOf(false) }
    var confirmandoSalida by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) { viewModel.refrescar() }

    LaunchedEffect(estado.error, estado.mensaje) {
        val aviso = estado.error ?: estado.mensaje
        if (aviso != null) {
            snackbarHostState.showSnackbar(aviso)
            viewModel.limpiarAvisos()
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
        PullToRefreshBox(
            isRefreshing = estado.refrescando,
            onRefresh = viewModel::refrescar,
            modifier = Modifier
                .fillMaxSize()
                .padding(relleno)
        ) {
            val actual = usuario

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                if (actual == null) {
                    Text("Cargando tu perfil...")
                    return@Column
                }

                // Cabecera con avatar
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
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
                        Box(
                            modifier = Modifier
                                .size(72.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.2f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = actual.nombreCompleto.firstOrNull()?.uppercase() ?: "U",
                                style = MaterialTheme.typography.headlineMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Text(
                            text = actual.nombreCompleto,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center
                        )
                        Text(actual.correo, style = MaterialTheme.typography.bodySmall)
                        actual.cedula?.let {
                            Text("C.I. $it", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }

                // Información de cuenta
                Seccion(titulo = "Información de cuenta") {
                    Dato("Rol", actual.rol)
                    actual.facultad?.let { Dato("Facultad", it) }
                    actual.telefono?.let { Dato("Teléfono", it) }
                    Dato("Balance delivery", actual.balance.aDinero(), destacado = true)
                }

                // Estado como repartidor
                Seccion(titulo = "Estado como repartidor") {
                    Surface(
                        color = actual.estadoRepartidor.color.copy(alpha = 0.15f),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(
                            text = actual.estadoRepartidor.etiqueta,
                            color = actual.estadoRepartidor.color,
                            style = MaterialTheme.typography.labelLarge,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }

                    when {
                        actual.estadoRepartidor.puedePostular -> {
                            Text(
                                text = if (actual.estadoRepartidor == EstadoRepartidor.RECHAZADO) {
                                    "Tu solicitud anterior fue rechazada. Puedes volver a intentarlo."
                                } else {
                                    "¿Quieres ganar dinero entregando pedidos en el campus? Postúlate como repartidor."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )

                            OutlinedButton(
                                onClick = { eligiendoFacultad = true },
                                enabled = estado.facultades.isNotEmpty() && !estado.postulando,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(estado.facultadSeleccionada ?: "Selecciona tu facultad")
                            }

                            Button(
                                onClick = { confirmandoPostulacion = true },
                                enabled = estado.facultadSeleccionada != null && !estado.postulando,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                if (estado.postulando) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(20.dp),
                                        strokeWidth = 2.dp,
                                        color = MaterialTheme.colorScheme.onPrimary
                                    )
                                } else {
                                    Text("🛵 Postular como repartidor")
                                }
                            }
                        }

                        actual.estadoRepartidor == EstadoRepartidor.PENDIENTE -> Text(
                            text = "Tu solicitud está siendo revisada. Te avisaremos cuando haya respuesta.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        actual.estadoRepartidor == EstadoRepartidor.APROBADO -> {
                            Text(
                                text = "Eres repartidor activo. Entra al modo repartidor para ver los viajes disponibles.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Button(
                                onClick = onIrARepartidor,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.secondary,
                                    contentColor = MaterialTheme.colorScheme.onSecondary
                                ),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("🛵 Ir al modo repartidor")
                            }
                        }
                    }
                }

                TextButton(
                    onClick = { confirmandoSalida = true },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Cerrar sesión", color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }

    if (eligiendoFacultad) {
        AlertDialog(
            onDismissRequest = { eligiendoFacultad = false },
            title = { Text("Selecciona tu facultad") },
            text = {
                LazyColumn(modifier = Modifier.heightIn(max = 320.dp)) {
                    items(estado.facultades) { facultad ->
                        Text(
                            text = facultad,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    viewModel.seleccionarFacultad(facultad)
                                    eligiendoFacultad = false
                                }
                                .padding(vertical = 12.dp)
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { eligiendoFacultad = false }) { Text("Cancelar") }
            }
        )
    }

    if (confirmandoPostulacion) {
        AlertDialog(
            onDismissRequest = { confirmandoPostulacion = false },
            title = { Text("Postular como repartidor") },
            text = {
                Text("Postularás con la facultad: ${estado.facultadSeleccionada}.\n\nEl administrador revisará tu solicitud.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmandoPostulacion = false
                        viewModel.postular()
                    }
                ) { Text("Confirmar") }
            },
            dismissButton = {
                TextButton(onClick = { confirmandoPostulacion = false }) { Text("Cancelar") }
            }
        )
    }

    if (confirmandoSalida) {
        AlertDialog(
            onDismissRequest = { confirmandoSalida = false },
            title = { Text("Cerrar sesión") },
            text = { Text("¿Seguro que quieres salir de tu cuenta?") },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmandoSalida = false
                        onCerrarSesion()
                    }
                ) { Text("Cerrar sesión", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { confirmandoSalida = false }) { Text("Cancelar") }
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
            verticalArrangement = Arrangement.spacedBy(8.dp)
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
private fun Dato(etiqueta: String, valor: String, destacado: Boolean = false) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        // spacedBy y NO SpaceBetween: SpaceBetween solo separa lo que SOBRA,
        // asi que con un valor largo (la facultad ocupa dos lineas) no sobra
        // nada y etiqueta y valor acaban pegados, sin un solo pixel entre
        // ellos. Aqui el hueco es fijo y el valor se queda con el resto.
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = etiqueta,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = valor,
            // weight(1f) + End: ocupa el ancho restante y se alinea a la
            // derecha, asi que al partirse en dos lineas lo hace DENTRO de su
            // columna en vez de empujar a la etiqueta.
            modifier = Modifier.weight(1f),
            textAlign = TextAlign.End,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (destacado) FontWeight.Bold else FontWeight.Normal,
            color = if (destacado) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.onSurface
        )
    }
}