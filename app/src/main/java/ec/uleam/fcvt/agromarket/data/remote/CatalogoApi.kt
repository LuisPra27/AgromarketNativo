package ec.uleam.fcvt.agromarket.data.remote

import ec.uleam.fcvt.agromarket.data.remote.dto.CategoriaDto
import ec.uleam.fcvt.agromarket.data.remote.dto.ProductoDto
import retrofit2.http.GET
import retrofit2.http.Query

interface CatalogoApi {

    @GET("productos")
    suspend fun productos(
        @Query("categoria_id") categoriaId: Int? = null,
        @Query("buscar") buscar: String? = null
    ): List<ProductoDto>

    @GET("categorias")
    suspend fun categorias(): List<CategoriaDto>
}