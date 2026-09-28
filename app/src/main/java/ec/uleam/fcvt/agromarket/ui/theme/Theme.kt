package ec.uleam.fcvt.agromarket.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable

private val EsquemaClaro = lightColorScheme(
    primary = Verde,
    onPrimary = Blanco,
    secondary = Naranja,
    onSecondary = Blanco,
    tertiary = VerdeClaro,
    onTertiary = Blanco,
    background = Fondo,
    onBackground = Negro,
    surface = Blanco,
    onSurface = Negro,
    surfaceVariant = GrisClaro,
    onSurfaceVariant = GrisOscuro,
    outline = GrisMedio,
    error = RojoError,
    onError = Blanco
)

@Composable
fun AgromarketTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = EsquemaClaro,
        typography = Typography,
        content = content
    )
}