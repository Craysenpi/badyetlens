package com.example.budgettracker

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.Serializable

internal data class ItemDraft(
    val mode: String, val photo: String?, val name: String, val price: String,
    val sourceId: String, val quantity: String, val weightKg: String, val plannedId: String? = null,
    val pricing: String = "total", val measureUnit: String = "KG"
) : Serializable

internal data class PlannedItem(
    val id: String, val name: String, val quantity: String, val weightKg: String,
    val estimate: Long?
) : Serializable

internal data class BudgetSnapshot(
    val sources: List<MoneySource> = emptyList(),
    val purchases: List<Purchase> = emptyList(),
    val budget: Long = 0,
    val mode: String = "",
    val trip: String? = null,
    val photo: String? = null,
    val pendingPhoto: String? = null,
    val name: String = "",
    val price: String = "",
    val sourceId: String = "",
    val quantity: String = "",
    val weightKg: String = "",
    val parkedDraft: ItemDraft? = null,
    val checklist: List<PlannedItem> = emptyList(),
    val plannedId: String? = null,
    val pricing: String = "total",
    val measureUnit: String = "KG",
    val shoppingStarted: Boolean = false
) {
    fun encode(): String = JSONObject().apply {
        put("sources", JSONArray().apply {
            sources.forEach { source -> put(JSONObject().apply {
                put("id", source.id); put("name", source.name); put("balance", source.balance)
                put("icon", source.icon)
            }) }
        })
        put("purchases", JSONArray().apply {
            purchases.forEach { purchase -> put(JSONObject().apply {
                put("id", purchase.id); put("name", purchase.name); put("price", purchase.price)
                put("source", purchase.source); put("trip", purchase.trip); put("photo", purchase.photo)
                put("purchasedAt", purchase.purchasedAt)
                put("quantity", purchase.quantity); put("weightKg", purchase.weightKg)
                put("moneyBefore", purchase.moneyBefore); put("budgetBefore", purchase.budgetBefore)
                put("tripBudget", purchase.tripBudget)
                put("plannedId", purchase.plannedId)
                put("measureUnit", purchase.measureUnit)
                put("payments", JSONArray().apply {
                    purchase.payments.forEach { payment -> put(JSONObject().apply {
                        put("name", payment.name); put("balanceBefore", payment.balanceBefore)
                        put("amount", payment.amount)
                        put("sourceId", payment.sourceId)
                    }) }
                })
            }) }
        })
        put("tripBudget", budget); put("mode", mode); put("trip", trip); put("photo", photo)
        put("pendingPhoto", pendingPhoto); put("name", name); put("price", price); put("sourceId", sourceId)
        put("quantity", quantity); put("weightKg", weightKg)
        parkedDraft?.let { draft -> put("parkedDraft", JSONObject().apply {
            put("mode", draft.mode); put("photo", draft.photo); put("name", draft.name)
            put("price", draft.price); put("sourceId", draft.sourceId)
            put("quantity", draft.quantity); put("weightKg", draft.weightKg)
            put("plannedId", draft.plannedId)
            put("pricing", draft.pricing); put("measureUnit", draft.measureUnit)
        }) }
        put("plannedId", plannedId)
        put("pricing", pricing); put("measureUnit", measureUnit)
        put("shoppingStarted", shoppingStarted)
        put("checklist", JSONArray().apply {
            checklist.forEach { item -> put(JSONObject().apply {
                put("id", item.id); put("name", item.name); put("quantity", item.quantity)
                put("weightKg", item.weightKg); put("estimate", item.estimate)
            }) }
        })
    }.toString()

    companion object {
        fun decode(encoded: String): BudgetSnapshot {
            val json = JSONObject(encoded)
            val sources = json.optJSONArray("sources") ?: JSONArray()
            val purchases = json.optJSONArray("purchases") ?: JSONArray()
            val pending = json.optionalString("pendingPhoto")
            val trip = json.optionalString("trip")
            val checklist = json.optJSONArray("checklist") ?: JSONArray()
            val legacyNonTripSpend = if (trip != null && !json.has("tripBudget")) {
                (0 until purchases.length()).sumOf { index ->
                    val purchase = purchases.getJSONObject(index)
                    if (purchase.optionalString("trip") == trip) 0L else purchase.getLong("price")
                }
            } else 0L
            return BudgetSnapshot(
                sources = List(sources.length()) { index ->
                    val source = sources.getJSONObject(index)
                    MoneySource(source.getString("id"), source.getString("name"),
                        source.getLong("balance"), source.optionalString("icon"))
                },
                purchases = List(purchases.length()) { index ->
                    val purchase = purchases.getJSONObject(index)
                    val payments = purchase.optJSONArray("payments") ?: JSONArray()
                    Purchase(purchase.getString("id"), purchase.getString("name"),
                        purchase.getLong("price"), purchase.getString("source"),
                        purchase.optionalString("trip"), purchase.optionalString("photo"),
                        purchase.optionalLong("purchasedAt"),
                        purchase.optionalString("quantity"), purchase.optionalString("weightKg"),
                        purchase.optionalLong("moneyBefore"), purchase.optionalLong("budgetBefore"),
                        List(payments.length()) { paymentIndex ->
                            val payment = payments.getJSONObject(paymentIndex)
                            SourcePayment(payment.getString("name"), payment.getLong("balanceBefore"),
                                payment.getLong("amount"), payment.optionalString("sourceId"))
                        }, purchase.optionalLong("tripBudget"), purchase.optionalString("plannedId"),
                        purchase.optString("measureUnit", "KG"))
                },
                budget = if (trip == null) 0L else
                    json.optionalLong("tripBudget") ?: (json.optLong("budget") - legacyNonTripSpend).coerceAtLeast(0L),
                mode = json.optString("mode"),
                trip = trip,
                // Recover a photo even if the camera result was lost when the app was closed.
                photo = pending?.takeIf { File(it).length() > 0 } ?: json.optionalString("photo"),
                name = json.optString("name"),
                price = json.optString("price"),
                sourceId = json.optString("sourceId"),
                quantity = json.optString("quantity"),
                weightKg = json.optString("weightKg"),
                parkedDraft = json.optJSONObject("parkedDraft")?.let {
                    ItemDraft(it.optString("mode"), it.optionalString("photo"), it.optString("name"),
                        it.optString("price"), it.optString("sourceId"), it.optString("quantity"), it.optString("weightKg"),
                        it.optionalString("plannedId"), it.optString("pricing", "total"),
                        it.optString("measureUnit", "KG"))
                },
                checklist = List(checklist.length()) { index ->
                    val item = checklist.getJSONObject(index)
                    PlannedItem(item.getString("id"), item.getString("name"), item.optString("quantity"),
                        item.optString("weightKg"), item.optionalLong("estimate"))
                },
                plannedId = json.optionalString("plannedId"),
                pricing = json.optString("pricing", "total"),
                measureUnit = json.optString("measureUnit", "KG"),
                shoppingStarted = trip != null && json.optBoolean("shoppingStarted",
                    (0 until purchases.length()).any { purchases.getJSONObject(it).optionalString("trip") == trip })
            )
        }
    }
}

private fun JSONObject.optionalString(key: String): String? =
    if (isNull(key)) null else optString(key).takeIf { it.isNotEmpty() }

private fun JSONObject.optionalLong(key: String): Long? = if (isNull(key)) null else getLong(key)

internal class BudgetStorage(context: Context) {
    private val preferences = context.getSharedPreferences("budget_state", Context.MODE_PRIVATE)
    private var saved = preferences.getString("snapshot", null)

    fun load(): BudgetSnapshot = saved?.let { BudgetSnapshot.decode(it) } ?: BudgetSnapshot()

    fun save(snapshot: BudgetSnapshot): Boolean {
        val encoded = snapshot.encode()
        if (encoded == saved) return true
        if (!preferences.edit().putString("snapshot", encoded).commit()) return false
        saved = encoded
        return true
    }
}
