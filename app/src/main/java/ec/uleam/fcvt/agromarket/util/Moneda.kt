package ec.uleam.fcvt.agromarket.util

import java.math.BigDecimal
import java.math.RoundingMode

// Único sitio donde se le pone el "$" a un monto.
fun BigDecimal.aDinero(): String = "$" + setScale(2, RoundingMode.HALF_UP).toPlainString()