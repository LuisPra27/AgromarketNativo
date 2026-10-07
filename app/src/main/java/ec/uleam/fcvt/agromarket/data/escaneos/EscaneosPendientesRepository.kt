package ec.uleam.fcvt.agromarket.data.escaneos

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

private val Context.dataStoreEscaneos by preferencesDataStore(name = "escaneos_pendientes")

@Singleton
class EscaneosPendientesRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val json: Json
) {

    private val clave = stringPreferencesKey("lista")

    val pendientes: Flow<List<EscaneoPendiente>> =
        context.dataStoreEscaneos.data.map { preferencias ->
            preferencias[clave]?.let { texto ->
                runCatching { json.decodeFromString<List<EscaneoPendiente>>(texto) }.getOrNull()
            } ?: emptyList()
        }

    suspend fun leer(): List<EscaneoPendiente> = pendientes.first()

    suspend fun agregar(escaneo: EscaneoPendiente) {
        guardar(leer().filter { it.pedidoId != escaneo.pedidoId } + escaneo)
    }

    suspend fun quitar(pedidoId: Int) {
        guardar(leer().filter { it.pedidoId != pedidoId })
    }

    private suspend fun guardar(lista: List<EscaneoPendiente>) {
        context.dataStoreEscaneos.edit { it[clave] = json.encodeToString(lista) }
    }
}