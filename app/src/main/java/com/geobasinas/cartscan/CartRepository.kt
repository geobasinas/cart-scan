package com.geobasinas.cartscan

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

internal const val MAX_QUANTITY = 999
internal const val MAX_PRICE_CENTS = 999_999_999

internal data class CartItem(
    val id: String,
    val name: String,
    val priceCents: Int,
    val quantity: Int,
    val needsReview: Boolean = false,
) {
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
        addItem(name, cents, quantity, needsReview = false, merge = true)
    }

    fun addScan(label: ParsedLabel?): CartItem {
        val cents = label?.priceCents?.takeIf { it in 0..MAX_PRICE_CENTS }
        val name = label?.name.orEmpty()
        return addItem(
            name.ifBlank { "Unrecognized item" }, cents ?: 0, 1,
            needsReview = cents == null, merge = cents != null && name.isNotBlank(),
        )
    }

    private fun addItem(name: String, cents: Int, quantity: Int, needsReview: Boolean, merge: Boolean): CartItem {
        val cleanName = name.trim()
        val existing = if (merge) items.firstOrNull {
            !it.needsReview && it.name.equals(cleanName, ignoreCase = true) && it.priceCents == cents
        } else null
        return if (existing == null) {
            CartItem(UUID.randomUUID().toString(), cleanName, cents, quantity, needsReview).also { save(items + it) }
        } else {
            existing.copy(quantity = (existing.quantity + quantity).coerceAtMost(MAX_QUANTITY)).also(::replace)
        }
    }

    fun update(id: String, name: String, cents: Int, quantity: Int) {
        if (!isValid(name, cents, quantity)) return
        val item = items.firstOrNull { it.id == id } ?: return
        replace(item.copy(name = name.trim(), priceCents = cents, quantity = quantity, needsReview = false))
    }

    fun changeQuantity(id: String, delta: Int) {
        val item = items.firstOrNull { it.id == id } ?: return
        val quantity = (item.quantity.toLong() + delta).coerceIn(1L, MAX_QUANTITY.toLong()).toInt()
        replace(item.copy(quantity = quantity))
    }

    fun delete(id: String) = save(items.filterNot { it.id == id })

    fun clear() = save(emptyList())

    private fun replace(item: CartItem) = save(items.map { if (it.id == item.id) item else it })

    private fun save(newItems: List<CartItem>) {
        if (newItems == items) return
        val json = JSONArray()
        newItems.forEach { item ->
            json.put(JSONObject().put("id", item.id).put("name", item.name)
                .put("priceCents", item.priceCents).put("quantity", item.quantity).put("needsReview", item.needsReview))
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
                CartItem(id, name, cents.toInt(), quantity.toInt(), value.optBoolean("needsReview"))
            }
        }.distinctBy { it.id }
    }

    private fun isValid(name: String, cents: Int, quantity: Int): Boolean =
        name.isNotBlank() && cents in 0..MAX_PRICE_CENTS && quantity in 1..MAX_QUANTITY
}
