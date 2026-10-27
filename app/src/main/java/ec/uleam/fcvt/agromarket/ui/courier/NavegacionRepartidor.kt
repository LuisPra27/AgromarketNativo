package ec.uleam.fcvt.agromarket.ui.courier

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Place
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.res.painterResource
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import ec.uleam.fcvt.agromarket.R
import ec.uleam.fcvt.agromarket.data.push.DestinoPush
import ec.uleam.fcvt.agromarket.ui.navigation.Billetera
import ec.uleam.fcvt.agromarket.ui.navigation.EscanerQr
import ec.uleam.fcvt.agromarket.ui.navigation.ViajeActual
import ec.uleam.fcvt.agromarket.ui.navigation.ViajesDisponibles
import kotlin.reflect.KClass

private data class PestaniaRepartidor(
    val ruta: Any,
    val clase: KClass<*>,
    val etiqueta: String,
    val titulo: String
)

private val pestanias = listOf(
    PestaniaRepartidor(ViajesDisponibles, ViajesDisponibles::class, "Viajes", "Viajes disponibles"),
    PestaniaRepartidor(ViajeActual, ViajeActual::class, "En curso", "Viaje actual"),
    PestaniaRepartidor(EscanerQr, EscanerQr::class, "Escanear", "Escanear QR"),
    PestaniaRepartidor(Billetera, Billetera::class, "Billetera", "Mi billetera")
)

@Composable
private fun iconoDe(pestania: PestaniaRepartidor): Painter = when (pestania.clase) {
    EscanerQr::class -> painterResource(R.drawable.ic_qr)
    Billetera::class -> painterResource(R.drawable.ic_billetera)
    ViajeActual::class -> rememberVectorPainter(Icons.Default.Place)
    else -> rememberVectorPainter(Icons.AutoMirrored.Filled.List)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NavegacionRepartidor(
    onSalir: () -> Unit,
    destinoPush: DestinoPush? = null,
    onDestinoConsumido: () -> Unit = {}
) {

    val navController = rememberNavController()

    LaunchedEffect(destinoPush) {
        val ruta: Any = when (destinoPush) {
            DestinoPush.ViajesRepartidor -> ViajesDisponibles
            DestinoPush.BilleteraRepartidor -> Billetera
            else -> return@LaunchedEffect
        }
        navController.navigate(ruta) {
            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
        onDestinoConsumido()
    }
    val entrada by navController.currentBackStackEntryAsState()
    val destinoActual = entrada?.destination

    val tituloActual = pestanias
        .firstOrNull { pestania -> destinoActual?.hierarchy?.any { it.hasRoute(pestania.clase) } == true }
        ?.titulo
        ?: "Modo repartidor"

    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text(tituloActual) },
                navigationIcon = {
                    IconButton(onClick = onSalir) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Volver al modo cliente"
                        )
                    }
                },
                // Naranja: la señal visual de que estás en el otro modo.
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.secondary,
                    titleContentColor = MaterialTheme.colorScheme.onSecondary,
                    navigationIconContentColor = MaterialTheme.colorScheme.onSecondary
                )
            )
        },
        bottomBar = {
            NavigationBar {
                pestanias.forEach { pestania ->
                    val seleccionada =
                        destinoActual?.hierarchy?.any { it.hasRoute(pestania.clase) } == true

                    NavigationBarItem(
                        selected = seleccionada,
                        onClick = {
                            navController.navigate(pestania.ruta) {
                                popUpTo(navController.graph.findStartDestination().id) {
                                    saveState = true
                                }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        icon = {
                            Icon(
                                painter = iconoDe(pestania),
                                contentDescription = pestania.etiqueta
                            )
                        },
                        label = { Text(pestania.etiqueta) }
                    )
                }
            }
        }
    ) { relleno ->
        NavHost(
            navController = navController,
            startDestination = ViajesDisponibles,
            modifier = Modifier.padding(relleno)
        ) {
            composable<ViajesDisponibles> {
                TableroScreen(
                    onIrAViajeActual = {
                        navController.navigate(ViajeActual) {
                            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                            launchSingleTop = true
                            restoreState = true
                        }
                    }
                )
            }
            composable<ViajeActual> {
                ViajeActualScreen(
                    onIrAEscanear = {
                        navController.navigate(EscanerQr) {
                            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                            launchSingleTop = true
                            restoreState = true
                        }
                    }
                )
            }
            composable<EscanerQr> { EscanerQrScreen() }
            composable<Billetera> { BilleteraScreen() }
        }
    }
}

// Provisional: cada pantalla la irá reemplazando en su paso.
@Composable
private fun EnConstruccion(nombre: String) {
    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(text = nombre, style = MaterialTheme.typography.headlineSmall)
    }
}
