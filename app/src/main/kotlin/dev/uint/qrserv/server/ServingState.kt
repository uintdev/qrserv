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

    data class Sharing(val fileName: String, val address: String, val hotspotSsid: String? = null) : ServingNotice
}

object ServingState {
    private val _notice = MutableStateFlow<ServingNotice?>(null)
    val notice: StateFlow<ServingNotice?> = _notice.asStateFlow()

    private val _activeTransfers = MutableStateFlow(0)
    val activeTransfers: StateFlow<Int> = _activeTransfers.asStateFlow()

    private val transfersByClient = HashMap<String, Int>()
    private val _downloadingClients = MutableStateFlow(0)
    val downloadingClients: StateFlow<Int> = _downloadingClients.asStateFlow()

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
    fun transferStarted(client: String) {
        _activeTransfers.update { it + 1 }
        transfersByClient.merge(client, 1, Int::plus)
        _downloadingClients.value = transfersByClient.size
    }

    @Synchronized
    fun transferEnded(client: String) {
        _activeTransfers.update { (it - 1).coerceAtLeast(0) }
        val remaining = (transfersByClient[client] ?: return) - 1
        if (remaining > 0) transfersByClient[client] = remaining else transfersByClient.remove(client)
        _downloadingClients.value = transfersByClient.size
    }

    @Synchronized
    fun resetTransfers() {
        _activeTransfers.value = 0
        transfersByClient.clear()
        _downloadingClients.value = 0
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
