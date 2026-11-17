package ec.uleam.fcvt.agromarket.data.push

import android.content.Intent

// A donde lleva el toque de una notificacion. Traduce los "tipo" del backend
// a destinos de la app, para que la navegacion no tenga que conocer strings.
sealed interface DestinoPush {

    // Si es true, hay que entrar en modo repartidor antes de navegar.
    val esDeRepartidor: Boolean

    data class Pedido(val pedidoId: Int) : DestinoPush {
        override val esDeRepartidor = false
    }

    data object PerfilUsuario : DestinoPush {
        override val esDeRepartidor = false
    }

    data object ViajesRepartidor : DestinoPush {
        override val esDeRepartidor = true
    }

    data object BilleteraRepartidor : DestinoPush {
        override val esDeRepartidor = true
    }
}

// Los ocho "tipo" que manda el backend hoy. El que los envia es
// FcmPushService::enviar, llamado desde PedidoAprobacionService,
// PedidoController, ProduccionResource, UsuarioResource y
// DeliveryResource.
// Un tipo nuevo o desconocido devuelve null: la
// notificacion se ve, y el toque simplemente abre la app donde estaba.
fun destinoDesdeIntent(intent: Intent?): DestinoPush? {
    val tipo = intent?.getStringExtra(AgromarketMessagingService.EXTRA_TIPO) ?: return null
    val pedidoId = intent.getStringExtra(AgromarketMessagingService.EXTRA_PEDIDO_ID)?.toIntOrNull()

    return when (tipo) {
        "pedido_aprobado",
        "pedido_en_camino",
        // El repartidor no pudo entregar y el administrador acepto la
        // devolucion: el pedido vuelve a estar esperando repartidor. Lleva al
        // seguimiento, que es donde el cliente ve en que punto esta.
        "pedido_reasignado",
        "pedido_entregado" -> pedidoId?.let { DestinoPush.Pedido(it) }

        // Estos dos mandan usuario_id, no pedido_id: no hay pedido que abrir,
        // el sitio donde se ve el cambio es el Perfil.
        "repartidor_aprobado",
        "repartidor_rechazado" -> DestinoPush.PerfilUsuario

        "nuevo_pedido" -> DestinoPush.ViajesRepartidor
        "incentivo_acreditado" -> DestinoPush.BilleteraRepartidor

        else -> null
    }
}
