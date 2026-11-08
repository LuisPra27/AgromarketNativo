package ec.uleam.fcvt.agromarket.data.remote

import ec.uleam.fcvt.agromarket.data.remote.dto.CategoriaDto
import ec.uleam.fcvt.agromarket.data.remote.dto.ProductoDto
import retrofit2.http.GET

interface CatalogoApi {

    // Sin parametros: el catalogo se pide entero UNA vez y el filtrado por
    // categoria y texto es local (ver CatalogoViewModel.aplicarFiltros).
    //
    // El endpoint del backend sigue aceptando ?categoria_id y ?buscar, pero
    // tenerlos aqui sin usar era firma muerta: viajaban siempre nulos. El dia
    // que el catalogo crezca lo bastante para paginar habra que rediseñar esta
    // llamada entera, no reactivar estos dos.
    @GET("productos")
    suspend fun productos(): List<ProductoDto>

    @GET("categorias")
    suspend fun categorias(): List<CategoriaDto>
}