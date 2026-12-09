package dev.uint.qrserv.viewmodel

import android.app.Application
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.Uri
import android.os.Build
import android.os.FileObserver
import androidx.annotation.StringRes
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.uint.qrserv.BuildConfig
import dev.uint.qrserv.R
import dev.uint.qrserv.data.AddressGroup
import dev.uint.qrserv.data.AppUiState
import dev.uint.qrserv.data.DEFAULT_IDLE_STOP_MINUTES
import dev.uint.qrserv.data.FileInfo
import dev.uint.qrserv.data.IdleStopOptions
import dev.uint.qrserv.data.InterfaceAddress
import dev.uint.qrserv.data.LocalNetworkDialog
import dev.uint.qrserv.data.PageType
import dev.uint.qrserv.data.Preferences
import dev.uint.qrserv.data.QuickShareEntry
import dev.uint.qrserv.data.QuickShareMethod
import dev.uint.qrserv.data.ThemeMode
import dev.uint.qrserv.data.ZipCompression
import dev.uint.qrserv.data.readPersistedQuickShareMethod
import dev.uint.qrserv.data.readPersistedThemeMode
import dev.uint.qrserv.data.readPersistedZipCompression
import dev.uint.qrserv.files.CacheManager
import dev.uint.qrserv.files.FileRepository
import dev.uint.qrserv.files.ImportControl
import dev.uint.qrserv.files.ImportResult
import dev.uint.qrserv.files.ImportSource
import dev.uint.qrserv.net.AddressChange
import dev.uint.qrserv.net.HotspotInfo
import dev.uint.qrserv.net.HotspotLoss
import dev.uint.qrserv.net.LinkKind
import dev.uint.qrserv.net.LinkKinds
import dev.uint.qrserv.net.NetworkUtils
import dev.uint.qrserv.net.addressChange
import dev.uint.qrserv.net.hotspotUnavailableNow
import dev.uint.qrserv.net.messageRes
import dev.uint.qrserv.server.ServerController
import dev.uint.qrserv.server.ServingNotice
import dev.uint.qrserv.server.ServingService
import dev.uint.qrserv.server.ServingState
import dev.uint.qrserv.server.shareUrl
import dev.uint.qrserv.util.AppShortcut
import dev.uint.qrserv.util.SleepCountingDelay
import dev.uint.qrserv.util.ManifestUtils
import dev.uint.qrserv.util.appLanguageName
import dev.uint.qrserv.util.UpdateCheckState
import dev.uint.qrserv.util.canGetDirectAccess
import dev.uint.qrserv.util.canPostNotifications
import dev.uint.qrserv.util.checkForUpdate
import dev.uint.qrserv.util.hasDirectAccess
import dev.uint.qrserv.util.isLocalNetworkGranted
import dev.uint.qrserv.util.quickShareMethod
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

sealed interface UiEvent {
    object OpenSafPicker : UiEvent
    object OpenDamBrowser : UiEvent
    object RequestDamPermission : UiEvent

    /** Leave whichever screen is showing for the main one, ahead of a shortcut's action. */
    object ShowMainScreen : UiEvent

    object OpenHotspotScreen : UiEvent
    object OpenSettings : UiEvent
    data class Toast(val event: ToastEvent) : UiEvent
}

private val ADDRESS_SETTLE_TIME = 2.seconds

private val BETTER_IPV6_ADDRESS_SETTLE_TIME = 13.seconds

private val IMPORT_STALL_CHECK_INTERVAL = 1.minutes

private data class IdleTimerKey(
    val sharing: Boolean,
    val network: String?,
    val minutes: Int,
    val busy: Boolean,
    val downloading: Boolean = false,
    val requests: Int = 0,
)

class QRServViewModel(application: Application) : AndroidViewModel(application) {

    private val fileRepo = FileRepository(application)

    private val idleDelay = SleepCountingDelay(application)

    private val _uiState = MutableStateFlow(AppUiState())
    val uiState: StateFlow<AppUiState> = _uiState.asStateFlow()

    private val _updateCheck = MutableStateFlow<UpdateCheckState>(UpdateCheckState.Idle)
    val updateCheck: StateFlow<UpdateCheckState> = _updateCheck.asStateFlow()

    private var updateCheckJob: Job? = null

    // Held until the UI collects them, e.g. after the activity is recreated. One collector: QRServApp.
    private val _events = Channel<UiEvent>(Channel.BUFFERED)
    val events: Flow<UiEvent> = _events.receiveAsFlow()

    private var fileObserver: FileObserver? = null

    // Bumped on every request, so the idle timer restarts even for a download too quick to show up in
    // activeTransfers (a StateFlow can skip its brief 1).
    private val serverRequests = MutableStateFlow(0)

    // Where onServerStopped() leaves the imported page; set for a stop that has something to explain.
    private var pageAfterStop = PageType.LANDING

    private var notificationPromptOpen = false

    private var pickerAfterNotificationPrompt = false

    private var rebindJob: Job? = null

    private var launchCacheHandled = false

    private var pendingPurge: Job? = null

    private var importRunning = false

    private var importInProgress: Pair<ImportControl, CompletableDeferred<ImportResult>>? = null

    private var pickerCanceledUnresolved = false

    private var appInForeground = true

    // Saved by the activity, as a picker can outlive this process.
    var pickerOpenedForHotspot = false
    private var heldDrop: List<ImportSource>? = null

    var handledLoadingRun = 0

    val downloadsByPath: StateFlow<Map<String, ServingState.Downloads>> = ServingState.downloadsByPath

    private var addressesAtManualPick = emptySet<String>()

    @Volatile
    private var movedAutomatically = false

    private var addressCheckSkipped = false

    private val addressCheckRequests = MutableSharedFlow<Unit>(
        extraBufferCapacity = 1,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )

    private val connectivityManager = application.getSystemService(ConnectivityManager::class.java)

    private val linkKinds = LinkKinds()

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            addressCheckRequests.tryEmit(Unit)
        }

        override fun onLost(network: Network) {
            linkKinds.remove(network)
            addressCheckRequests.tryEmit(Unit)
        }

        override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
            linkKinds.update(network, networkCapabilities)
            hotspot.onLinksChanged()
        }

        override fun onLinkPropertiesChanged(network: Network, linkProperties: LinkProperties) {
            linkKinds.update(network, linkProperties)
            hotspot.onLinksChanged()
            addressCheckRequests.tryEmit(Unit)
        }
    }

    private val hotspotHost: HotspotSession.Host = object : HotspotSession.Host {
        override fun postToast(resId: Int, vararg args: String) = this@QRServViewModel.postToast(resId, *args)
        override fun setLoading(loading: Boolean) = this@QRServViewModel.setLoading(loading)
        override fun rejectIfBusy(): Boolean = this@QRServViewModel.rejectIfBusy()
        override fun refuseIfDownloading(): Boolean = this@QRServViewModel.refuseIfDownloading()
        override fun isServerRunning(): Boolean = serverController.isRunning
        override fun openPickerWhenReady() = this@QRServViewModel.openPickerWhenReady()
        override suspend fun startServing(fileInfo: FileInfo) = this@QRServViewModel.startServing(fileInfo)
        override suspend fun stopServing() = this@QRServViewModel.stopServing()
        override suspend fun switchToHotspot(info: HotspotInfo) = this@QRServViewModel.switchToHotspot(info)
        override fun linkKinds(): Map<String, LinkKind> = this@QRServViewModel.linkKinds.byInterface()
        override fun withLocalNetwork(action: () -> Unit) = this@QRServViewModel.withLocalNetwork(action)
        override fun notifyProblemIfAway(@StringRes title: Int, @StringRes text: Int) {
            if (!appInForeground) ServingService.notifyProblem(getApplication(), title, text)
        }
        override fun endShare(@StringRes reason: Int) {
            notifySharingStoppedIfAway(reason)
            viewModelScope.launch {
                withContext(Dispatchers.IO) { serverController.stop() }
                onServerStopped()
            }
        }
    }

    val hotspot: HotspotSession = HotspotSession(application, viewModelScope, _uiState, hotspotHost)

    private val serverController: ServerController = ServerController(
        downloadStartedCallback = { ip, resumed ->
            serverRequests.update { it + 1 }
            hotspot.recordClient(ip)
            if (serverController.bindAddress != null) movedAutomatically = false
            if (!resumed) postToast(R.string.server_info_download_started, ip)
        },
        downloadFinishedCallback = { ip ->
            postToast(R.string.server_info_download_finished, ip)
        },
        fileMissingCallback = { onServerStopped(PageType.FILE_REMOVED) },
        fileUnreadableCallback = { detail ->
            _uiState.update { it.copy(errorDetail = detail) }
            onServerStopped(PageType.UNHANDLED_ERROR)
        },
        permissionDeniedCallback = {
            postToast(R.string.page_info_permissiondenied_msg)
            notifySharingStoppedIfAway(R.string.page_info_permissiondenied_msg)
            onServerStopped()
        },
        serverGoneCallback = {
            postToast(R.string.server_info_gone)
            notifySharingStoppedIfAway(R.string.server_info_gone)
            onServerStopped()
        },
    )

    init {
        val fiu = Preferences.readBool(Preferences.PREF_CLIENT_FIU)
        val port = Preferences.readInt(Preferences.PREF_SERVER_PORT) ?: 0
        val themeMode = readPersistedThemeMode()
        val damEligible = isDamBuildEligible()
        val damSupported = damEligible && application.canGetDirectAccess()
        _uiState.update {
            hotspot.initialState(it).copy(
                // Can still be on from before, e.g. restored from Android 10 or earlier, with the switch locked.
                damEnabled = damSupported && Preferences.readBool(Preferences.PREF_CLIENT_DAM),
                fiuEnabled = fiu,
                zipCompression = readPersistedZipCompression(),
                allInterfacesEnabled = Preferences.readBool(Preferences.PREF_SERVER_ALL_INTERFACES),
                idleStopMinutes = Preferences.readInt(Preferences.PREF_SERVER_IDLE_MINUTES)?.takeIf { it in IdleStopOptions }
                    ?: DEFAULT_IDLE_STOP_MINUTES,
                port = port,
                savedPort = port,
                damBuildIneligible = !damEligible,
                damDeviceUnsupported = damEligible && !damSupported,
                themeMode = themeMode,
                hapticsEnabled = Preferences.readBool(Preferences.PREF_HAPTICS, default = true),
                quickShareMethods = QuickShareEntry.entries.associateWith(::readPersistedQuickShareMethod),
                vpnLockdown = NetworkUtils.isVpnLockdownEnabled(application),
            )
        }
        reportAbruptSessionEnd()

        viewModelScope.launch { notifyProblemPagesWhileAway() }
        viewModelScope.launch {
            uiState.map(::servingNoticeFor).distinctUntilChanged().collect { notice ->
                val wasIdle = ServingState.notice.value == null
                ServingState.setNotice(notice)
                if (notice != null && wasIdle) {
                    ServingService.start(application)
                    maybeRequestNotificationPermission()
                }
            }
        }
        viewModelScope.launch {
            ServingState.stopRequests.collect { onShutdownClicked() }
        }
        viewModelScope.launch {
            ServingState.cancelImportRequests.collect { cancelImport() }
        }
        // A forgotten share -- and a private hotspot, which Android never times out -- would otherwise keep
        // the file available long after it's needed. Any change -- a share starting or switching network, a
        // request, a download ending, the setting -- restarts the timer.
        viewModelScope.launch {
            combine(
                uiState.map { state ->
                    IdleTimerKey(
                        sharing = state.serverRunning && !state.serverPoweringDown,
                        network = state.hotspot?.ssid,
                        minutes = state.idleStopMinutes,
                        busy = state.actionButtonLoading,
                    )
                },
                ServingState.activeTransfers,
                serverRequests,
            ) { key, transfers, requests -> key.copy(downloading = transfers > 0, requests = requests) }
                .distinctUntilChanged()
                .collectLatest { key ->
                    if (!key.sharing || key.minutes <= 0 || key.downloading || key.busy) return@collectLatest
                    idleDelay.delay(key.minutes.minutes)
                    stopForIdle(key.minutes)
                }
        }
        viewModelScope.launch {
            addressCheckRequests.collectLatest {
                delay(ADDRESS_SETTLE_TIME)
                checkAddresses(settled = false) ?: return@collectLatest
                delay(BETTER_IPV6_ADDRESS_SETTLE_TIME)
                checkAddresses(settled = true)
            }
        }
        viewModelScope.launch {
            ServingState.activeTransfers.collect { if (it == 0 && movedAutomatically) addressCheckRequests.tryEmit(Unit) }
        }
        connectivityManager.registerNetworkCallback(
            NetworkRequest.Builder()
                .removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .removeCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
                .build(),
            networkCallback,
        )
    }

    private fun servingNoticeFor(state: AppUiState): ServingNotice? = when {
        state.hotspotStarting -> ServingNotice.StartingHotspot
        state.actionButtonLoading -> ServingNotice.Preparing(
            cancelable = state.importCancelable,
            percent = state.importProgress?.let { (it.fraction * 100).toInt() },
            currentFile = state.importProgress?.currentFile,
            totalFiles = state.importProgress?.totalFiles ?: 1,
        )
        state.serverPoweringDown -> null
        state.serverRunning -> {
            ServingNotice.Sharing(
                state.fileInfo.name,
                state.fileInfo.path,
                "${NetworkUtils.urlHost(state.selectedIp)}:${state.port}",
                shareUrl(state.selectedIp, state.port, state.fileInfo.name.takeIf { state.fiuEnabled }),
                state.hotspot?.ssid,
            )
        }
        state.hotspot != null -> ServingNotice.StartingHotspot
        else -> null
    }

    // State, not a UiEvent, so the dialog is still there after the activity is recreated.
    private fun maybeRequestNotificationPermission() {
        if (Build.VERSION.SDK_INT < 33) return
        if (Preferences.wasAskedOnThisInstall(Preferences.PREF_NOTIFICATIONS_ASKED)) return
        if (!getApplication<Application>().canPostNotifications()) {
            notificationPromptOpen = true
            _uiState.update { it.copy(notificationPermissionPending = true) }
        }
    }

    fun onNotificationPermissionRequested() {
        Preferences.markAskedOnThisInstall(Preferences.PREF_NOTIFICATIONS_ASKED)
        _uiState.update { it.copy(notificationPermissionPending = false) }
    }

    fun onNotificationDialogDismissed() {
        onNotificationPermissionRequested()
        onNotificationPermissionResult(false)
    }

    fun onNotificationPermissionResult(granted: Boolean) {
        notificationsGranted = granted
        notificationPromptOpen = false
        if (granted && ServingState.notice.value != null) ServingService.start(getApplication())
        if (pickerAfterNotificationPrompt) {
            pickerAfterNotificationPrompt = false
            // Only while the hotspot still waits for a file: a share from another app may have come in meanwhile.
            val state = _uiState.value
            if (state.hotspot != null && !state.serverRunning && !state.actionButtonLoading) openPicker()
        }
    }

    private var notificationsGranted = getApplication<Application>().canPostNotifications()

    // What to do once local network access is granted; dropped if it isn't.
    private var afterLocalNetworkGrant: (() -> Unit)? = null

    /** Runs [action] now if other devices can reach the server, else once that's granted. */
    private fun withLocalNetwork(action: () -> Unit) {
        if (getApplication<Application>().isLocalNetworkGranted()) {
            action()
            return
        }
        afterLocalNetworkGrant = action
        _uiState.update { it.copy(localNetworkPermissionRequest = true) }
    }

    fun onLocalNetworkPermissionRequestTaken() {
        _uiState.update { it.copy(localNetworkPermissionRequest = false) }
    }

    fun onLocalNetworkPermissionResult(granted: Boolean) {
        val action = afterLocalNetworkGrant
        afterLocalNetworkGrant = null
        if (granted) action?.invoke() else hotspot.abandonIdle()
    }

    fun showLocalNetworkDialog(dialog: LocalNetworkDialog) {
        _uiState.update { it.copy(localNetworkDialog = dialog) }
    }

    fun onLocalNetworkDialogContinue() {
        _uiState.update { it.copy(localNetworkDialog = null) }
    }

    fun onLocalNetworkDialogDismissed() {
        _uiState.update { it.copy(localNetworkDialog = null) }
        onLocalNetworkPermissionResult(false)
    }

    /** The dialog's settings button had nowhere to go, so it can't be resolved from here. */
    fun onLocalNetworkSettingsMissing() {
        onLocalNetworkDialogDismissed()
        postToast(R.string.info_no_settings)
    }

    fun purgeStaleCacheOnLaunch() {
        if (launchCacheHandled) return
        launchCacheHandled = true
        purgeInBackground()
    }

    fun onImportClicked() {
        if (rejectIfBusy()) return
        openPicker()
    }

    fun checkForUpdates() {
        if (_updateCheck.value == UpdateCheckState.Checking) return
        _updateCheck.value = UpdateCheckState.Checking
        updateCheckJob = viewModelScope.launch {
            _updateCheck.value = UpdateCheckState.Done(checkForUpdate(BuildConfig.VERSION_NAME))
        }
    }

    /** Drops a check in progress or its shown result, e.g. on leaving Settings. */
    fun cancelUpdateCheck() {
        updateCheckJob?.cancel()
        _updateCheck.value = UpdateCheckState.Idle
    }

    fun onSettingsShortcut() {
        _events.trySend(UiEvent.OpenSettings)
    }

    /** Shows what's in progress, or starts a share as the Share file shortcut does. */
    fun onTileClicked() {
        val state = _uiState.value
        when {
            state.serverRunning && state.hotspot != null -> _events.trySend(UiEvent.OpenHotspotScreen)
            state.serverRunning || state.actionButtonLoading || state.serverPoweringDown ||
                state.hotspotStarting || state.hotspotStopping -> _events.trySend(UiEvent.ShowMainScreen)
            else -> onShortcut(shortcutFor(QuickShareEntry.TILE))
        }
    }

    /** Picks files for the current share's network, or by the keyboard setting when nothing is shared. */
    fun onSelectFilesShortcut() {
        onShortcut(if (sharingNothing()) shortcutFor(QuickShareEntry.KEYBOARD) else AppShortcut.SHARE_FILE)
    }

    fun onFilesDropped(uris: List<Uri>) {
        viewModelScope.launch {
            val sources = fileRepo.openNow(uris)
            releaseHeldDrop()
            heldDrop = sources
            onDropped { importDropped(sources) }
        }
    }

    private fun importDropped(sources: List<ImportSource>) {
        launchCacheHandled = true
        pickerOpenedForHotspot = false
        withLocalNetwork {
            if (heldDrop !== sources) return@withLocalNetwork
            heldDrop = null
            if (rejectIfBusy()) {
                sources.forEach { (it as? ImportSource.Opened)?.close() }
                return@withLocalNetwork
            }
            importSources(sources)
        }
    }

    private fun releaseHeldDrop() {
        heldDrop?.forEach { (it as? ImportSource.Opened)?.close() }
        heldDrop = null
    }

    fun onTextDropped(text: String) = onDropped { onSharedTextReceived(text) }

    private fun onDropped(import: () -> Unit) {
        if (!sharingNothing() || shortcutFor(QuickShareEntry.DROP) != AppShortcut.SHARE_HOTSPOT) {
            import()
            return
        }
        _events.trySend(UiEvent.ShowMainScreen)
        hotspot.onHotspotClicked(thenImport = import)
    }

    private fun sharingNothing(): Boolean = _uiState.value.let {
        !it.serverRunning && it.hotspot == null && !it.actionButtonLoading && !it.serverPoweringDown &&
            !it.hotspotStarting && !it.hotspotStopping
    }

    private fun shortcutFor(entry: QuickShareEntry): AppShortcut =
        when (getApplication<Application>().quickShareMethod(entry)) {
            QuickShareMethod.NETWORK -> AppShortcut.SHARE_FILE
            QuickShareMethod.HOTSPOT -> AppShortcut.SHARE_HOTSPOT
        }

    /** Does what the matching button would, from whichever screen and state the app is in. */
    fun onShortcut(shortcut: AppShortcut) {
        viewModelScope.launch {
            if (rejectIfBusy()) return@launch
            val state = _uiState.value
            when {
                // Including a hotspot still waiting for a file: back to picking one.
                shortcut == AppShortcut.SHARE_FILE || (state.hotspot != null && !state.serverRunning) -> {
                    _events.trySend(UiEvent.ShowMainScreen)
                    openPickerWhenReady()
                }
                state.hotspot != null -> _events.trySend(UiEvent.OpenHotspotScreen)
                else -> {
                    // The device can have changed since the shortcut was published, e.g. a new policy.
                    val unavailable = getApplication<Application>().hotspotUnavailableNow()
                    if (unavailable != null) {
                        postToast(unavailable.messageRes)
                        return@launch
                    }
                    _events.trySend(UiEvent.ShowMainScreen)
                    if (state.serverRunning) hotspot.onSwitchToHotspotClicked() else hotspot.onHotspotClicked()
                }
            }
        }
    }

    // For a hotspot waiting for a file, held until the notification prompt closes, which then opens it
    // once; that's the only case its answer opens one for.
    private fun openPickerWhenReady() {
        if (notificationPromptOpen && _uiState.value.hotspot != null && !_uiState.value.serverRunning) {
            pickerAfterNotificationPrompt = true
        } else {
            openPicker()
        }
    }

    private fun openPicker() = withLocalNetwork {
        pickerOpenedForHotspot = _uiState.value.hotspot != null
        if (_uiState.value.damEnabled) {
            if (hasDirectAccessPermission()) {
                _events.trySend(UiEvent.OpenDamBrowser)
            } else {
                _events.trySend(UiEvent.RequestDamPermission)
            }
        } else {
            _events.trySend(UiEvent.OpenSafPicker)
        }
    }

    fun onImportCanceled() {
        pickerOpenedForHotspot = false
        hotspot.abandonIdle()
    }

    // A share from another app closes the picker too. Both arrive just before resuming, so onAppResumed can tell.
    private fun onPickerClosedEmpty() {
        pickerOpenedForHotspot = false
        pickerCanceledUnresolved = true
    }

    fun onShareRefused() {
        postToast(R.string.info_share_no_access)
    }

    /** No system file picker on the device; sharing from another app still works. */
    fun onFilePickerMissing() {
        onImportCanceled()
        postToast(R.string.info_no_file_picker)
    }

    fun onFilesPicked(uris: List<Uri>) {
        if (uris.isEmpty()) {
            onPickerClosedEmpty()
            return
        }
        importSources(uris.map(ImportSource::Link))
    }

    private fun importSources(sources: List<ImportSource>) {
        if (rejectIfBusy()) return
        val compression = _uiState.value.zipCompression
        runImport { control ->
            fileRepo.importSources(sources, compression, control) { progress ->
                if (!control.aborted) _uiState.update { it.copy(importProgress = progress) }
            }
        }
    }

    private fun runImport(import: suspend (ImportControl) -> ImportResult) {
        val forHotspot = _uiState.value.hotspot != null || pickerOpenedForHotspot
        pickerOpenedForHotspot = false
        if (forHotspot && _uiState.value.hotspot == null) {
            postToast(R.string.hotspot_lost_stopped)
            return
        }
        setLoading(true)
        importRunning = true
        val control = ImportControl()
        val outcome = CompletableDeferred<ImportResult>()
        importInProgress = control to outcome
        _uiState.update { it.copy(importCancelable = true) }
        viewModelScope.launch {
            // The purge would otherwise take the new file too.
            pendingPurge?.join()
            // Its own job, as a provider can block this for good, and the result mustn't wait for that.
            val work = viewModelScope.launch(Dispatchers.IO) { outcome.complete(import(control)) }
            val watchdog = launch {
                while (true) {
                    delay(IMPORT_STALL_CHECK_INTERVAL)
                    if (control.stalled() && outcome.complete(ImportResult.Incomplete)) control.abort()
                }
            }
            val result = outcome.await()
            watchdog.cancel()
            work.cancel()
            importInProgress = null
            _uiState.update { it.copy(importCancelable = false) }
            handleImportResult(result, forHotspot)
        }
    }

    /** True if there was an import to cancel. */
    fun cancelImport(): Boolean {
        val (control, outcome) = importInProgress ?: return false
        // It had already finished.
        if (!outcome.complete(ImportResult.Canceled)) return false
        control.abort()
        return true
    }

    fun onDirectAccessPermissionResult(granted: Boolean) {
        if (granted) {
            _events.trySend(UiEvent.OpenDamBrowser)
        } else {
            onImportCanceled()
            postToast(R.string.page_info_permissiondenied_msg)
        }
    }

    /** Called by the DAM browser when a permission check fails mid-browse (permission revoked). */
    fun onDamPermissionRevoked() {
        postToast(R.string.page_info_permissiondenied_msg)
    }

    fun onDirectAccessFileChosen(path: String) {
        if (rejectIfBusy()) return
        runImport { fileRepo.importDirectAccessFile(path) }
    }

    fun onSharedFilesReceived(uris: List<Uri>) {
        launchCacheHandled = true
        pickerOpenedForHotspot = false
        withLocalNetwork { onFilesPicked(uris) }
    }

    /** Handles a plain-text share (e.g. a URL) by writing it to a generated .txt file and importing that. */
    fun onSharedTextReceived(text: String) {
        launchCacheHandled = true
        pickerOpenedForHotspot = false
        if (text.isBlank()) return
        withLocalNetwork {
            if (rejectIfBusy()) return@withLocalNetwork
            runImport { fileRepo.importSharedText(text) }
        }
    }

    private suspend fun handleImportResult(result: ImportResult, forHotspot: Boolean) {
        val sharing = _uiState.value.let { it.serverRunning && !it.serverPoweringDown }
        handleImportOutcome(result, sharing, forHotspot)
        importRunning = false
        if (result !is ImportResult.Success) {
            purgeInBackground(_uiState.value.fileInfo.path.takeIf { _uiState.value.serverRunning })
        }
        setLoading(false)
    }

    private suspend fun handleImportOutcome(result: ImportResult, sharing: Boolean, forHotspot: Boolean) {
        when (result) {
            is ImportResult.Success -> {
                if (forHotspot && _uiState.value.hotspot == null) {
                    discardHotspotImport()
                    return
                }
                stopFileObserver()
                _uiState.update { it.copy(fileInfo = result.fileInfo) }
                purgeInBackground(result.fileInfo.path)
                startServing(result.fileInfo, forHotspot = forHotspot)
            }
            ImportResult.EmptySelection -> hotspot.abandonIdle()
            ImportResult.Canceled -> hotspot.abandonIdle()
            ImportResult.FileGone -> importFailed(sharing, PageType.FILE_REMOVED, R.string.page_info_fileremoved_msg)
            ImportResult.DirectAccessPathMissing -> {
                postToast(R.string.dam_path_not_found)
                hotspot.abandonIdle()
            }
            ImportResult.InsufficientStorage ->
                importFailed(sharing, PageType.INSUFFICIENT_STORAGE, R.string.page_info_insufficientstorage_msg)
            ImportResult.Incomplete ->
                importFailed(sharing, PageType.FILE_INCOMPLETE, R.string.page_info_incomplete_msg)
            is ImportResult.SelectionFailed ->
                importFailed(
                    sharing,
                    PageType.UNHANDLED_ERROR,
                    if (sharing) R.string.info_import_failed_sharing else R.string.page_info_unhandlederror_msg,
                    result.message,
                )
        }
    }

    // Told again, as the hotspot can have ended long before the copy did.
    private fun discardHotspotImport() {
        postToast(R.string.hotspot_lost_stopped)
        purgeInBackground()
    }

    private suspend fun importFailed(sharing: Boolean, page: PageType, @StringRes toastRes: Int, detail: String = "") {
        if (sharing) {
            if (!appInForeground) ServingService.notifyProblem(getApplication(), toastRes)
            postToast(toastRes)
            return
        }
        val samePage = _uiState.value.pageType == page
        _uiState.update { it.copy(pageType = page, errorDetail = detail) }
        if (samePage) notifyProblemPageIfAway(page)
        stopServing()
    }

    private suspend fun startServing(fileInfo: FileInfo, leavingHotspot: Boolean = false, forHotspot: Boolean = false) {
        rebindJob?.join()
        if (forHotspot && _uiState.value.hotspot == null) {
            discardHotspotImport()
            return
        }
        val keepsSelection = serverController.isRunning || !movedAutomatically
        if (!serverController.isRunning || leavingHotspot) {
            addressesAtManualPick = emptySet()
            movedAutomatically = false
        }
        val hotspot = _uiState.value.hotspot.takeUnless { leavingHotspot }
        val closingAddress = _uiState.value.hotspot?.address.takeIf { leavingHotspot }
        if (hotspot != null && !this.hotspot.isActive) {
            this.hotspot.onLost(HotspotLoss.STOPPED)
            return
        }

        val interfaces = if (hotspot != null) {
            listOf(InterfaceAddress(hotspot.address, AddressGroup.HOSTED))
        } else {
            val listed = NetworkUtils.listInterfaces(linkKinds.byInterface()).map { all -> all.filter { it.address != closingAddress } }.getOrElse {
                _uiState.update { it.copy(pageType = PageType.INTERFACE_LOOKUP_ERROR, interfaces = emptyList()) }
                stopServing()
                return
            }
            if (listed.isEmpty()) {
                _uiState.update { it.copy(pageType = PageType.NO_CONNECTION, interfaces = emptyList()) }
                stopServing()
                return
            }
            listed
        }

        val current = _uiState.value.selectedIp.takeIf { keepsSelection }
        val selected = interfaces.firstOrNull { it.address == current } ?: interfaces.first()
        val bindAddress = hotspot?.address ?: selected.bindHost.takeUnless { listensOnAllInterfaces() }
        val rebindRequired = this.hotspot.consumeRebindRequired()
        if (!serverController.isRunning || serverController.bindAddress != bindAddress || rebindRequired) {
            try {
                if (serverController.isRunning) {
                    startServerKeepingPort(bindAddress, serverController.port)
                } else {
                    startServer(bindAddress)
                }
            } catch (_: Exception) {
                postToast(R.string.info_exception_portinuse)
                stopServing()
                _uiState.update { it.copy(pageType = PageType.PORT_IN_USE) }
                return
            }
        }

        // Otherwise the address checks would move the server to another network.
        if (hotspot != null && _uiState.value.hotspot == null) {
            withContext(Dispatchers.IO) { serverController.stop() }
            if (forHotspot) discardHotspotImport()
            return
        }

        val openHotspotScreen = hotspot != null && this.hotspot.claimScreenOpening()

        _uiState.update {
            (if (leavingHotspot) this.hotspot.withoutHotspot(it) else it).copy(
                interfaces = interfaces,
                selectedIp = selected.address,
                suggestedIp = null,
                port = serverController.port,
                serverRunning = true,
                pageType = PageType.IMPORTED,
                hotspotScreenPending = it.hotspotScreenPending || openHotspotScreen,
            )
        }
        markSessionActive(hotspot != null)

        startFileObserver(fileInfo)
    }

    private fun listensOnAllInterfaces(): Boolean =
        if (serverController.isRunning && _uiState.value.hotspot == null) {
            serverController.bindAddress == null
        } else {
            _uiState.value.allInterfacesEnabled
        }

    private suspend fun startServer(bindAddress: String?, port: Int? = null, moving: Boolean = false): Boolean =
        withContext(Dispatchers.IO) {
            val requestedPort = port ?: Preferences.readInt(Preferences.PREF_SERVER_PORT) ?: 0
            val fileInfoProvider = { _uiState.value.fileInfo }
            val hasStoragePermission = { path: String -> !fileRepo.directModeDetect(path) || hasDirectAccessPermission() }
            if (moving) {
                serverController.restart(requestedPort, fileInfoProvider, hasStoragePermission, bindAddress)
            } else {
                serverController.start(requestedPort, fileInfoProvider, hasStoragePermission, bindAddress)
                true
            }
        }

    private suspend fun startServerKeepingPort(bindAddress: String?, port: Int, moving: Boolean = false): Boolean =
        try {
            startServer(bindAddress, port, moving)
        } catch (error: Exception) {
            if (Preferences.readInt(Preferences.PREF_SERVER_PORT)?.takeIf { it > 0 } != null) throw error
            startServer(bindAddress, moving = moving).also { started ->
                if (started) postToast(R.string.page_imported_port_changed, port.toString(), serverController.port.toString())
            }
        }

    fun onIpSelected(ip: String) {
        val entry = _uiState.value.interfaces.firstOrNull { it.address == ip } ?: run {
            postToast(R.string.page_imported_iface_address_gone)
            return
        }
        val bound = serverController.bindAddress
        if (!serverController.isRunning || bound == null || _uiState.value.hotspot != null || bound == entry.bindHost) {
            applyManualPick(ip)
            return
        }
        if (rebindJob?.isActive == true || rejectIfBusy()) return
        if (refuseIfDownloading()) return
        rebindJob = viewModelScope.launch {
            val port = serverController.port
            try {
                if (!startServerKeepingPort(entry.bindHost, port, moving = true)) return@launch
                applyManualPick(ip)
                _uiState.update { it.copy(port = serverController.port) }
            } catch (_: Exception) {
                postToast(R.string.page_imported_iface_switch_failed)
                val restored = runCatching { startServerKeepingPort(bound, port, moving = true) }
                if (restored.isSuccess) {
                    if (restored.getOrThrow()) _uiState.update { it.copy(port = serverController.port) }
                } else {
                    showPortInUse()
                }
            }
        }.also { it.invokeOnCompletion { retrySkippedAddressCheck() } }
    }

    private suspend fun checkAddresses(settled: Boolean): InterfaceAddress? {
        if (!canCheckAddresses()) {
            addressCheckSkipped = _uiState.value.serverRunning
            return null
        }
        val listed = NetworkUtils.listInterfaces(linkKinds.byInterface()).getOrNull()?.takeIf { it.isNotEmpty() } ?: return null
        if (!canCheckAddresses()) {
            addressCheckSkipped = _uiState.value.serverRunning
            return null
        }
        val state = _uiState.value
        val takeBetter = movedAutomatically && ServingState.activeTransfers.value == 0
        val best = when (val change = addressChange(listed, state.selectedIp, addressesAtManualPick, takeBetter)) {
            is AddressChange.MoveTo -> {
                if (!settled && change.address.address.contains(':') && listed.any { it.address == state.selectedIp }) {
                    return change.address
                }
                change.address
            }
            is AddressChange.Stay -> {
                val suggestion = change.suggestion
                val holdSuggestion = !settled && suggestion != null && suggestion.contains(':') && suggestion != state.suggestedIp
                val shown = if (holdSuggestion) state.suggestedIp?.takeIf { ip -> listed.any { it.address == ip } } else suggestion
                if (listed != state.interfaces || shown != state.suggestedIp) {
                    _uiState.update { it.copy(interfaces = listed, suggestedIp = shown) }
                }
                return if (holdSuggestion) listed.first { it.address == suggestion } else null
            }
        }
        rebindJob = viewModelScope.launch {
            val port = serverController.port
            movedAutomatically = true
            if (serverController.bindAddress != null) {
                try {
                    if (!startServerKeepingPort(best.bindHost, port, moving = true)) return@launch
                } catch (_: Exception) {
                    postToast(R.string.info_exception_portinuse)
                    showPortInUse()
                    return@launch
                }
            }
            _uiState.update {
                it.copy(interfaces = listed, selectedIp = best.address, suggestedIp = null, port = serverController.port)
            }
            postToast(R.string.page_imported_iface_address_changed)
        }.also { it.invokeOnCompletion { retrySkippedAddressCheck() } }
        return null
    }

    private fun retrySkippedAddressCheck() {
        if (!addressCheckSkipped) return
        addressCheckSkipped = false
        addressCheckRequests.tryEmit(Unit)
    }

    private fun canCheckAddresses(): Boolean {
        val state = _uiState.value
        return state.serverRunning && !state.serverPoweringDown && state.hotspot == null &&
            !state.actionButtonLoading && rebindJob?.isActive != true
    }

    private fun applyManualPick(ip: String) {
        movedAutomatically = false
        addressesAtManualPick = _uiState.value.interfaces.mapTo(HashSet()) { it.address }
        _uiState.update { it.copy(selectedIp = ip, suggestedIp = null) }
    }

    fun toggleAllInterfaces() {
        val newValue = !_uiState.value.allInterfacesEnabled
        Preferences.writeBool(Preferences.PREF_SERVER_ALL_INTERFACES, newValue)
        _uiState.update { it.copy(allInterfacesEnabled = newValue) }
        if (_uiState.value.serverRunning) postToast(R.string.settings_server_port_dialog_serveractive)
    }

    fun onShutdownClicked() {
        val canceledImport = cancelImport()
        if (canceledImport && !_uiState.value.serverRunning) return
        if (_uiState.value.actionButtonLoading && !canceledImport) {
            postToast(R.string.info_pending_fileprocessing_shutdown)
            return
        }
        if (!_uiState.value.serverRunning || _uiState.value.serverPoweringDown) {
            postToast(R.string.info_pending_servershutdown)
            return
        }
        // The notice clears now, so the service would otherwise stop before the purge is counted.
        ServingState.purgeStarted()
        stopHoldsPurge = true
        _uiState.update { it.copy(serverPoweringDown = true) }
        viewModelScope.launch {
            rebindJob?.join()
            withContext(Dispatchers.IO) { serverController.stop() }
            onServerStopped()
        }
    }

    private fun onServerStopped(page: PageType? = null) {
        viewModelScope.launch(Dispatchers.Main.immediate) {
            stopFileObserver()
            clearSessionMarker()
            val stoppedPage = page ?: pageAfterStop
            pageAfterStop = PageType.LANDING
            // A running import writes there too.
            if (!importRunning) purgeInBackground()
            releaseStopPurgeHold()
            hotspot.stopSession()
            _uiState.update {
                it.copy(
                    serverRunning = false,
                    serverPoweringDown = false,
                    pageType = if (it.pageType == PageType.IMPORTED) stoppedPage else it.pageType,
                )
            }
        }
    }

    private fun notifySharingStoppedIfAway(@StringRes reason: Int) {
        if (!appInForeground) ServingService.notifyProblem(getApplication(), R.string.page_info_idlestopped_label, reason)
    }

    private suspend fun notifyProblemPagesWhileAway() {
        _uiState.map { it.pageType }.distinctUntilChanged().collect(::notifyProblemPageIfAway)
    }

    private fun notifyProblemPageIfAway(page: PageType) {
        if (appInForeground) return
        val (title, text) = when (page) {
            PageType.NO_CONNECTION -> R.string.page_info_noconnection_label to R.string.page_info_noconnection_msg
            PageType.INTERFACE_LOOKUP_ERROR -> R.string.page_info_interfacelookuperror_label to R.string.page_info_interfacelookuperror_msg
            PageType.FILE_REMOVED -> R.string.page_info_fileremoved_label to R.string.page_info_fileremoved_msg
            PageType.FILE_MODIFIED -> R.string.page_info_filemodified_label to R.string.page_info_filemodified_msg
            PageType.FILE_INCOMPLETE -> R.string.page_info_incomplete_label to R.string.page_info_incomplete_msg
            PageType.INSUFFICIENT_STORAGE -> R.string.page_info_insufficientstorage_label to R.string.page_info_insufficientstorage_msg
            PageType.PORT_IN_USE -> R.string.page_info_portinuse_label to R.string.page_info_portinuse_msg
            PageType.UNHANDLED_ERROR -> R.string.page_info_unhandlederror_label to R.string.page_info_unhandlederror_msg
            PageType.LANDING, PageType.IMPORTED, PageType.HOTSPOT_FAILED, PageType.IDLE_STOPPED -> return
        }
        ServingService.notifyProblem(getApplication(), title, text)
    }

    private var stopHoldsPurge = false

    private fun releaseStopPurgeHold() {
        if (!stopHoldsPurge) return
        stopHoldsPurge = false
        ServingState.purgeEnded()
    }

    private fun purgeInBackground(keep: String? = null) {
        val previous = pendingPurge
        ServingState.purgeStarted()
        pendingPurge = viewModelScope.launch(Dispatchers.IO) {
            previous?.join()
            CacheManager.deleteCache(fileRepo.pickerDir(), keep)
        }.apply { invokeOnCompletion { ServingState.purgeEnded() } }
    }

    private suspend fun showPortInUse() {
        stopServing()
        _uiState.update { it.copy(pageType = PageType.PORT_IN_USE) }
    }

    private suspend fun stopServing() {
        withContext(Dispatchers.IO) {
            serverController.stop()
            stopFileObserver()
        }
        hotspot.stopSession()
        clearSessionMarker()
        _uiState.update { it.copy(serverRunning = false, serverPoweringDown = false) }
    }

    private fun startFileObserver(fileInfo: FileInfo) {
        stopFileObserver()
        val file = File(fileInfo.path)
        val parent = file.parentFile ?: return
        val mask = FileObserver.DELETE or FileObserver.MOVED_FROM or FileObserver.MODIFY
        val isDirectAccessFile = fileRepo.directModeDetect(fileInfo.path)

        // The File-based constructor (API 29+) avoids path-resolution edge cases with
        // symlinks/renames that the deprecated String-path constructor is prone to.
        fileObserver = if (Build.VERSION.SDK_INT >= 29) {
            object : FileObserver(parent, mask) {
                override fun onEvent(event: Int, path: String?) =
                    handleFileObserverEvent(event, path, file, isDirectAccessFile)
            }
        } else {
            @Suppress("DEPRECATION")
            object : FileObserver(parent.path, mask) {
                override fun onEvent(event: Int, path: String?) =
                    handleFileObserverEvent(event, path, file, isDirectAccessFile)
            }
        }.also { it.startWatching() }
    }

    private fun handleFileObserverEvent(event: Int, path: String?, file: File, isDirectAccessFile: Boolean) {
        if (path != file.name) return
        when (event and FileObserver.ALL_EVENTS) {
            FileObserver.DELETE, FileObserver.MOVED_FROM -> {
                if (!file.exists()) {
                    val session = serverController.sessionId
                    viewModelScope.launch {
                        if (serverController.sessionId != session) return@launch
                        if (isDirectAccessFile && !hasDirectAccessPermission()) {
                            // The file didn't actually go anywhere -- losing MANAGE_EXTERNAL_STORAGE
                            // makes scoped storage report it as gone, which looks identical to a
                            // real delete/move at this level.
                            postToast(R.string.page_info_permissiondenied_msg)
                            notifySharingStoppedIfAway(R.string.page_info_permissiondenied_msg)
                            onServerStopped()
                        } else {
                            _uiState.update { it.copy(pageType = PageType.FILE_REMOVED) }
                            stopServing()
                        }
                    }
                }
            }
            FileObserver.MODIFY -> {
                if (isDirectAccessFile && file.exists()) {
                    val session = serverController.sessionId
                    viewModelScope.launch {
                        if (serverController.sessionId != session) return@launch
                        _uiState.update { it.copy(pageType = PageType.FILE_MODIFIED) }
                        stopServing()
                    }
                }
            }
        }
    }

    private fun stopFileObserver() {
        fileObserver?.stopWatching()
        fileObserver = null
    }

    fun onAppPaused() {
        appInForeground = false
    }

    fun onAppResumed() {
        appInForeground = true
        if (pickerCanceledUnresolved) {
            pickerCanceledUnresolved = false
            if (!_uiState.value.actionButtonLoading) hotspot.abandonIdle()
        }
        addressCheckRequests.tryEmit(Unit)
        _uiState.update {
            it.copy(
                vpnLockdown = NetworkUtils.isVpnLockdownEnabled(getApplication()),
                appLanguage = if (Build.VERSION.SDK_INT >= 33) getApplication<Application>().appLanguageName() else null,
            )
        }
        hotspot.onAppResumed()
        if (_uiState.value.localNetworkDialog == LocalNetworkDialog.SETTINGS && getApplication<Application>().isLocalNetworkGranted()) {
            _uiState.update { it.copy(localNetworkDialog = null) }
            onLocalNetworkPermissionResult(true)
        }
        val granted = getApplication<Application>().canPostNotifications()
        if (granted && !notificationsGranted && ServingState.notice.value != null) ServingService.start(getApplication())
        notificationsGranted = granted
    }

    private suspend fun switchToHotspot(info: HotspotInfo) {
        rebindJob?.join()
        val previousBind = serverController.bindAddress
        val previousPort = serverController.port
        val started = runCatching { startServerKeepingPort(info.address, previousPort) }.isSuccess
        if (!hotspot.isActive) {
            withContext(Dispatchers.IO) { serverController.stop() }
            setLoading(false)
            return
        }
        if (!started) {
            hotspot.stopSession()
            postToast(R.string.hotspot_failed_generic)
            if (runCatching { startServerKeepingPort(previousBind, previousPort) }.isSuccess) {
                _uiState.update { it.copy(port = serverController.port) }
            } else {
                showPortInUse()
            }
            setLoading(false)
            return
        }
        hotspot.markScreenShown()
        _uiState.update {
            it.copy(
                hotspot = info,
                interfaces = listOf(InterfaceAddress(info.address, AddressGroup.HOSTED)),
                selectedIp = info.address,
                suggestedIp = null,
                port = serverController.port,
                hotspotScreenPending = true,
            )
        }
        markSessionActive(hotspot = true)
        setLoading(false)
    }

    fun onStopHotspotClicked() {
        if (rejectIfBusy()) return
        if (_uiState.value.hotspot == null || !_uiState.value.serverRunning) return
        _uiState.update { it.copy(hotspotStopping = true) }
        setLoading(true)
        viewModelScope.launch {
            hotspot.stopHotspot()
            startServing(_uiState.value.fileInfo, leavingHotspot = true)
            setLoading(false)
        }
    }

    fun setIdleStopMinutes(minutes: Int) {
        // Off is stored as 0, not cleared, or it would read back as the default.
        Preferences.writeInt(Preferences.PREF_SERVER_IDLE_MINUTES, minutes)
        _uiState.update { it.copy(idleStopMinutes = minutes) }
    }

    private fun stopForIdle(minutes: Int) {
        if (!_uiState.value.serverRunning || _uiState.value.serverPoweringDown || _uiState.value.actionButtonLoading) return
        // A notification reaches someone who isn't looking at the app; otherwise a toast will have to do.
        if (!ServingService.notifyIdleStopped(getApplication(), minutes)) postToast(R.string.info_idle_stopped)
        _uiState.update { it.copy(idleStoppedMinutes = minutes) }
        pageAfterStop = PageType.IDLE_STOPPED
        onShutdownClicked()
    }

    private fun markSessionActive(hotspot: Boolean) {
        Preferences.sessionActive = true
        Preferences.writeBool(Preferences.PREF_SESSION_HOTSPOT, hotspot)
    }

    private fun clearSessionMarker() {
        Preferences.sessionActive = false
    }

    // Revoking a runtime permission kills the process, so the next launch reports it instead.
    private fun reportAbruptSessionEnd() {
        if (!Preferences.sessionActive) return
        val wasHotspot = Preferences.readBool(Preferences.PREF_SESSION_HOTSPOT)
        clearSessionMarker()
        // From Android 17 both are under Nearby devices, so the one message covers either.
        val nearbyLost = wasHotspot && Build.VERSION.SDK_INT >= 33 && !hotspot.isNearbyGranted()
        if (nearbyLost || !getApplication<Application>().isLocalNetworkGranted()) {
            postToast(R.string.hotspot_lost_nearby)
        }
    }

    fun trySavePort(port: Int?, onSaved: () -> Unit) {
        viewModelScope.launch {
            val ownPort = serverController.isRunning && port == serverController.port
            if (port != null && !ownPort && NetworkUtils.isPortUsed(port)) {
                postToast(R.string.settings_server_port_dialog_portinuse)
                return@launch
            }
            Preferences.writeInt(Preferences.PREF_SERVER_PORT, port)
            // Don't touch `port` here -- it must keep reflecting whatever the server is
            // actually bound to until it's restarted, not the newly saved preference.
            _uiState.update { it.copy(savedPort = port ?: 0) }
            postToast(R.string.settings_server_port_dialog_saved)
            onSaved()
        }
    }

    fun toggleDam() {
        val enabled = !_uiState.value.damEnabled
        Preferences.writeBool(Preferences.PREF_CLIENT_DAM, enabled)
        _uiState.update { it.copy(damEnabled = enabled) }
    }

    private fun isDamBuildEligible(): Boolean =
        ManifestUtils.isDirectAccessModeEligible(getApplication())

    fun toggleFiu() {
        val newValue = !_uiState.value.fiuEnabled
        Preferences.writeBool(Preferences.PREF_CLIENT_FIU, newValue)
        _uiState.update { it.copy(fiuEnabled = newValue) }
    }

    fun setQuickShareMethod(entry: QuickShareEntry, method: QuickShareMethod) {
        Preferences.writeString(entry.prefKey, method.name)
        _uiState.update { it.copy(quickShareMethods = it.quickShareMethods + (entry to method)) }
    }

    fun toggleHaptics() {
        val newValue = !_uiState.value.hapticsEnabled
        Preferences.writeBool(Preferences.PREF_HAPTICS, newValue)
        _uiState.update { it.copy(hapticsEnabled = newValue) }
    }

    fun setZipCompression(compression: ZipCompression) {
        Preferences.writeString(Preferences.PREF_ZIP_COMPRESSION, compression.name)
        _uiState.update { it.copy(zipCompression = compression) }
    }

    private var themeChange: Job? = null

    /** [after] lets a closing dialog finish first, as its window can't change theme with the app's. */
    fun setThemeMode(mode: ThemeMode, after: Duration = Duration.ZERO) {
        Preferences.writeString(Preferences.PREF_THEME_MODE, mode.name)
        applyThemeMode(mode, after)
    }

    private fun applyThemeMode(mode: ThemeMode, after: Duration) {
        themeChange?.cancel()
        themeChange = viewModelScope.launch {
            delay(after)
            _uiState.update { it.copy(themeMode = mode) }
        }
    }

    fun restoreDefaults(themeAfter: Duration = Duration.ZERO) {
        Preferences.clearSettings()
        _uiState.update {
            it.copy(
                damEnabled = false,
                fiuEnabled = false,
                zipCompression = ZipCompression.NONE,
                allInterfacesEnabled = false,
                hotspotBand = null,
                idleStopMinutes = DEFAULT_IDLE_STOP_MINUTES,
                savedPort = 0,
                hapticsEnabled = true,
                quickShareMethods = emptyMap(),
            )
        }
        applyThemeMode(ThemeMode.SYSTEM, themeAfter)
        postToast(R.string.settings_general_defaults_success)
    }

    fun hasDirectAccessPermission(): Boolean = getApplication<Application>().hasDirectAccess()

    fun directoryLister(): FileRepository = fileRepo

    private fun setLoading(loading: Boolean) {
        // importProgress is only cleared when a new operation STARTS (loading = true), not when
        // one finishes -- clearing it on completion too raced with MainScreen's own
        // snapshotFlow-based collection of this value: snapshotFlow's channel is conflated, so if
        // this reset to null landed before the collector had consumed the prior (real, final)
        // progress value, that terminal value could be silently dropped in favor of the null,
        // leaving the progress bar permanently stuck just short of 100%.
        _uiState.update {
            it.copy(
                actionButtonLoading = loading,
                importProgress = if (loading) null else it.importProgress,
                loadingRun = if (loading) it.loadingRun + 1 else it.loadingRun,
            )
        }
        if (!loading) retrySkippedAddressCheck()
    }

    /** True (after toasting) if an import/action is already in progress and this call should bail. */
    private fun rejectIfBusy(): Boolean {
        if (!_uiState.value.actionButtonLoading) return false
        postToast(R.string.info_pending_fileprocessing)
        return true
    }

    private fun refuseIfDownloading(): Boolean {
        if (ServingState.activeTransfers.value == 0) return false
        postToast(R.string.page_imported_iface_switch_downloading)
        return true
    }

    private fun postToast(resId: Int, vararg args: String) {
        _events.trySend(UiEvent.Toast(ToastEvent(resId, args.toList())))
    }

    override fun onCleared() {
        cancelImport()
        releaseHeldDrop()
        idleDelay.close()
        connectivityManager.unregisterNetworkCallback(networkCallback)
        stopFileObserver()
        serverController.stop()
        hotspot.onCleared()
        clearSessionMarker()
        // Counted first, so the service stopping on the cleared notice waits for it.
        ServingState.purgeStarted()
        releaseStopPurgeHold()
        // viewModelScope's collector is already canceled.
        ServingState.setNotice(null)
        val stale = File(fileRepo.pickerDir()).listFiles()?.toList().orEmpty()
        CoroutineScope(Dispatchers.IO).launch { CacheManager.deleteFiles(stale) }
            .invokeOnCompletion { ServingState.purgeEnded() }
    }
}

