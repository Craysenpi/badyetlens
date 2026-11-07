package com.example.budgettracker

import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode

internal enum class MeasureUnit(val label: String, val factor: BigDecimal, val volume: Boolean = false) {
    KG("kg", BigDecimal("1000")),
    G("g", BigDecimal.ONE),
    LB("lb", BigDecimal("453.59237")),
    OZ("oz", BigDecimal("28.349523125")),
    L("L", BigDecimal("1000"), true),
    ML("mL", BigDecimal.ONE, true);

    companion object {
        fun from(key: String): MeasureUnit? = entries.find { it.name == key }
    }
}

internal fun measurement(input: String): BigDecimal? {
    val value = input.trim().replace("½", " 1/2").replace("¼", " 1/4").replace("¾", " 3/4").trim()
    val parts = value.split(Regex("\\s+"))
    if (parts.size > 2) return null
    val fraction = parts.last().split("/")
    val result = if (fraction.size == 1 && parts.size == 1) fraction.first().toBigDecimalOrNull()
    else if (fraction.size == 2) {
        val numerator = fraction[0].toLongOrNull() ?: return null
        val denominator = fraction[1].toLongOrNull() ?: return null
        val whole = if (parts.size == 2) parts.first().toLongOrNull() ?: return null else 0L
        if (numerator < 0 || denominator <= 0 || whole < 0) return null
        BigDecimal.valueOf(whole).add(
            BigDecimal.valueOf(numerator).divide(BigDecimal.valueOf(denominator), MathContext.DECIMAL128)
        )
    } else null
    return result?.takeIf { it.signum() > 0 && it.scale() in -9..34 && it.precision() <= 34 }
}

internal fun itemTotal(
    unitCents: Long, quantity: Long, pricing: String, measure: BigDecimal?, measureUnit: MeasureUnit
): Long? {
    val rate = MeasureUnit.from(pricing)
    val price = BigDecimal.valueOf(unitCents)
    val total = when {
        pricing == "total" -> price
        pricing == "each" -> price.multiply(BigDecimal.valueOf(quantity))
        rate == null -> return null
        measure == null -> price.multiply(BigDecimal.valueOf(quantity))
        rate.volume != measureUnit.volume -> return null
        else -> price.multiply(BigDecimal.valueOf(quantity)).multiply(measure).multiply(measureUnit.factor)
            .divide(rate.factor, 0, RoundingMode.HALF_UP)
    }
    return total.takeIf { it.signum() > 0 && it <= BigDecimal("100000000000") }?.longValueExact()
}
