package dev.uint.qrserv.net

import android.app.AppOpsManager
import android.content.Context
import android.net.wifi.SoftApConfiguration
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.util.SparseIntArray
import androidx.annotation.RequiresApi
import androidx.core.util.size
import dev.uint.qrserv.R
import dev.uint.qrserv.util.isNearbyWifiGranted
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.net.Inet4Address
import java.net.NetworkInterface
import kotlin.coroutines.resume
import kotlin.time.Duration.Companion.milliseconds

data class HotspotInfo(
    val ssid: String,
    val passphrase: String,
    val security: HotspotSecurity,
    val securityName: String?,
    val address: String,
    val band: HotspotBand?,
    /** What a restart on the fast bands would get; null where the band can't be requested. */
    val fasterBand: HotspotBand?,
)

enum class HotspotBand {
    /** 2.4 and 5 GHz at once, under one network. */
    DUAL,

    FIVE_GHZ,

    /** Also the answer when the channels name no known band. */
    TWO_GHZ,

    /** Only ever reported, from a device's own default; never requested or offered. */
    SIX_GHZ,
}

val HotspotBand.labelRes: Int
    get() = when (this) {
        HotspotBand.DUAL -> R.string.hotspot_band_dual
        HotspotBand.FIVE_GHZ -> R.string.hotspot_band_5ghz
        HotspotBand.TWO_GHZ -> R.string.hotspot_band_2ghz
        HotspotBand.SIX_GHZ -> R.string.hotspot_band_6ghz
    }

enum class HotspotFailure {
    PERMISSION_DENIED,

    WIFI_CONTROL_DENIED,

    INCOMPATIBLE_MODE,

    TETHERING_DISALLOWED,

    NO_CHANNEL,

    NO_ADDRESS,

    GENERIC,
}

sealed interface HotspotStartResult {
    data class Started(val info: HotspotInfo) : HotspotStartResult
    data class Failed(val reason: HotspotFailure) : HotspotStartResult
    data object Stopped : HotspotStartResult
}

enum class HotspotLoss {
    STOPPED,
    WIFI_CONTROL_REVOKED,
}

class HotspotController(
    context: Context,
    private val onLost: (HotspotLoss) -> Unit,
    private val reportedLinkKinds: () -> Map<String, LinkKind>,
) {
    private val context = context.applicationContext
    // Null on a device without Wi-Fi.
    private val wifiManager: WifiManager? = this.context.getSystemService(WifiManager::class.java)
    private val appOps = this.context.getSystemService(AppOpsManager::class.java)
    private val mainHandler = Handler(Looper.getMainLooper())

    private var reservation: WifiManager.LocalOnlyHotspotReservation? = null
    private var callback: WifiManager.LocalOnlyHotspotCallback? = null
    private var appOpWatcher: AppOpsManager.OnOpChangedListener? = null

    var info: HotspotInfo? = null
        private set

    val isActive: Boolean
        get() = reservation != null

    /**
     * Bands the hotspot can be asked for, fastest first; empty where the band can't be requested. Asked of
     * Wi-Fi on each read, so a later read sees what an earlier one didn't.
     */
    val selectableBands: List<HotspotBand>
        get() {
            val wifiManager = wifiManager ?: return emptyList()
            return when {
                Build.VERSION.SDK_INT < 36 || !wifiManager.is5GHzBandSupported -> emptyList()
                wifiManager.isBridgedApConcurrencySupported ->
                    listOf(HotspotBand.DUAL, HotspotBand.FIVE_GHZ, HotspotBand.TWO_GHZ)
                else -> listOf(HotspotBand.FIVE_GHZ, HotspotBand.TWO_GHZ)
            }
        }

    /** True where [selectableBands] is empty only because this Android version can't request a band. */
    val bandChoiceNeedsNewerAndroid: Boolean
        get() = Build.VERSION.SDK_INT < 36 && wifiManager?.is5GHzBandSupported == true

    private var closingAddress: String? = null

    /**
     * Must be called while QRServ is in the foreground; the system refuses otherwise.
     * [band] null asks for the fastest one available.
     */
    suspend fun start(band: HotspotBand? = null): HotspotStartResult {
        info?.let { if (reservation != null) return HotspotStartResult.Started(it) }
        val stopsBefore = stops
        if (Build.VERSION.SDK_INT < 33) return HotspotStartResult.Failed(HotspotFailure.GENERIC)

        if (!context.isNearbyWifiGranted()) return HotspotStartResult.Failed(HotspotFailure.PERMISSION_DENIED)
        // Checked up front: the system would only report it as ERROR_GENERIC.
        if (!isWifiControlAllowed()) return HotspotStartResult.Failed(HotspotFailure.WIFI_CONTROL_DENIED)

        // After a restart, the old hotspot's address can linger -- and the new one often reuses it.
        closingAddress?.let { awaitAddressGone(it) }
        closingAddress = null
        val before = withContext(Dispatchers.IO) { ipv4Candidates() }.mapTo(HashSet()) { it.address }

        // Read once, so the band asked for and the faster band reported agree.
        val bands = selectableBands
        if (stops != stopsBefore) return HotspotStartResult.Stopped
        val newReservation = when (val started = requestReservationFor(band ?: bands.firstOrNull(), bands)) {
            is Requested.Started -> started.reservation
            is Requested.Failed -> {
                return if (stops != stopsBefore) HotspotStartResult.Stopped else HotspotStartResult.Failed(started.reason)
            }
        }
        if (stops != stopsBefore) {
            newReservation.close()
            return HotspotStartResult.Stopped
        }
        reservation = newReservation

        val chosen = awaitAddress(before)
        if (reservation !== newReservation) {
            return if (stops != stopsBefore) HotspotStartResult.Stopped else HotspotStartResult.Failed(HotspotFailure.GENERIC)
        }
        if (chosen == null || hotspotTurnedOutJoined(chosen.interfaceName, reportedLinkKinds())) {
            release()
            return HotspotStartResult.Failed(if (chosen == null) HotspotFailure.NO_ADDRESS else HotspotFailure.GENERIC)
        }

        val config = newReservation.softApConfiguration
        val newInfo = HotspotInfo(
            ssid = ssidOf(config),
            passphrase = config.passphrase.orEmpty(),
            security = securityOf(config.securityType),
            securityName = securityNameOf(config.securityType),
            address = chosen.address,
            band = if (Build.VERSION.SDK_INT >= 36) bandOf(config) else null,
            fasterBand = bands.firstOrNull(),
        )
        hotspotInterface = chosen.interfaceName
        info = newInfo
        watchWifiControl()
        return HotspotStartResult.Started(newInfo)
    }

    private var stops = 0

    fun stop() {
        stops++
        release()
    }

    private fun release() {
        appOpWatcher?.let { appOps.stopWatchingMode(it) }
        appOpWatcher = null
        // Cleared before closing, so an onStopped() the close triggers is recognized as ours.
        val closing = reservation
        reservation = null
        callback = null
        info?.let { closingAddress = it.address }
        info = null
        hotspotInterface = null
        closing?.close()
    }

    fun recheck() {
        if (reservation != null && !isWifiControlAllowed()) loseTo(HotspotLoss.WIFI_CONTROL_REVOKED)
    }

    fun recheckAddress() {
        if (info != null && hotspotTurnedOutJoined(hotspotInterface, reportedLinkKinds())) loseTo(HotspotLoss.STOPPED)
    }

    private var hotspotInterface: String? = null

    private sealed interface Requested {
        data class Started(val reservation: WifiManager.LocalOnlyHotspotReservation) : Requested
        data class Failed(val reason: HotspotFailure) : Requested
    }

    // From 36 the band can be chosen. 5 GHz is much faster, but 2.4 GHz-only clients can't see it and it can
    // be refused, so: both bands where the device can run them together, else 5 GHz, else the default. A
    // refused preferred band falls back the same way.
    @RequiresApi(33)
    private suspend fun requestReservationFor(band: HotspotBand?, selectable: List<HotspotBand>): Requested {
        if (Build.VERSION.SDK_INT >= 36 && band != null && band in selectable) {
            val attempts = when (band) {
                HotspotBand.DUAL -> listOf(
                    bands(SoftApConfiguration.BAND_2GHZ, SoftApConfiguration.BAND_5GHZ),
                    bands(SoftApConfiguration.BAND_5GHZ),
                )
                HotspotBand.FIVE_GHZ -> listOf(bands(SoftApConfiguration.BAND_5GHZ))
                HotspotBand.TWO_GHZ -> listOf(bands(SoftApConfiguration.BAND_2GHZ))
                HotspotBand.SIX_GHZ -> emptyList()
            }
            for (channels in attempts) {
                requestConfigured(channels)?.let { return it }
            }
        }
        return requestReservation()
    }

    @RequiresApi(36)
    private suspend fun requestConfigured(channels: SparseIntArray): Requested.Started? {
        val config = SoftApConfiguration.Builder().setChannels(channels).build()
        val started = requestReservation(config) as? Requested.Started ?: return null
        // Apps can't set a passphrase before 37, so make sure the framework still generated one.
        if (isPassphraseProtected(started.reservation.softApConfiguration)) return started
        callback = null
        started.reservation.close()
        return null
    }

    // Channel 0 lets the framework pick within each band.
    private fun bands(vararg bands: Int) = SparseIntArray().apply { bands.forEach { put(it, 0) } }

    // Each key is one AP; a key allowing several bands leaves the choice to the framework, which isn't visible.
    @RequiresApi(36)
    private fun bandOf(config: SoftApConfiguration): HotspotBand {
        val channels = config.channels
        val keys = (0 until channels.size).map(channels::keyAt)
        fun allows(band: Int) = keys.any { it and band != 0 }
        return when {
            keys.size > 1 && allows(SoftApConfiguration.BAND_2GHZ) -> HotspotBand.DUAL
            allows(SoftApConfiguration.BAND_5GHZ) -> HotspotBand.FIVE_GHZ
            allows(SoftApConfiguration.BAND_6GHZ) -> HotspotBand.SIX_GHZ
            else -> HotspotBand.TWO_GHZ
        }
    }

    @RequiresApi(33)
    private fun isPassphraseProtected(config: SoftApConfiguration): Boolean =
        !config.passphrase.isNullOrEmpty() && securityOf(config.securityType) != HotspotSecurity.OPEN

    @RequiresApi(33)
    private suspend fun requestReservation(
        config: SoftApConfiguration? = null,
    ): Requested = suspendCancellableCoroutine { continuation ->
        val wifiManager = wifiManager
        if (wifiManager == null) {
            continuation.resume(Requested.Failed(HotspotFailure.GENERIC))
            return@suspendCancellableCoroutine
        }
        val cb = object : WifiManager.LocalOnlyHotspotCallback() {
            override fun onStarted(reservation: WifiManager.LocalOnlyHotspotReservation) {
                if (continuation.isActive) {
                    continuation.resume(Requested.Started(reservation))
                } else {
                    // The caller was canceled -- nothing else would close it.
                    reservation.close()
                }
            }

            override fun onFailed(reason: Int) {
                if (continuation.isActive) {
                    continuation.resume(Requested.Failed(failureOf(reason)))
                } else if (callback === this) {
                    loseTo(HotspotLoss.STOPPED)
                }
            }

            override fun onStopped() {
                if (continuation.isActive) {
                    continuation.resume(Requested.Failed(HotspotFailure.GENERIC))
                } else if (callback === this) {
                    loseTo(HotspotLoss.STOPPED)
                }
            }
        }
        callback = cb
        try {
            if (config != null && Build.VERSION.SDK_INT >= 36) {
                wifiManager.startLocalOnlyHotspotWithConfiguration(config, context.mainExecutor, cb)
            } else {
                wifiManager.startLocalOnlyHotspot(cb, mainHandler)
            }
        } catch (_: SecurityException) {
            callback = null
            continuation.resume(Requested.Failed(HotspotFailure.PERMISSION_DENIED))
        } catch (_: IllegalStateException) {
            callback = null
            continuation.resume(Requested.Failed(HotspotFailure.GENERIC))
        }
    }

    private suspend fun awaitAddressGone(address: String) = withContext(Dispatchers.IO) {
        repeat(ADDRESS_POLL_ATTEMPTS) {
            if (ipv4Candidates().none { it.address == address }) return@withContext
            delay(ADDRESS_POLL_INTERVAL)
        }
    }

    // The address can appear a moment after onStarted().
    private suspend fun awaitAddress(before: Set<String>): Ipv4Candidate? = withContext(Dispatchers.IO) {
        var seen: String? = null
        repeat(ADDRESS_POLL_ATTEMPTS) { attempt ->
            val lastChance = attempt == ADDRESS_POLL_ATTEMPTS - 1
            val candidates = ipv4Candidates()
            val address = chooseHotspotAddress(before, candidates, reportedLinkKinds(), lastChance)
            // Twice: a network being joined has its address just before it's reported.
            if (address != null && (address == seen || lastChance)) {
                return@withContext candidates.first { it.address == address }
            }
            seen = address
            delay(ADDRESS_POLL_INTERVAL)
        }
        null
    }

    private fun watchWifiControl() {
        val watcher = AppOpsManager.OnOpChangedListener { _, packageName ->
            if (packageName == context.packageName) {
                mainHandler.post { recheck() }
            }
        }
        appOps.startWatchingMode(OP_CHANGE_WIFI_STATE, context.packageName, watcher)
        appOpWatcher = watcher
    }

    fun isWifiControlAllowed(): Boolean {
        if (Build.VERSION.SDK_INT < 29) return true
        @Suppress("DEPRECATION") // Its replacement is flag-gated; this one is on every 33+ device.
        val mode = appOps.unsafeCheckOpNoThrow(OP_CHANGE_WIFI_STATE, Process.myUid(), context.packageName)
        return mode != AppOpsManager.MODE_IGNORED && mode != AppOpsManager.MODE_ERRORED
    }

    private fun loseTo(loss: HotspotLoss) {
        if (reservation == null) return
        val started = info != null
        release()
        if (started) onLost(loss)
    }

    private fun ipv4Candidates(): List<Ipv4Candidate> = buildList {
        val interfaces = runCatching { NetworkInterface.getNetworkInterfaces() }.getOrNull() ?: return@buildList
        for (networkInterface in interfaces) {
            for (addr in networkInterface.inetAddresses) {
                if (addr !is Inet4Address) continue
                val host = addr.hostAddress ?: continue
                add(
                    Ipv4Candidate(
                        host,
                        isPrivate = addr.isSiteLocalAddress,
                        endsInOne = addr.address[3].toInt() == 1,
                        interfaceName = networkInterface.name.orEmpty(),
                    ),
                )
            }
        }
    }

    @RequiresApi(33)
    private fun ssidOf(config: SoftApConfiguration): String {
        // WifiSsid.toString() quotes a UTF-8 SSID.
        val raw = config.wifiSsid?.toString().orEmpty()
        return if (raw.length >= 2 && raw.startsWith('"') && raw.endsWith('"')) raw.substring(1, raw.length - 1) else raw
    }

    @RequiresApi(30)
    private fun securityOf(type: Int): HotspotSecurity = when (type) {
        SoftApConfiguration.SECURITY_TYPE_OPEN,
        SoftApConfiguration.SECURITY_TYPE_WPA3_OWE,
        SoftApConfiguration.SECURITY_TYPE_WPA3_OWE_TRANSITION,
        -> HotspotSecurity.OPEN
        SoftApConfiguration.SECURITY_TYPE_WPA3_SAE -> HotspotSecurity.SAE
        else -> HotspotSecurity.WPA
    }

    @RequiresApi(30)
    private fun securityNameOf(type: Int): String? = when (type) {
        SoftApConfiguration.SECURITY_TYPE_WPA2_PSK -> "WPA2"
        SoftApConfiguration.SECURITY_TYPE_WPA3_SAE_TRANSITION -> "WPA2/WPA3"
        SoftApConfiguration.SECURITY_TYPE_WPA3_SAE -> "WPA3"
        SoftApConfiguration.SECURITY_TYPE_WPA3_OWE_TRANSITION,
        SoftApConfiguration.SECURITY_TYPE_WPA3_OWE,
        -> "OWE"
        else -> null
    }

    private fun failureOf(reason: Int): HotspotFailure = when (reason) {
        WifiManager.LocalOnlyHotspotCallback.ERROR_INCOMPATIBLE_MODE -> HotspotFailure.INCOMPATIBLE_MODE
        WifiManager.LocalOnlyHotspotCallback.ERROR_TETHERING_DISALLOWED -> HotspotFailure.TETHERING_DISALLOWED
        WifiManager.LocalOnlyHotspotCallback.ERROR_NO_CHANNEL -> HotspotFailure.NO_CHANNEL
        else -> HotspotFailure.GENERIC
    }

    private companion object {
        /** "Wi-Fi control"; not a public constant. */
        const val OP_CHANGE_WIFI_STATE = "android:change_wifi_state"
        const val ADDRESS_POLL_ATTEMPTS = 25
        val ADDRESS_POLL_INTERVAL = 200.milliseconds
    }
}
