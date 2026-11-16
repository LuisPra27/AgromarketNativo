package ec.uleam.fcvt.agromarket.ui.navigation

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import ec.uleam.fcvt.agromarket.ui.theme.coloresCabeceraCliente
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
    Pestania(MisPedidos, MisPedidos::class, "Mis pedidos", Icons.AutoMirrored.Filled.List),
    Pestania(Perfil, Perfil::class, "Perfil", Icons.Default.Person)
)

@OptIn(ExperimentalMaterial3Api::class)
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

    // Null cuando NO estamos en una pestania, o sea en Checkout o en
    // Seguimiento, que traen su propia cabecera con flecha de volver.
    val pestaniaActual = pestanias.firstOrNull { pestania ->
        destinoActual?.hierarchy?.any { it.hasRoute(pestania.clase) } == true
    }
    val carritoViewModel: CarritoViewModel = hiltViewModel()
    val cantidadCarrito by carritoViewModel.cantidadTotal.collectAsStateWithLifecycle()

    Scaffold(
        // Cero a proposito: las barras del sistema las absorben la
        // cabecera (que se dibuja bajo la de estado) y la NavigationBar
        // (bajo la de gestos). Con el valor por defecto se reservarian
        // ADEMAS aqui, y en Checkout y Seguimiento, que no llevan
        // cabecera de pestania, la suya propia quedaria empujada hacia
        // abajo con la barra de estado en blanco por encima.
        contentWindowInsets = WindowInsets(0),
        topBar = {
            // Solo en las pestanias. Checkout y Seguimiento ya tienen la
            // suya, asi que anadir otra encima daria dos cabeceras apiladas.
            // El modo repartidor ya tenia titulo por pestania y el del
            // cliente no: las cuatro pantallas empezaban sin nada arriba y
            // parecian a medio hacer.
            pestaniaActual?.let { pestania ->
                CenterAlignedTopAppBar(
                    title = { Text(pestania.etiqueta) },
                    colors = coloresCabeceraCliente()
                )
            }
        },
        bottomBar = {
            NavigationBar {
                pestanias.forEach { pestania ->
                    val seleccionada = pestania == pestaniaActual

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
                        // SIN saveState a proposito. Aqui la pila es
                        // Catalogo -> Carrito -> Checkout, y saveState guardaba
                        // esa pila entera; despues, al tocar la pestania
                        // Carrito (que navega con restoreState), Navigation la
                        // restauraba y volvia a poner CHECKOUT encima. O sea
                        // que el Carrito llevaba a Checkout. Ademas el carrito
                        // se vacia al crear el pedido, asi que no hay estado
                        // que valga la pena conservar.
                        navController.navigate(MisPedidos) {
                            popUpTo(navController.graph.findStartDestination().id)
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
