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
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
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
fun NavegacionCliente(onCerrarSesion: () -> Unit) {

    val navController = rememberNavController()
    val entrada by navController.currentBackStackEntryAsState()
    val destinoActual = entrada?.destination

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
                        icon = { Icon(pestania.icono, contentDescription = pestania.etiqueta) },
                        label = { Text(pestania.etiqueta) }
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
            composable<Catalogo> { EnConstruccion("Catálogo") }
            composable<Carrito> { EnConstruccion("Carrito") }
            composable<MisPedidos> { EnConstruccion("Mis pedidos") }
            composable<Perfil> { EnConstruccion("Perfil", onCerrarSesion) }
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