package com.example.budgettracker

internal data class PaymentPlan(val primaryAmount: Long, val additionalAmount: Long)

internal fun paymentPlan(price: Long, budgetRemaining: Long, sourceBalance: Long): PaymentPlan {
    val primaryAmount = minOf(price, budgetRemaining.coerceAtLeast(0), sourceBalance)
    return PaymentPlan(primaryAmount, price - primaryAmount)
}
