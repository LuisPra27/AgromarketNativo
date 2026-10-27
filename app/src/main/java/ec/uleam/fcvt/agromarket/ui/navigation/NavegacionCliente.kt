package ec.uleam.fcvt.agromarket.ui.navigation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import ec.uleam.fcvt.agromarket.data.push.DestinoPush
import ec.uleam.fcvt.agromarket.ui.client.CarritoScreen
import ec.uleam.fcvt.agromarket.ui.client.CarritoViewModel
import ec.uleam.fcvt.agromarket.ui.client.CatalogoScreen
import ec.uleam.fcvt.agromarket.ui.client.CheckoutScreen
import ec.uleam.fcvt.agromarket.ui.client.MisPedidosScreen
import ec.uleam.fcvt.agromarket.ui.client.PerfilScreen
import ec.uleam.fcvt.agromarket.ui.client.SeguimientoPedidoScreen
import kotlin.reflect.KClass

private data class Pestania(
    val ruta: Any,
    val clase: KClass<*>,
    val etiqueta: String,
    val icono: ImageVector
)

private val pestanias = listOf(
    Pestania(Catalogo, Catalogo::class, "Catálogo", Icons.Default.Home),
    Pestania(Carrito, Carrito::class, "Carrito", Icons.Default.ShoppingCart),
    Pestania(MisPedidos, MisPedidos::class, "Mis pedidos", Icons.Default.List),
    Pestania(Perfil, Perfil::class, "Perfil", Icons.Default.Person)
)

@Composable
fun NavegacionCliente(
    onCerrarSesion: () -> Unit,
    onIrARepartidor: () -> Unit,
    destinoPush: DestinoPush? = null,
    onDestinoConsumido: () -> Unit = {}
) {

    val navController = rememberNavController()

    LaunchedEffect(destinoPush) {
        when (destinoPush) {
            is DestinoPush.Pedido -> {
                // Dos saltos: primero la pestaña Mis pedidos, luego el
                // seguimiento encima. Asi el boton Atras deja al usuario en
                // su lista de pedidos y no en el Catalogo.
                navController.navigate(MisPedidos) {
                    popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                    launchSingleTop = true
                    restoreState = true
                }
                navController.navigate(SeguimientoPedido(destinoPush.pedidoId))
            }

            DestinoPush.PerfilUsuario -> navController.navigate(Perfil) {
                popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                launchSingleTop = true
                restoreState = true
            }

            // null, o un destino del modo repartidor que aqui no toca.
            else -> return@LaunchedEffect
        }
        onDestinoConsumido()
    }
    val entrada by navController.currentBackStackEntryAsState()
    val destinoActual = entrada?.destination
    val carritoViewModel: CarritoViewModel = hiltViewModel()
    val cantidadCarrito by carritoViewModel.cantidadTotal.collectAsStateWithLifecycle()

    Scaffold(
        bottomBar = {
            NavigationBar {
                pestanias.forEach { pestania ->
                    val seleccionada = destinoActual?.hierarchy?.any { it.hasRoute(pestania.clase) } == true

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
                            if (pestania.clase == Carrito::class && cantidadCarrito > 0) {
                                BadgedBox(badge = { Badge { Text("$cantidadCarrito") } }) {
                                    Icon(pestania.icono, contentDescription = pestania.etiqueta)
                                }
                            } else {
                                Icon(pestania.icono, contentDescription = pestania.etiqueta)
                            }
                        },
                    )
                }
            }
        }
    ) { relleno ->
        NavHost(
            navController = navController,
            startDestination = Catalogo,
            modifier = Modifier.padding(relleno)
        ) {
            composable<Catalogo> { CatalogoScreen() }
            composable<Carrito> {
                CarritoScreen(
                    onSeguirComprando = {
                        navController.navigate(Catalogo) {
                            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                            launchSingleTop = true
                            restoreState = true
                        }
                    },
                    onIrAPagar = { navController.navigate(Checkout) }
                )
            }
            composable<Checkout> {
                CheckoutScreen(
                    onAtras = { navController.popBackStack() },
                    onPedidoCreado = {
                        navController.navigate(MisPedidos) {
                            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                            launchSingleTop = true
                        }
                    }
                )
            }
            composable<MisPedidos> {
                MisPedidosScreen(
                    onAbrirPedido = { pedidoId -> navController.navigate(SeguimientoPedido(pedidoId)) }
                )
            }
            composable<SeguimientoPedido> { entrada ->
                val ruta = entrada.toRoute<SeguimientoPedido>()
                SeguimientoPedidoScreen(
                    pedidoId = ruta.pedidoId,
                    onAtras = { navController.popBackStack() }
                )
            }
            composable<Perfil> {
                PerfilScreen(
                    onCerrarSesion = onCerrarSesion,
                    onIrARepartidor = onIrARepartidor
                )
            }
        }
    }
}

// Provisional: cada pantalla real la irá reemplazando en su sección.
@Composable
private fun EnConstruccion(nombre: String, onCerrarSesion: (() -> Unit)? = null) {
    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(text = nombre, style = MaterialTheme.typography.headlineSmall)
        if (onCerrarSesion != null) {
            Spacer(Modifier.height(24.dp))
            Button(onClick = onCerrarSesion) { Text("Cerrar sesión") }
        }
    }
}