package ec.uleam.fcvt.agromarket.data.remote.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.math.BigDecimal

@Serializable
data class CategoriaDto(
    val id: Int,
    val nombre: String,
    val descripcion: String? = null
)

@Serializable
data class ProductoDto(
    val id: Int,
    @SerialName("categoria_id") val categoriaId: Int,
    val nombre: String,
    @Serializable(with = FlexibleBigDecimalSerializer::class) val precio: BigDecimal,
    val stock: Int,
    @SerialName("imagen_url") val imagenUrl: String? = null,
    val categoria: CategoriaDto? = null
)