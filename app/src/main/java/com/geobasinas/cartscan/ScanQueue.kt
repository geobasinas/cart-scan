package com.geobasinas.cartscan

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal data class ScanStatus(val pending: Int = 0, val added: Int = 0, val lastAdded: CartItem? = null) {
    val canEnqueue: Boolean get() = pending < MAX_PENDING_SCANS
}

private const val MAX_PENDING_SCANS = 8

internal class ScanQueue<T>(
    scope: CoroutineScope,
    private val recognize: suspend (T) -> ParsedLabel,
    private val dispose: (T) -> Unit,
    onResult: (ParsedLabel?) -> CartItem,
    worker: CoroutineDispatcher = Dispatchers.Default,
) {
    private val jobs = Channel<T>(MAX_PENDING_SCANS, onUndeliveredElement = dispose)
    private val current = MutableStateFlow(ScanStatus())
    val status = current.asStateFlow()

    init {
        scope.launch {
            for (job in jobs) {
                val parsed = try {
                    withContext(worker) { recognize(job) }
                } catch (error: CancellationException) {
                    throw error
                } catch (_: Exception) {
                    null
                } catch (_: LinkageError) {
                    null
                } finally {
                    dispose(job)
                }
                val item = onResult(parsed)
                val previous = current.value
                current.value = ScanStatus(previous.pending - 1, previous.added + 1, item)
            }
        }.invokeOnCompletion { jobs.cancel() }
    }

    fun enqueue(job: T): Boolean {
        val previous = current.value
        if (previous.canEnqueue) {
            current.value = previous.copy(pending = previous.pending + 1)
            if (jobs.trySend(job).isSuccess) return true
            current.value = previous
        }
        dispose(job)
        return false
    }
}
