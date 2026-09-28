package ec.uleam.fcvt.agromarket.data.remote.dto

import kotlinx.serialization.KSerializer
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.jsonPrimitive
import java.math.BigDecimal

//Este archivo permite leer "0.00" como número.
object FlexibleBigDecimalSerializer : KSerializer<BigDecimal> {
    override val descriptor =
        PrimitiveSerialDescriptor("FlexibleBigDecimal", PrimitiveKind.STRING)

    override fun deserialize(decoder: Decoder): BigDecimal =
        (decoder as JsonDecoder).decodeJsonElement().jsonPrimitive.content.toBigDecimal()

    override fun serialize(encoder: Encoder, value: BigDecimal) =
        encoder.encodeString(value.toPlainString())
}

// Igual que el anterior, pero tolera null: los pines del mapa pueden faltar.
object FlexibleBigDecimalNullableSerializer : KSerializer<BigDecimal?> {
    override val descriptor =
        PrimitiveSerialDescriptor("FlexibleBigDecimalNullable", PrimitiveKind.STRING)

    override fun deserialize(decoder: Decoder): BigDecimal? {
        val elemento = (decoder as JsonDecoder).decodeJsonElement()
        if (elemento is JsonNull) return null
        return elemento.jsonPrimitive.content.toBigDecimalOrNull()
    }

    override fun serialize(encoder: Encoder, value: BigDecimal?) {
        if (value == null) encoder.encodeNull() else encoder.encodeString(value.toPlainString())
    }
}