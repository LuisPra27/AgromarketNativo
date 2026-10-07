package ec.uleam.fcvt.agromarket

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dagger.hilt.android.AndroidEntryPoint
import ec.uleam.fcvt.agromarket.data.remote.dto.EstadoRepartidor
import ec.uleam.fcvt.agromarket.data.session.EstadoSesion
import ec.uleam.fcvt.agromarket.ui.SesionViewModel
import ec.uleam.fcvt.agromarket.ui.courier.NavegacionRepartidor
import ec.uleam.fcvt.agromarket.ui.auth.LoginScreen
import ec.uleam.fcvt.agromarket.ui.auth.CompletarPerfilScreen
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
            var enModoRepartidor by rememberSaveable { mutableStateOf(false) }
            val esRepartidor = actual.usuario.estadoRepartidor == EstadoRepartidor.APROBADO

            if (enModoRepartidor && esRepartidor) {
                // El botón Atrás del sistema sale del modo, no de la app.
                BackHandler { enModoRepartidor = false }
                NavegacionRepartidor(onSalir = { enModoRepartidor = false })
            } else {
                NavegacionCliente(
                    onCerrarSesion = viewModel::cerrarSesion,
                    onIrARepartidor = { enModoRepartidor = true }
                )
            }
        }
    }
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