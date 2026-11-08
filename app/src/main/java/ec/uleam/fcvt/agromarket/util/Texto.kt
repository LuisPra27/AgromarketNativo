package ec.uleam.fcvt.agromarket.util

import java.text.Normalizer

private val DIACRITICOS = Regex("\\p{Mn}+")

// Quita las tildes para poder comparar. Sin esto, "platano" no encontraba
// "plátano": contains(ignoreCase = true) ignora mayusculas, pero una 'á' y una
// 'a' son caracteres distintos y ahi no hay nada que ignorar.
//
// Como funciona: NFD descompone cada letra acentuada en la letra base mas una
// marca combinante ('á' -> 'a' + U+0301), y el regex \p{Mn} (Mark, nonspacing)
// borra esas marcas. Es preferible a una tabla de reemplazos a mano porque vale
// para la enie, la dieresis y cualquier cosa que aparezca en un nombre de
// producto.
fun String.sinTildes(): String =
    DIACRITICOS.replace(Normalizer.normalize(this, Normalizer.Form.NFD), "")
