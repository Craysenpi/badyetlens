package com.example.budgettracker

import java.math.BigDecimal

internal data class TagPrice(val value: BigDecimal, val perKg: Boolean, val label: String)

private val amountPattern = Regex(
    """(?<![\w.,/\-])(?:(PHP|SGD|USD|₱|\$|€|£|P)\s*)?(\d{1,3}(?:[, ]\d{3})+(?:\.\d{1,2})?|\d+(?:[.,]\d{1,2})?)(?![\d.,]|/\d)""",
    RegexOption.IGNORE_CASE
)
private val perKgPattern = Regex("""^\s*(?:/|per\s+)\s*kg\b""", RegexOption.IGNORE_CASE)
private val measurementPattern = Regex("""^\s*(?:kg|g|mg|ml|l|pcs?)\b|^\s*%""", RegexOption.IGNORE_CASE)
private val priceLabel = Regex("""\b(?:price|sale|total|now|was|regular)\b""", RegexOption.IGNORE_CASE)
private val tagMetadata = Regex(
    """^(?:sale\b|regular\b|special offer\b|price\b|unit price\b|total\b|now\b|was\b|save\b|sku\b|barcode\b|item (?:no|code)\b|valid\b|promo\b|(?:per\s+|/)\s*kg\b)""",
    RegexOption.IGNORE_CASE
)
private val trailingPriceLabel = Regex("""\b(?:sale|regular|unit)?\s*price\s*[:–-]?\s*$""", RegexOption.IGNORE_CASE)
private val onlyQuantity = Regex("""^\d+(?:[.,]\d+)?\s*(?:kg|g|mg|ml|l|pcs?)$""", RegexOption.IGNORE_CASE)

internal fun tagProductName(text: String): String? = text.lineSequence().mapNotNull { line ->
    val trimmed = line.trim()
    if (tagMetadata.containsMatchIn(trimmed)) return@mapNotNull null
    val price = amountPattern.findAll(trimmed).firstOrNull { match ->
        val suffix = trimmed.substring(match.range.last + 1)
        (match.groupValues[1].isNotEmpty() || perKgPattern.containsMatchIn(suffix)) &&
            tagPrices(match.value).isNotEmpty()
    }
    val name = if (price == null) trimmed else trimmed.substring(0, price.range.first)
        .replace(trailingPriceLabel, "").trimEnd(' ', ':', '-', '–')
    name.takeIf { it.count(Char::isLetter) >= 2 && !onlyQuantity.matches(it) }?.take(100)
}.firstOrNull()

internal fun hasPriceTagEvidence(text: String): Boolean = text.lineSequence().any { line ->
    val candidates = tagPrices(line)
    candidates.isNotEmpty() && (priceLabel.containsMatchIn(line) || candidates.any { it.perKg } ||
        amountPattern.findAll(line).any { it.groupValues[1].isNotEmpty() } ||
        Regex("""^\s*\d+[.,]\d{2}\s*$""").matches(line))
}

internal fun tagPrices(text: String): List<TagPrice> = text.lineSequence().flatMap { line ->
    amountPattern.findAll(line).mapNotNull { match ->
        val amount = match.groupValues[2]
        val suffix = line.substring(match.range.last + 1)
        val hasCurrency = match.groupValues[1].isNotEmpty()
        val perKg = perKgPattern.containsMatchIn(suffix)
        if (!hasCurrency && measurementPattern.containsMatchIn(suffix)) return@mapNotNull null
        val decimal = amount.contains('.') || Regex(",\\d{1,2}$").containsMatchIn(amount)
        if (!hasCurrency && !decimal && !perKg &&
            !priceLabel.containsMatchIn(line) && !(line.trim() == amount && amount.length <= 4)) {
            return@mapNotNull null
        }
        val normalized = if (amount.contains('.') || !decimal) amount.replace(",", "") else amount.replace(',', '.')
        val value = normalized.replace(" ", "").toBigDecimalOrNull() ?: return@mapNotNull null
        if (value.signum() <= 0 || value > BigDecimal("1000000000")) return@mapNotNull null
        TagPrice(value.stripTrailingZeros(), perKg, line.trim().take(80))
    }
}.distinctBy { it.value to it.perKg }.take(12).toList()
