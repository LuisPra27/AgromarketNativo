package ec.uleam.fcvt.agromarket.data.realtime

// Lo que la app necesita saber de un evento de Reverb, ya traducido: ni el
// nombre del canal ni el JSON crudo salen de data/realtime.
sealed interface EventoRealtime {

    // Canal publico "repartidores". Hay un pedido nuevo para repartir.
    data class PedidoListoParaDelivery(val pedidoId: Int) : EventoRealtime

    // Canal privado "usuario.{id}". El admin resolvio la postulacion.
    data object RepartidorAprobado : EventoRealtime

    data object RepartidorRechazado : EventoRealtime

    // Canal privado "usuario.{id}". El balance del repartidor cambio: o
    // acaba de entregar, o el admin le pago y lo dejo en cero. El segundo es
    // el que importa, porque ocurre en Filament, en otro dispositivo.
    //
    // `porPago` distingue los dos casos: tras un pago hay que recargar
    // ademas la lista de viajes, porque todos pasan a "cobrados".
    data class BalanceActualizado(val porPago: Boolean) : EventoRealtime
}
