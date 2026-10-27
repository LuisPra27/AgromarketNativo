package ec.uleam.fcvt.agromarket.data.push

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.content.getSystemService
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import dagger.hilt.android.AndroidEntryPoint
import ec.uleam.fcvt.agromarket.MainActivity
import ec.uleam.fcvt.agromarket.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class AgromarketMessagingService : FirebaseMessagingService() {

    @Inject lateinit var pushTokenRepository: PushTokenRepository

    // El servicio vive lo que dura el mensaje, asi que no hay lifecycleScope.
    // Si el proceso muere antes de guardar, no se pierde nada: en 8.4 la app
    // vuelve a pedir el token al entrar en sesion.
    private val alcance = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    // Deprecado a proposito, igual que getToken() en PushTokenRepository: nos
    // quedamos en el modelo de registration token y no migramos al Firebase
    // Installation ID (onRegistered). Ahi esta el motivo completo.
    @Suppress("OVERRIDE_DEPRECATION")
    override fun onNewToken(token: String) {
        alcance.launch { pushTokenRepository.guardarTokenLocal(token) }
    }

    // Solo se llama con la app en PRIMER PLANO. En segundo plano o cerrada, la
    // notificacion la dibuja el SDK con los meta-data del manifest.
    override fun onMessageReceived(mensaje: RemoteMessage) {
        val titulo = mensaje.notification?.title
            ?: mensaje.data["title"]
            ?: return
        val cuerpo = mensaje.notification?.body
            ?: mensaje.data["body"].orEmpty()

        mostrar(titulo, cuerpo, mensaje.data)
    }

    private fun mostrar(titulo: String, cuerpo: String, datos: Map<String, String>) {
        // areNotificationsEnabled cubre las dos cosas: el permiso de API 33+ y
        // que el usuario no haya silenciado la app a mano. checkSelfPermission
        // NO sirve aqui: en API 26-32 POST_NOTIFICATIONS no existe y devolveria
        // denegado, dejando la app muda en esos dispositivos.
        if (!NotificationManagerCompat.from(this).areNotificationsEnabled()) return

        val pedidoId = datos["pedido_id"]?.toIntOrNull()

        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            // Los extras van como String, igual que los pone el SDK cuando la
            // notificacion la dibuja el en segundo plano: el payload de FCM es
            // un mapa de strings. Si aqui guardaramos un Int, el mismo dato
            // llegaria con dos tipos segun el camino.
            putExtra(EXTRA_TIPO, datos["tipo"])
            putExtra(EXTRA_PEDIDO_ID, datos["pedido_id"])
        }

        // Un PendingIntent es permiso para que OTRO proceso (la barra de
        // notificaciones) lance este Intent en nuestro nombre. IMMUTABLE es
        // obligatorio desde API 31 y correcto aqui: los extras los ponemos
        // nosotros. UPDATE_CURRENT hace que un segundo aviso del mismo pedido
        // reutilice el PendingIntent pero con los extras nuevos.
        val pendiente = PendingIntent.getActivity(
            this,
            pedidoId ?: 0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notificacion = NotificationCompat.Builder(this, getString(R.string.canal_pedidos_id))
            .setSmallIcon(R.drawable.ic_notificacion)
            .setColor(ContextCompat.getColor(this, R.color.verde_agromarket))
            .setContentTitle(titulo)
            .setContentText(cuerpo)
            .setStyle(NotificationCompat.BigTextStyle().bigText(cuerpo))
            .setAutoCancel(true)
            .setContentIntent(pendiente)
            .build()

        // El id agrupa: dos avisos del mismo pedido se reemplazan en vez de
        // apilarse. Sin pedido_id, todos comparten el id generico.
        getSystemService<NotificationManager>()?.notify(pedidoId ?: ID_GENERICO, notificacion)
    }

    companion object {
        const val EXTRA_TIPO = "tipo"
        const val EXTRA_PEDIDO_ID = "pedido_id"
        private const val ID_GENERICO = 1
    }
}
