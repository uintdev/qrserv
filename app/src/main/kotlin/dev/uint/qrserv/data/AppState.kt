package dev.uint.qrserv.data

import dev.uint.qrserv.net.HotspotAvailability
import dev.uint.qrserv.net.HotspotBand
import dev.uint.qrserv.net.HotspotFailure
import dev.uint.qrserv.net.HotspotInfo
import java.util.zip.Deflater

enum class PageType {
    LANDING,
    IMPORTED,
    NO_CONNECTION,
    INTERFACE_LOOKUP_ERROR,
    FILE_REMOVED,
    FILE_MODIFIED,
    INSUFFICIENT_STORAGE,
    FILE_INCOMPLETE,
    PORT_IN_USE,
    UNHANDLED_ERROR,

    HOTSPOT_FAILED,

    /** Sharing stopped by the idle timeout; see [AppUiState.idleStoppedMinutes]. */
    IDLE_STOPPED,
}

/**
 * How reachable an address is likely to be from another device. Declaration order is the list's sort order,
 * most reachable first.
 */
enum class AddressGroup { ROUTABLE, HOSTED, LINK_LOCAL, LOOPBACK }

/** One address this device can be reached at, and the group it is listed under. */
data class InterfaceAddress(val address: String, val group: AddressGroup, val bindHost: String = address)

/** One entry inside a multi-file archive. */
data class ArchivedEntry(val name: String, val size: Long)

/** Choices for the idle timeout, in minutes; 0 is off. */
val IdleStopOptions = listOf(0, 5, 10, 30, 60)

const val DEFAULT_IDLE_STOP_MINUTES = 10

enum class CompatibleBandWarning {
    DOWNLOAD_ACTIVE,

    CLIENT_SEEN,

    /** Nothing seen, but a device may have joined without opening the link. */
    NONE_SEEN,
}

enum class HotspotDialog {
    EXPLAIN_NEARBY,

    NEARBY_SETTINGS,

    WIFI_CONTROL_SETTINGS,
}

enum class LocalNetworkDialog {
    EXPLAIN,

    SETTINGS,
}

/** User's app theme preference, persisted via [dev.uint.qrserv.data.Preferences]. */
enum class ThemeMode { SYSTEM, DARK, LIGHT }

/** Reads the persisted theme preference, defaulting to SYSTEM if unset or unrecognized. */
fun readPersistedThemeMode(): ThemeMode =
    Preferences.readString(Preferences.PREF_THEME_MODE)
        ?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() }
        ?: ThemeMode.SYSTEM

/** How a quick way in starts a share when nothing is being shared; an ongoing share keeps its own. */
enum class QuickShareMethod { NETWORK, HOTSPOT }

enum class QuickShareEntry(val prefKey: String) {
    TILE(Preferences.PREF_TILE_ACTION),
    DROP(Preferences.PREF_DROP_ACTION),
    KEYBOARD(Preferences.PREF_KEYBOARD_ACTION),
}

fun readPersistedQuickShareMethod(entry: QuickShareEntry): QuickShareMethod =
    Preferences.readString(entry.prefKey)
        ?.let { runCatching { QuickShareMethod.valueOf(it) }.getOrNull() }
        ?: QuickShareMethod.NETWORK

enum class ZipCompression(val level: Int) {
    NONE(Deflater.NO_COMPRESSION),
    FAST(Deflater.BEST_SPEED),
    NORMAL(Deflater.DEFAULT_COMPRESSION),
}

fun readPersistedZipCompression(): ZipCompression =
    Preferences.readString(Preferences.PREF_ZIP_COMPRESSION)
        ?.let { name -> ZipCompression.entries.firstOrNull { it.name == name } }
        ?: ZipCompression.NONE

/**
 * Import progress. The bar follows [bytesCopied]/[totalBytes], which hold file counts when the total size
 * isn't known; [completedFiles]/[totalFiles] is the count shown for several files.
 */
data class ImportProgress(
    val completedFiles: Int,
    val totalFiles: Int,
    val bytesCopied: Long,
    val totalBytes: Long,
) {
    val isFinal: Boolean get() = completedFiles >= totalFiles

    // From file counts when final: a Float fraction of a large file can stop just short of 1.
    val fraction: Float
        get() = when {
            isFinal -> 1f
            totalBytes > 0 -> (bytesCopied.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
            else -> 0f
        }

    val currentFile: Int?
        get() = if (totalFiles > 1) minOf(completedFiles + 1, totalFiles) else null
}

data class FileInfo(
    val name: String = "",
    val path: String = "",
    val pathPart: String = "",
    val length: Long = 0,
    val archived: List<ArchivedEntry> = emptyList(),
)

data class AppUiState(
    val pageType: PageType = PageType.LANDING,
    val actionButtonLoading: Boolean = false,
    val importCancelable: Boolean = false,
    val serverRunning: Boolean = false,
    val serverPoweringDown: Boolean = false,
    val fileInfo: FileInfo = FileInfo(),
    val interfaces: List<InterfaceAddress> = emptyList(),
    val selectedIp: String = "",
    val port: Int = 0,
    val savedPort: Int = 0,
    val damEnabled: Boolean = false,
    val damBuildIneligible: Boolean = false,
    val damDeviceUnsupported: Boolean = false,
    val fiuEnabled: Boolean = false,
    val zipCompression: ZipCompression = ZipCompression.NONE,
    val allInterfacesEnabled: Boolean = false,
    val vpnLockdown: Boolean = false,
    val suggestedIp: String? = null,
    val importProgress: ImportProgress? = null,
    val loadingRun: Int = 0,
    /** Raw exception detail shown (and copyable) on [PageType.UNHANDLED_ERROR]. */
    val errorDetail: String = "",
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val hapticsEnabled: Boolean = true,
    val quickShareMethods: Map<QuickShareEntry, QuickShareMethod> = emptyMap(),
    /** Null when following the system. */
    val appLanguage: String? = null,
    val notificationPermissionPending: Boolean = false,
    val localNetworkDialog: LocalNetworkDialog? = null,
    val localNetworkPermissionRequest: Boolean = false,
    val hotspot: HotspotInfo? = null,
    val hotspotStarting: Boolean = false,
    val hotspotStopping: Boolean = false,
    val hotspotAvailability: HotspotAvailability = HotspotAvailability(),
    val hotspotFailure: HotspotFailure? = null,
    val hotspotDialog: HotspotDialog? = null,
    val nearbyPermissionRequest: Boolean = false,
    val hotspotScreenPending: Boolean = false,
    /** The preferred private hotspot band; null for the fastest the device supports. */
    val hotspotBand: HotspotBand? = null,
    /** Bands the preference can be set to, fastest first; empty where it can't be requested or the hotspot used. */
    val hotspotBandOptions: List<HotspotBand> = emptyList(),
    /** 5 GHz is there, but only 36+ lets apps request it: shown disabled. False where the hotspot can't be used. */
    val hotspotBandNeedsNewerAndroid: Boolean = false,
    /** Minutes without downloads before sharing stops; 0 is off. */
    val idleStopMinutes: Int = DEFAULT_IDLE_STOP_MINUTES,
    /** The timeout that ended the last share, for [PageType.IDLE_STOPPED]. */
    val idleStoppedMinutes: Int = 0,
    val compatibleBandWarning: CompatibleBandWarning? = null,
    /** Whether the warned-about restart is the switch to the faster bands rather than to 2.4 GHz. */
    val hotspotRestartFaster: Boolean = false,
)
