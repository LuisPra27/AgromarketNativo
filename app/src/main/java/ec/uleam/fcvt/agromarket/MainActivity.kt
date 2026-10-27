package ec.uleam.fcvt.agromarket

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.util.Consumer
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dagger.hilt.android.AndroidEntryPoint
import ec.uleam.fcvt.agromarket.data.push.DestinoPush
import ec.uleam.fcvt.agromarket.data.push.destinoDesdeIntent
import ec.uleam.fcvt.agromarket.data.remote.dto.EstadoRepartidor
import ec.uleam.fcvt.agromarket.data.session.EstadoSesion
import ec.uleam.fcvt.agromarket.ui.SesionViewModel
import ec.uleam.fcvt.agromarket.ui.courier.NavegacionRepartidor
import ec.uleam.fcvt.agromarket.ui.auth.LoginScreen
import ec.uleam.fcvt.agromarket.ui.auth.CompletarPerfilScreen
import ec.uleam.fcvt.agromarket.ui.components.PedirPermisoNotificaciones
import ec.uleam.fcvt.agromarket.ui.navigation.NavegacionCliente
import ec.uleam.fcvt.agromarket.ui.theme.AgromarketTheme

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        // Antes de super.onCreate: tiene que engancharse al arranque de la ventana.
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            AgromarketTheme {
                Raiz()
            }
        }
    }
}

@Composable
private fun Raiz(viewModel: SesionViewModel = hiltViewModel()) {

    val estado by viewModel.estado.collectAsStateWithLifecycle()

    when (val actual = estado) {
        EstadoSesion.Cargando -> PantallaCargando()

        EstadoSesion.SinSesion -> LoginScreen()

        is EstadoSesion.PerfilIncompleto -> CompletarPerfilScreen(
            nombreCompleto = actual.usuario.nombreCompleto
        )

        is EstadoSesion.Activa -> {
            // Se pide ya con sesion: el dialogo tiene sentido para el usuario
            // porque los avisos son sobre SUS pedidos.
            PedirPermisoNotificaciones()

            var enModoRepartidor by rememberSaveable { mutableStateOf(false) }
            val esRepartidor = actual.usuario.estadoRepartidor == EstadoRepartidor.APROBADO
            var destinoPush by rememberDestinoPush()

            LaunchedEffect(destinoPush, esRepartidor) {
                val destino = destinoPush ?: return@LaunchedEffect
                when {
                    // Un aviso del otro modo: primero cambiar de modo; el
                    // destino se consume despues, ya dentro de ese NavHost.
                    destino.esDeRepartidor && esRepartidor -> enModoRepartidor = true
                    // Aviso de repartidor para quien no lo es (no deberia
                    // pasar): se descarta, si no se quedaria atascado.
                    destino.esDeRepartidor -> destinoPush = null
                    // Aviso de cliente mientras esta en modo repartidor.
                    else -> enModoRepartidor = false
                }
            }

            if (enModoRepartidor && esRepartidor) {
                // El botón Atrás del sistema sale del modo, no de la app.
                BackHandler { enModoRepartidor = false }
                NavegacionRepartidor(
                    onSalir = { enModoRepartidor = false },
                    destinoPush = destinoPush,
                    onDestinoConsumido = { destinoPush = null }
                )
            } else {
                NavegacionCliente(
                    onCerrarSesion = viewModel::cerrarSesion,
                    onIrARepartidor = { enModoRepartidor = true },
                    destinoPush = destinoPush,
                    onDestinoConsumido = { destinoPush = null }
                )
            }
        }
    }
}

// Vigila el Intent de la Activity: el inicial (app cerrada) y los que lleguen
// por onNewIntent (app viva). Es el equivalente al emisor de navegacion que el
// Expo tenia en AuthContext.
@Composable
private fun rememberDestinoPush(): MutableState<DestinoPush?> {
    val actividad = LocalActivity.current as ComponentActivity

    val destino = remember {
        val inicial = destinoDesdeIntent(actividad.intent)
        // Vaciar los extras evita que una rotacion o una recreacion del
        // proceso vuelvan a abrir el mismo pedido.
        actividad.intent?.replaceExtras(null as Bundle?)
        mutableStateOf(inicial)
    }

    DisposableEffect(actividad) {
        val escucha = Consumer<Intent> { nuevo -> destino.value = destinoDesdeIntent(nuevo) }
        actividad.addOnNewIntentListener(escucha)
        onDispose { actividad.removeOnNewIntentListener(escucha) }
    }

    return destino
}

@Composable
private fun PantallaCargando() {
    Scaffold { relleno ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(relleno),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
        }
    }
}

// Provisional: se irá cuando exista la navegación real.
@Composable
private fun Provisional(texto: String, onCerrarSesion: () -> Unit) {
    Scaffold { relleno ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(relleno)
                .padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(text = texto, textAlign = TextAlign.Center)
            Spacer(Modifier.height(24.dp))
            Button(onClick = onCerrarSesion) {
                Text("Cerrar sesión")
            }
        }
    }
}