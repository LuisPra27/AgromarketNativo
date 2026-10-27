package ec.uleam.fcvt.agromarket.ui.components

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.core.content.ContextCompat
import androidx.compose.ui.platform.LocalContext

// Composable sin UI: solo provoca el dialogo del sistema una vez.
@Composable
fun PedirPermisoNotificaciones() {
    // En API 26-32 el permiso no existe: basta declararlo en el manifest.
    // La condicion es constante durante todo el proceso, asi que este return
    // temprano no desestabiliza la composicion.
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return

    val contexto = LocalContext.current

    val lanzador = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        // Conceda o no, la app funciona igual: sin permiso simplemente no se
        // dibujan avisos. El token se registra de todas formas, porque pedirlo
        // no depende de este permiso.
    }

    LaunchedEffect(Unit) {
        val concedido = ContextCompat.checkSelfPermission(
            contexto,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED

        if (!concedido) lanzador.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
}