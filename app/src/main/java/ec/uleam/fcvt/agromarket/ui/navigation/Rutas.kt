package ec.uleam.fcvt.agromarket.ui.navigation

import kotlinx.serialization.Serializable

@Serializable
data object Catalogo

@Serializable
data object Carrito

@Serializable
data object MisPedidos

@Serializable
data object Perfil

@Serializable
data object Checkout

@Serializable
data class SeguimientoPedido(val pedidoId: Int)