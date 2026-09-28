package ec.uleam.fcvt.agromarket.ui.client

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import ec.uleam.fcvt.agromarket.data.carrito.CarritoRepository
import ec.uleam.fcvt.agromarket.data.remote.CatalogoApi
import ec.uleam.fcvt.agromarket.data.remote.dto.CategoriaDto
import ec.uleam.fcvt.agromarket.data.remote.dto.ProductoDto
import ec.uleam.fcvt.agromarket.util.mensajeApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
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

    val idsEnCarrito: StateFlow<Set<Int>> = carritoRepository.items
        .map { lista -> lista.map { it.producto.id }.toSet() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())

    fun agregar(producto: ProductoDto) = carritoRepository.agregar(producto)
    private data class Filtro(
        val categoriaId: Int? = null,
        val busqueda: String = "",
        val recarga: Int = 0
    )

    private val filtro = MutableStateFlow(Filtro())

    private val _estado = MutableStateFlow(CatalogoUiState())
    val estado: StateFlow<CatalogoUiState> = _estado.asStateFlow()

    init {
        cargarCategorias()
        observarFiltro()
    }

    private fun cargarCategorias() {
        viewModelScope.launch {
            val categorias = runCatching { catalogoApi.categorias() }.getOrElse { emptyList() }
            _estado.update { it.copy(categorias = categorias) }
        }
    }

    @OptIn(FlowPreview::class)
    private fun observarFiltro() {
        viewModelScope.launch {
            filtro
                .debounce(300)
                .distinctUntilChanged()
                .collectLatest { actual ->
                    _estado.update { it.copy(error = null) }
                    try {
                        val productos = catalogoApi.productos(
                            categoriaId = actual.categoriaId,
                            buscar = actual.busqueda.trim().ifBlank { null }
                        )
                        _estado.update {
                            it.copy(productos = productos, cargandoInicial = false, refrescando = false)
                        }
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
    }

    fun cambiarBusqueda(valor: String) {
        _estado.update { it.copy(busqueda = valor) }
        filtro.update { it.copy(busqueda = valor) }
    }

    fun seleccionarCategoria(categoriaId: Int?) {
        _estado.update { it.copy(categoriaSeleccionada = categoriaId) }
        filtro.update { it.copy(categoriaId = categoriaId) }
    }

    fun recargar() {
        filtro.update { it.copy(recarga = it.recarga + 1) }
    }

    fun limpiarError() {
        _estado.update { it.copy(error = null) }
    }
}