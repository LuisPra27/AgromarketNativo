package ec.uleam.fcvt.agromarket.ui.components

import androidx.compose.ui.graphics.Color
import ec.uleam.fcvt.agromarket.data.remote.dto.EstadoRepartidor
import ec.uleam.fcvt.agromarket.ui.theme.Advertencia
import ec.uleam.fcvt.agromarket.ui.theme.Exito
import ec.uleam.fcvt.agromarket.ui.theme.GrisMedio
import ec.uleam.fcvt.agromarket.ui.theme.RojoError

val EstadoRepartidor.etiqueta: String
    get() = when (this) {
        EstadoRepartidor.NO_POSTULADO -> "No postulado"
        EstadoRepartidor.PENDIENTE -> "⏳ Solicitud en revisión"
        EstadoRepartidor.APROBADO -> "✅ Repartidor aprobado"
        EstadoRepartidor.RECHAZADO -> "❌ Solicitud rechazada"
        EstadoRepartidor.DESCONOCIDO -> "Estado no reconocido"
    }

val EstadoRepartidor.color: Color
    get() = when (this) {
        EstadoRepartidor.NO_POSTULADO, EstadoRepartidor.DESCONOCIDO -> GrisMedio
        EstadoRepartidor.PENDIENTE -> Advertencia
        EstadoRepartidor.APROBADO -> Exito
        EstadoRepartidor.RECHAZADO -> RojoError
    }

// El backend aplica esta misma regla; aquí solo evita ofrecer un botón que fallaría.
val EstadoRepartidor.puedePostular: Boolean
    get() = this == EstadoRepartidor.NO_POSTULADO || this == EstadoRepartidor.RECHAZADO