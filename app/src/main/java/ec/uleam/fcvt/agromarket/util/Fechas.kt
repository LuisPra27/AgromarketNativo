package ec.uleam.fcvt.agromarket.util

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val FORMATO_FECHA = DateTimeFormatter
    .ofPattern("dd/MM/yyyy HH:mm", Locale("es", "EC"))
    .withZone(ZoneId.systemDefault())

// Laravel manda "2026-07-10T02:17:42.000000Z" (UTC). Lo pasamos a hora local.
fun formatearFecha(iso: String?): String =
    iso?.let { runCatching { FORMATO_FECHA.format(Instant.parse(it)) }.getOrNull() }.orEmpty()

// "8 nov 2026, 18:16". Se usa para ENCABEZAR un pedido, en lugar del antiguo
// "Pedido #N", asi que tiene que leerse como un titulo y no como un dato: por
// eso el mes en letra y no "08/11/2026", que obliga a descifrarlo.
private val FORMATO_TITULO = DateTimeFormatter
    .ofPattern("d MMM yyyy, HH:mm", Locale("es", "EC"))
    .withZone(ZoneId.systemDefault())

fun fechaComoTitulo(iso: String?): String =
    iso?.let { runCatching { FORMATO_TITULO.format(Instant.parse(it)) }.getOrNull() }
        ?: "Pedido"