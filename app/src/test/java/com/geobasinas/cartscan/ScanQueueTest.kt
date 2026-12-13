package com.geobasinas.cartscan

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

class ScanQueueTest {
    @Test fun queuedScansFinishInOrderAndRecoverFromAnOcrFailure() = runBlocking {
        val scope = CoroutineScope(coroutineContext + Job())
        val cart = CartRepository({ null }, {})
        val disposed = mutableListOf<Int>()
        val queue = ScanQueue(
            scope,
            recognize = { if (it == 2) error("Unreadable") else ParsedLabel("Milk", 199) },
            dispose = { value: Int -> disposed.add(value) },
            onResult = cart::addScan,
        )
        try {
            assertEquals(ScanStatus(), queue.status.value)
            for (scan in 1..5) assertTrue(queue.enqueue(scan))
            assertEquals(5, queue.status.value.pending)
            val status = withTimeout(5000) { queue.status.first { it.pending == 0 } }
            assertEquals(5, status.added)
            assertEquals(listOf(1, 2, 3, 4, 5), disposed)
            assertEquals(4, status.lastAdded?.quantity)
            assertTrue(cart.items.last().needsReview)
        } finally {
            scope.cancel()
        }
    }

    @Test fun fullOrCancelledQueueReleasesPhotos() = runBlocking {
        val owner = Job()
        val scope = CoroutineScope(coroutineContext + owner)
        val disposed = mutableListOf<Int>()
        val results = AtomicInteger()
        val queue = ScanQueue(
            scope,
            recognize = { _: Int -> error("Unexpected recognition") },
            dispose = { disposed.add(it) },
            onResult = { results.incrementAndGet(); error("Unexpected result") },
        )
        var next = 0
        while (queue.status.value.canEnqueue && next < 100) assertTrue(queue.enqueue(next++))
        assertFalse(queue.status.value.canEnqueue)
        assertFalse(queue.enqueue(next++))
        owner.cancel()
        owner.join()
        assertFalse(queue.enqueue(next++))
        assertEquals((0 until next).toList(), disposed.sorted())
        assertEquals(0, results.get())
    }
}
