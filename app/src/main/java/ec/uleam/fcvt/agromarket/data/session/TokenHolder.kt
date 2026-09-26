package ec.uleam.fcvt.agromarket.data.session

import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class TokenHolder @Inject constructor() {

    @Volatile
    private var token: String? = null

    fun obtener(): String? = token

    fun actualizar(nuevo: String?) {
        token = nuevo
    }
}