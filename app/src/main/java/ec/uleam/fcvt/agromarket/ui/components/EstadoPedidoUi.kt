package ec.uleam.fcvt.agromarket.ui.components

import androidx.compose.ui.graphics.Color
import ec.uleam.fcvt.agromarket.data.remote.dto.EstadoPedido
import ec.uleam.fcvt.agromarket.data.remote.dto.MetodoEntrega
import ec.uleam.fcvt.agromarket.ui.theme.Advertencia
import ec.uleam.fcvt.agromarket.ui.theme.Exito
import ec.uleam.fcvt.agromarket.ui.theme.GrisMedio
import ec.uleam.fcvt.agromarket.ui.theme.Info
import ec.uleam.fcvt.agromarket.ui.theme.Naranja
import ec.uleam.fcvt.agromarket.ui.theme.NaranjaClaro
import ec.uleam.fcvt.agromarket.ui.theme.RojoError

// Único sitio donde se decide cómo se ve cada estado.
//
// Hace falta el método de entrega porque el backend usa UN MISMO estado,
// listo_para_delivery, para los dos: en un pedido de retiro no hay delivery
// ninguno y el cliente tiene que ir al local. Es función y no propiedad para
// que ningún sitio pueda olvidarse de pasarlo.
fun EstadoPedido.etiqueta(metodo: MetodoEntrega): String = when (this) {
    EstadoPedido.PENDIENTE_PAGO -> "⏳ Pendiente de pago"
    EstadoPedido.PENDIENTE_VALIDACION -> "⏳ Pendiente de validación"
    EstadoPedido.RECHAZADO -> "❌ Rechazado"
    EstadoPedido.PREPARANDO -> "👨‍🍳 Preparando"
    EstadoPedido.LISTO_PARA_DELIVERY ->
        if (metodo == MetodoEntrega.DELIVERY) "📦 Listo para delivery"
        else "🏪 Listo para retirar"
    EstadoPedido.EN_CAMINO -> "🛵 En camino"
    EstadoPedido.ENTREGADO -> "✅ Entregado"
    EstadoPedido.CANCELADO -> "🚫 Cancelado"
    EstadoPedido.DESCONOCIDO -> "Estado no reconocido"
}

val EstadoPedido.color: Color
    get() = when (this) {
        EstadoPedido.PENDIENTE_PAGO, EstadoPedido.PENDIENTE_VALIDACION -> Advertencia
        EstadoPedido.RECHAZADO, EstadoPedido.CANCELADO -> RojoError
        EstadoPedido.PREPARANDO -> Info
        EstadoPedido.LISTO_PARA_DELIVERY -> NaranjaClaro
        EstadoPedido.EN_CAMINO -> Naranja
        EstadoPedido.ENTREGADO -> Exito
        EstadoPedido.DESCONOCIDO -> GrisMedio
    }