package ec.uleam.fcvt.agromarket.data.carrito

import ec.uleam.fcvt.agromarket.data.remote.dto.ProductoDto
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import java.math.BigDecimal
import javax.inject.Inject
import javax.inject.Singleton

data class ItemCarrito(
    val producto: ProductoDto,
    val cantidad: Int
) {
    val subtotal: BigDecimal get() = producto.precio.multiply(BigDecimal(cantidad))
}

@Singleton
class CarritoRepository @Inject constructor() {

    private val _items = MutableStateFlow<List<ItemCarrito>>(emptyList())
    val items: StateFlow<List<ItemCarrito>> = _items.asStateFlow()

    val cantidadTotal: Flow<Int> = items.map { lista -> lista.sumOf { it.cantidad } }

    val total: Flow<BigDecimal> = items.map { lista ->
        lista.fold(BigDecimal.ZERO) { acumulado, item -> acumulado + item.subtotal }
    }

    fun agregar(producto: ProductoDto) {
        if (producto.stock <= 0) return

        _items.update { lista ->
            val existente = lista.find { it.producto.id == producto.id }
            if (existente == null) {
                lista + ItemCarrito(producto = producto, cantidad = 1)
            } else {
                lista.map {
                    if (it.producto.id == producto.id) {
                        it.copy(cantidad = (it.cantidad + 1).coerceAtMost(producto.stock))
                    } else {
                        it
                    }
                }
            }
        }
    }

    // La cantidad siempre queda entre 1 y el stock. Para eliminar está quitar().
    fun cambiarCantidad(productoId: Int, cantidad: Int) {
        _items.update { lista ->
            lista.map {
                if (it.producto.id == productoId) {
                    it.copy(cantidad = cantidad.coerceIn(1, it.producto.stock))
                } else {
                    it
                }
            }
        }
    }

    fun quitar(productoId: Int) {
        _items.update { lista -> lista.filter { it.producto.id != productoId } }
    }

    fun vaciar() {
        _items.value = emptyList()
    }
}
