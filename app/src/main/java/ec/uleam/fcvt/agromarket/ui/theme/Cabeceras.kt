package ec.uleam.fcvt.agromarket.ui.theme

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TopAppBarColors
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable

/**
 * Los colores de las cabeceras, en UN solo sitio.
 *
 * Por defecto Material 3 pinta la TopAppBar del color de la superficie, o sea
 * casi blanco, asi que la cabecera no se distinguia del contenido. Las dos de
 * aqui van con color de marca, y el par container/content va JUNTO a proposito:
 * poner el fondo sin poner el color del texto y de los iconos es como se
 * consigue texto oscuro sobre verde oscuro.
 *
 * Son dos funciones y no una con parametro porque el color no es decoracion:
 * el naranja es la senal de que estas en el OTRO modo, y tenerlos separados
 * hace que cada pantalla declare a que mundo pertenece.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun coloresCabeceraCliente(): TopAppBarColors = TopAppBarDefaults.topAppBarColors(
    containerColor = MaterialTheme.colorScheme.primary,
    titleContentColor = MaterialTheme.colorScheme.onPrimary,
    navigationIconContentColor = MaterialTheme.colorScheme.onPrimary,
    actionIconContentColor = MaterialTheme.colorScheme.onPrimary
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun coloresCabeceraRepartidor(): TopAppBarColors = TopAppBarDefaults.topAppBarColors(
    containerColor = MaterialTheme.colorScheme.secondary,
    titleContentColor = MaterialTheme.colorScheme.onSecondary,
    navigationIconContentColor = MaterialTheme.colorScheme.onSecondary,
    actionIconContentColor = MaterialTheme.colorScheme.onSecondary
)
