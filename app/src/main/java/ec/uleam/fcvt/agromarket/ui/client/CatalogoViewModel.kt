package ec.uleam.fcvt.agromarket.ui.client

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import ec.uleam.fcvt.agromarket.data.carrito.CarritoRepository
import ec.uleam.fcvt.agromarket.data.remote.CatalogoApi
import ec.uleam.fcvt.agromarket.data.remote.dto.CategoriaDto
import ec.uleam.fcvt.agromarket.data.remote.dto.ProductoDto
import ec.uleam.fcvt.agromarket.util.mensajeApi
import ec.uleam.fcvt.agromarket.util.sinTildes
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import javax.inject.Inject

data class CatalogoUiState(
    val productos: List<ProductoDto> = emptyList(),
    val categorias: List<CategoriaDto> = emptyList(),
    val categoriaSeleccionada: Int? = null,
    val busqueda: String = "",
    val cargandoInicial: Boolean = true,
    val refrescando: Boolean = false,
    val error: String? = null
)

@HiltViewModel
class CatalogoViewModel @Inject constructor(
    private val catalogoApi: CatalogoApi,
    private val carritoRepository: CarritoRepository,
    private val json: Json
) : ViewModel() {

    // El catálogo completo, tal como vino del servidor. La lista que ve la
    // pantalla sale de filtrar esta, sin volver a pedir nada.
    private var todos: List<ProductoDto> = emptyList()

    private val _estado = MutableStateFlow(CatalogoUiState())
    val estado: StateFlow<CatalogoUiState> = _estado.asStateFlow()

    val idsEnCarrito: StateFlow<Set<Int>> = carritoRepository.items
        .map { lista -> lista.map { it.producto.id }.toSet() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())

    init {
        cargarCategorias()
        cargarProductos()
    }

    fun cambiarBusqueda(valor: String) {
        _estado.update { it.copy(busqueda = valor) }
        aplicarFiltros()
    }

    fun seleccionarCategoria(categoriaId: Int?) {
        _estado.update { it.copy(categoriaSeleccionada = categoriaId) }
        aplicarFiltros()
    }

    fun recargar() {
        _estado.update { it.copy(refrescando = true) }
        cargarProductos()
    }

    fun agregar(producto: ProductoDto) = carritoRepository.agregar(producto)

    fun limpiarError() {
        _estado.update { it.copy(error = null) }
    }

    private fun cargarCategorias() {
        viewModelScope.launch {
            val categorias = runCatching { catalogoApi.categorias() }.getOrElse { emptyList() }
            _estado.update { it.copy(categorias = categorias) }
        }
    }

    private fun cargarProductos() {
        viewModelScope.launch {
            try {
                todos = catalogoApi.productos()
                _estado.update {
                    it.copy(cargandoInicial = false, refrescando = false, error = null)
                }
                aplicarFiltros()
            } catch (e: Exception) {
                _estado.update {
                    it.copy(
                        cargandoInicial = false,
                        refrescando = false,
                        error = e.mensajeApi(json, "No se pudieron cargar los productos.")
                    )
                }
            }
        }
    }

    // Filtra en memoria: sin red, sin debounce y sin esperas.
    private fun aplicarFiltros() {
        val actual = _estado.value
        val texto = actual.busqueda.trim()
        // Se normaliza UNA vez, fuera del bucle: dentro se haria por cada
        // producto y en cada tecla.
        val buscado = texto.sinTildes()

        val filtrados = todos.filter { producto ->
            val coincideCategoria = actual.categoriaSeleccionada == null ||
                    producto.categoriaId == actual.categoriaSeleccionada

            val coincideTexto = texto.isBlank() ||
                    producto.nombre.sinTildes().contains(buscado, ignoreCase = true)

            coincideCategoria && coincideTexto
        }

        _estado.update { it.copy(productos = filtrados) }
    }
}