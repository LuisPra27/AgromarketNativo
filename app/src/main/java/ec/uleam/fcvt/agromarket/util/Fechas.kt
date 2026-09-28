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