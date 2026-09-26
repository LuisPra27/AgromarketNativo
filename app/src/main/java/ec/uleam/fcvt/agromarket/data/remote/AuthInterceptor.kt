package ec.uleam.fcvt.agromarket.data.remote

import ec.uleam.fcvt.agromarket.data.session.SessionEvents
import ec.uleam.fcvt.agromarket.data.session.TokenHolder
import okhttp3.Interceptor
import okhttp3.Response
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AuthInterceptor @Inject constructor(
    private val tokenHolder: TokenHolder,
    private val sessionEvents: SessionEvents
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val peticion = chain.request().newBuilder()
            .header("Accept", "application/json")
            .apply {
                tokenHolder.obtener()?.let { header("Authorization", "Bearer $it") }
            }
            .build()

        val respuesta = chain.proceed(peticion)

        if (respuesta.code == 401) {
            sessionEvents.notificarSesionExpirada()
        }

        return respuesta
    }
}