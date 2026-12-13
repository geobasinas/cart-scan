package com.geobasinas.cartscan

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CartRepositoryTest {
    private var saved: String? = null
    private fun repository() = CartRepository({ saved }, { saved = it })

    @Test fun successfulScansMergeByNameAndPrice() {
        val cart = repository()
        val first = cart.addScan(ParsedLabel("Γάλα", 199))
        val second = cart.addScan(ParsedLabel("γάλα", 199))
        cart.addScan(ParsedLabel("Γάλα", 150))
        assertEquals(first.id, second.id)
        assertEquals(2, second.quantity)
        assertFalse(second.needsReview)
        assertEquals(548L, repository().totalCents)
    }

    @Test fun failedScansStayDistinctAndPendingReviewUntilEdited() {
        val cart = repository()
        val failed = cart.addScan(null)
        cart.addScan(ParsedLabel("", null))
        val missingPrice = cart.addScan(ParsedLabel("Tea", null))
        cart.addScan(ParsedLabel("Tea", MAX_PRICE_CENTS + 1))
        cart.add("Tea", 0, 1)
        cart.changeQuantity(failed.id, 1)
        val restored = repository()
        assertEquals("Unrecognized item", failed.name)
        assertEquals(listOf(true, true, true, true, false), restored.items.map { it.needsReview })
        assertEquals(2, restored.items.first().quantity)
        assertEquals(0L, restored.totalCents)
        restored.update(missingPrice.id, "Tea", 125, 1)
        assertFalse(repository().items[2].needsReview)
        assertEquals(125L, repository().totalCents)
    }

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
