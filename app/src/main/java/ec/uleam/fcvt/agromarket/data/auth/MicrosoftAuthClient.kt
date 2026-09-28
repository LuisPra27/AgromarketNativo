package ec.uleam.fcvt.agromarket.data.auth

import android.app.Activity
import android.content.Context
import com.microsoft.identity.client.AuthenticationCallback
import com.microsoft.identity.client.IAuthenticationResult
import com.microsoft.identity.client.ISingleAccountPublicClientApplication
import com.microsoft.identity.client.PublicClientApplication
import com.microsoft.identity.client.SignInParameters
import com.microsoft.identity.client.exception.MsalException
import dagger.hilt.android.qualifiers.ApplicationContext
import ec.uleam.fcvt.agromarket.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class MicrosoftCancelado : Exception("Cancelaste el inicio de sesión con Microsoft.")

@Singleton
class MicrosoftAuthClient @Inject constructor(
    @ApplicationContext private val context: Context
) {

    private val candado = Mutex()
    private var aplicacion: ISingleAccountPublicClientApplication? = null

    private suspend fun obtenerAplicacion(): ISingleAccountPublicClientApplication =
        candado.withLock {
            aplicacion ?: withContext(Dispatchers.IO) {
                PublicClientApplication.createSingleAccountPublicClientApplication(
                    context,
                    R.raw.msal_config
                )
            }.also { aplicacion = it }
        }

    suspend fun iniciarSesion(activity: Activity): String {
        val msal = obtenerAplicacion()

        return suspendCancellableCoroutine { continuacion ->
            val parametros = SignInParameters.builder()
                .withActivity(activity)
                .withScopes(listOf("User.Read"))
                .withCallback(object : AuthenticationCallback {

                    override fun onSuccess(resultado: IAuthenticationResult) {
                        continuacion.resume(resultado.accessToken)
                    }

                    override fun onError(excepcion: MsalException) {
                        continuacion.resumeWithException(excepcion)
                    }

                    override fun onCancel() {
                        continuacion.resumeWithException(MicrosoftCancelado())
                    }
                })
                .build()

            msal.signIn(parametros)
        }
    }

    suspend fun cerrarSesionMicrosoft() {
        val msal = obtenerAplicacion()
        withContext(Dispatchers.IO) {
            runCatching { msal.signOut() }
        }
    }
}