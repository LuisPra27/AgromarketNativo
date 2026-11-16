package ec.uleam.fcvt.agromarket.ui.courier

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Place
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import ec.uleam.fcvt.agromarket.ui.theme.coloresCabeceraRepartidor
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
        // Cero a proposito: las barras del sistema las absorben la
        // cabecera (que se dibuja bajo la de estado) y la NavigationBar
        // (bajo la de gestos). Con el valor por defecto se reservarian
        // ADEMAS aqui, y en Checkout y Seguimiento, que no llevan
        // cabecera de pestania, la suya propia quedaria empujada hacia
        // abajo con la barra de estado en blanco por encima.
        contentWindowInsets = WindowInsets(0),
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
                colors = coloresCabeceraRepartidor()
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
            composable<EscanerQr> {
                EscanerQrScreen(
                    onIrABilletera = {
                        navController.navigate(Billetera) {
                            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                            launchSingleTop = true
                            restoreState = true
                        }
                    }
                )
            }
            composable<Billetera> { BilleteraScreen() }
        }
    }
}
