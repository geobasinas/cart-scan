package com.geobasinas.cartscan

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CartRepositoryTest {
    private var saved: String? = null
    private fun repository() = CartRepository({ saved }, { saved = it })

    @Test fun addsMergesAndRestoresItemsAndCentTotals() {
        val cart = repository()
        cart.add("Γάλα Milk", 199, 2)
        cart.add("γάλα milk", 199, 1)
        cart.add("Bread", 120, 2)
        cart.add("Γάλα Milk", 150, 1)
        assertEquals(987L, cart.totalCents)
        assertEquals(6L, cart.totalQuantity)
        assertEquals(3, cart.items.size)
        assertEquals(cart.items, repository().items)
    }

    @Test fun changesQuantityEditsDeletesAndClears() {
        val cart = repository()
        cart.add("Tea", 399, 1)
        cart.add("Apples", 189, 2)
        val id = cart.items.first().id
        cart.changeQuantity(id, -1)
        assertEquals(1, cart.items.first().quantity)
        cart.changeQuantity(id, 1)
        assertEquals(798L, cart.items.first().subtotal)
        cart.update(id, " Ιced Tea ", 219, 3)
        assertEquals("Ιced Tea", repository().items.first().name)
        assertEquals(1035L, cart.totalCents)
        cart.delete(id)
        assertEquals(378L, cart.totalCents)
        cart.clear()
        assertTrue(repository().items.isEmpty())
        assertEquals(0L, cart.totalCents)
    }

    @Test fun malformedStorageAndInvalidEditsAreSafe() {
        assertTrue(repository().items.isEmpty())
        saved = "{broken JSON"
        val cart = repository()
        assertTrue(cart.items.isEmpty())
        cart.add(" ", 120, 1)
        cart.add("Bread", -1, 1)
        cart.add("Bread", 199, 0)
        assertTrue(cart.items.isEmpty())
        cart.add("Bread", 199, MAX_QUANTITY)
        val id = cart.items.single().id
        cart.changeQuantity(id, 1)
        cart.update(id, "Bread", 199, MAX_QUANTITY + 1)
        assertEquals(MAX_QUANTITY, cart.items.single().quantity)
        val restored = repository().items
        cart.delete("missing")
        assertEquals(restored, repository().items)
    }
}
