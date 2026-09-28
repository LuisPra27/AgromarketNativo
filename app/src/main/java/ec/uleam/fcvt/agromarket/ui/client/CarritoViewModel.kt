package ec.uleam.fcvt.agromarket.ui.client

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import ec.uleam.fcvt.agromarket.data.carrito.CarritoRepository
import ec.uleam.fcvt.agromarket.data.carrito.ItemCarrito
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import java.math.BigDecimal
import javax.inject.Inject

@HiltViewModel
class CarritoViewModel @Inject constructor(
    private val carritoRepository: CarritoRepository
) : ViewModel() {

    val items: StateFlow<List<ItemCarrito>> = carritoRepository.items

    val cantidadTotal: StateFlow<Int> = carritoRepository.cantidadTotal
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    val total: StateFlow<BigDecimal> = carritoRepository.total
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), BigDecimal.ZERO)

    fun cambiarCantidad(productoId: Int, cantidad: Int) =
        carritoRepository.cambiarCantidad(productoId, cantidad)

    fun quitar(productoId: Int) = carritoRepository.quitar(productoId)

    fun vaciar() = carritoRepository.vaciar()
}