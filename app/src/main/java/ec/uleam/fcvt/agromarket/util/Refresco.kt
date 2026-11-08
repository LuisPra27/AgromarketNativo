package ec.uleam.fcvt.agromarket.util

import kotlin.time.Duration.Companion.seconds

// Cada pantalla que espera un cambio hecho por otra persona (el admin aprueba,
// otro repartidor acepta) pregunta en bucle mientras está visible. El valor
// estaba escrito a mano en cada una —10 s en dos, 15 s en otras dos— sin
// ninguna razón para la diferencia.
//
// Las pantallas que solo cambian por una acción del propio usuario NO deben
// usar esto: les basta cargar al entrar más el gesto de refrescar.
val INTERVALO_REFRESCO = 10.seconds
