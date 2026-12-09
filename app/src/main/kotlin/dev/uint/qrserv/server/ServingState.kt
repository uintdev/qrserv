package dev.uint.qrserv.server

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

sealed interface ServingNotice {
    data class Preparing(
        val cancelable: Boolean,
        val percent: Int? = null,
        val currentFile: Int? = null,
        val totalFiles: Int = 1,
    ) : ServingNotice

    data object StartingHotspot : ServingNotice

    data class Sharing(
        val fileName: String,
        val filePath: String,
        val address: String,
        val url: String,
        val hotspotSsid: String? = null,
    ) : ServingNotice
}

object ServingState {
    private val _notice = MutableStateFlow<ServingNotice?>(null)
    val notice: StateFlow<ServingNotice?> = _notice.asStateFlow()

    private val _activeTransfers = MutableStateFlow(0)
    val activeTransfers: StateFlow<Int> = _activeTransfers.asStateFlow()

    private data class Transfer(val client: String, val path: String, val resumed: Boolean)

    data class Downloads(val active: Int, val waiting: Int)

    private val transfers = HashMap<Transfer, Int>()
    private val waitingTransfers = HashMap<Transfer, Int>()
    private val _downloadsByPath = MutableStateFlow<Map<String, Downloads>>(emptyMap())
    val downloadsByPath: StateFlow<Map<String, Downloads>> = _downloadsByPath.asStateFlow()

    private val _purges = MutableStateFlow(0)
    val purges: StateFlow<Int> = _purges.asStateFlow()

    private val _stopRequests = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val stopRequests: SharedFlow<Unit> = _stopRequests.asSharedFlow()

    private val _cancelImportRequests = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val cancelImportRequests: SharedFlow<Unit> = _cancelImportRequests.asSharedFlow()

    fun setNotice(notice: ServingNotice?) {
        _notice.value = notice
    }

    @Synchronized
    fun transferStarted(client: String, path: String, resumed: Boolean) {
        _activeTransfers.update { it + 1 }
        transfers.merge(Transfer(client, path, resumed), 1, Int::plus)
        publishDownloads()
    }

    @Synchronized
    fun transferEnded(client: String, path: String, resumed: Boolean) {
        _activeTransfers.update { (it - 1).coerceAtLeast(0) }
        val transfer = Transfer(client, path, resumed)
        val remaining = (transfers[transfer] ?: return) - 1
        if (remaining > 0) transfers[transfer] = remaining else transfers.remove(transfer)
        waitingTransfers[transfer]?.let { if (it > remaining) waitingTransfers.adjust(transfer, remaining - it) }
        publishDownloads()
    }

    @Synchronized
    fun transferWaiting(client: String, path: String, resumed: Boolean, waiting: Boolean) {
        val transfer = Transfer(client, path, resumed)
        val count = waitingTransfers[transfer] ?: 0
        if (waiting && count >= (transfers[transfer] ?: 0)) return
        if (!waiting && count == 0) return
        waitingTransfers.adjust(transfer, if (waiting) 1 else -1)
        publishDownloads()
    }

    private fun HashMap<Transfer, Int>.adjust(transfer: Transfer, by: Int) {
        val count = (this[transfer] ?: 0) + by
        if (count > 0) this[transfer] = count else remove(transfer)
    }

    private fun downloadsPerPath(counts: Map<Transfer, Int>): Map<String, Int> = counts.entries
        .groupBy { it.key.path }
        .mapValues { (_, forPath) ->
            forPath.groupBy { it.key.client }.values.sumOf { forClient ->
                maxOf(1, forClient.filterNot { it.key.resumed }.sumOf { it.value })
            }
        }

    private fun publishDownloads() {
        val sending = transfers.mapValues { (transfer, count) -> count - (waitingTransfers[transfer] ?: 0) }.filterValues { it > 0 }
        val active = downloadsPerPath(sending)
        _downloadsByPath.value = downloadsPerPath(transfers).mapValues { (path, total) ->
            val activeForPath = active[path] ?: 0
            Downloads(active = activeForPath, waiting = total - activeForPath)
        }
    }

    @Synchronized
    fun resetTransfers() {
        _activeTransfers.value = 0
        transfers.clear()
        waitingTransfers.clear()
        _downloadsByPath.value = emptyMap()
    }

    fun purgeStarted() = _purges.update { it + 1 }

    fun purgeEnded() = _purges.update { (it - 1).coerceAtLeast(0) }

    /** False when nothing is listening; the caller then has to stop the service itself. */
    fun requestStop(): Boolean =
        _stopRequests.subscriptionCount.value > 0 && _stopRequests.tryEmit(Unit)

    fun requestCancelImport() {
        _cancelImportRequests.tryEmit(Unit)
    }
}
