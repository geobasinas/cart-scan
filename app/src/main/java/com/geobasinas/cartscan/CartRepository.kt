package com.geobasinas.cartscan

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

internal const val MAX_QUANTITY = 999
internal const val MAX_PRICE_CENTS = 999_999_999

internal data class CartItem(val id: String, val name: String, val priceCents: Int, val quantity: Int) {
    val subtotal: Long get() = priceCents.toLong() * quantity
}

internal class CartRepository(
    read: () -> String?,
    private val write: (String) -> Unit,
) {
    var items: List<CartItem> = decode(read())
        private set

    val totalQuantity: Long get() = items.sumOf { it.quantity.toLong() }
    val totalCents: Long get() = items.sumOf { it.subtotal }

    fun add(name: String, cents: Int, quantity: Int) {
        if (!isValid(name, cents, quantity)) return
        val cleanName = name.trim()
        val existing = items.firstOrNull { it.name.equals(cleanName, ignoreCase = true) && it.priceCents == cents }
        if (existing == null) {
            save(items + CartItem(UUID.randomUUID().toString(), cleanName, cents, quantity))
        } else {
            update(existing.id, existing.name, cents, (existing.quantity + quantity).coerceAtMost(MAX_QUANTITY))
        }
    }

    fun update(id: String, name: String, cents: Int, quantity: Int) {
        if (!isValid(name, cents, quantity)) return
        save(items.map { if (it.id == id) it.copy(name = name.trim(), priceCents = cents, quantity = quantity) else it })
    }

    fun changeQuantity(id: String, delta: Int) {
        val item = items.firstOrNull { it.id == id } ?: return
        val quantity = (item.quantity.toLong() + delta).coerceIn(1L, MAX_QUANTITY.toLong()).toInt()
        update(id, item.name, item.priceCents, quantity)
    }

    fun delete(id: String) = save(items.filterNot { it.id == id })

    fun clear() = save(emptyList())

    private fun save(newItems: List<CartItem>) {
        if (newItems == items) return
        val json = JSONArray()
        newItems.forEach { item ->
            json.put(JSONObject().put("id", item.id).put("name", item.name)
                .put("priceCents", item.priceCents).put("quantity", item.quantity))
        }
        write(json.toString())
        items = newItems
    }

    private fun decode(raw: String?): List<CartItem> {
        val array = raw?.let { runCatching { JSONArray(it) }.getOrNull() } ?: return emptyList()
        return (0 until array.length()).mapNotNull { index ->
            val value = array.optJSONObject(index) ?: return@mapNotNull null
            val id = value.optString("id")
            val name = value.optString("name")
            val cents = value.optLong("priceCents", -1)
            val quantity = value.optLong("quantity", 0)
            if (id.isBlank() || cents !in 0L..MAX_PRICE_CENTS.toLong() || quantity !in 1L..MAX_QUANTITY.toLong() ||
                !isValid(name, cents.toInt(), quantity.toInt())
            ) {
                null
            } else {
                CartItem(id, name, cents.toInt(), quantity.toInt())
            }
        }.distinctBy { it.id }
    }

    private fun isValid(name: String, cents: Int, quantity: Int): Boolean =
        name.isNotBlank() && cents in 0..MAX_PRICE_CENTS && quantity in 1..MAX_QUANTITY
}
