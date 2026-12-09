package dev.uint.qrserv

import android.content.ActivityNotFoundException
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Color.TRANSPARENT
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.DragEvent
import android.view.KeyEvent
import android.view.KeyboardShortcutGroup
import android.view.KeyboardShortcutInfo
import android.view.Menu
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalConfiguration
import androidx.core.content.IntentCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.withResumed
import dev.uint.qrserv.data.HotspotDialog
import dev.uint.qrserv.data.LocalNetworkDialog
import dev.uint.qrserv.data.Preferences
import dev.uint.qrserv.data.ThemeMode
import dev.uint.qrserv.data.readPersistedThemeMode
import dev.uint.qrserv.server.ServingNotice
import dev.uint.qrserv.server.ServingState
import dev.uint.qrserv.ui.QRServApp
import dev.uint.qrserv.ui.components.FileDropTarget
import dev.uint.qrserv.ui.components.copyToClipboard
import dev.uint.qrserv.ui.theme.QRServTheme
import dev.uint.qrserv.ui.theme.isSystemActuallyInDarkTheme
import dev.uint.qrserv.ui.theme.resolveIsDark
import dev.uint.qrserv.util.ACTION_TILE
import dev.uint.qrserv.util.AppShortcut
import dev.uint.qrserv.util.SHORTCUT_LAUNCHER
import dev.uint.qrserv.util.directAccessSettingsIntents
import dev.uint.qrserv.util.isLocalNetworkGranted
import dev.uint.qrserv.util.isNearbyWifiGranted
import dev.uint.qrserv.util.isMediaStoreAuthority
import dev.uint.qrserv.util.publishAppShortcuts
import dev.uint.qrserv.viewmodel.QRServViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private val viewModel: QRServViewModel by viewModels()

    private var systemInDarkTheme by mutableStateOf(isSystemActuallyInDarkTheme())

    // Android 12+ moves a root task started from the launcher icon to the background on back; anywhere
    // else, back would finish the activity and end the share, so it's done here instead. Compose
    // registers the other screens' back handlers later, so they still come first.
    private val moveToBackOnBack = object : OnBackPressedCallback(true) {
        override fun handleOnBackPressed() {
            moveTaskToBack(true)
        }
    }

    private var startedFromHomeScreen = false

    private val safPickerLauncher =
        registerForActivityResult(OpenableMultipleDocuments()) { uris ->
            viewModel.onFilesPicked(uris.filter(::isAcceptableShareUri))
        }

    private val legacyStoragePermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            viewModel.onDirectAccessPermissionResult(granted)
        }

    private val notificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            viewModel.onNotificationPermissionResult(granted)
        }

    // No rationale after a denial means it can only be granted in Settings now.
    private val nearbyPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            when {
                granted -> viewModel.hotspot.onNearbyPermissionResult(true)
                Build.VERSION.SDK_INT >= 33 &&
                    !shouldShowRequestPermissionRationale(android.Manifest.permission.NEARBY_WIFI_DEVICES) ->
                    viewModel.hotspot.showHotspotDialog(HotspotDialog.NEARBY_SETTINGS)
                else -> viewModel.hotspot.onNearbyPermissionResult(false)
            }
        }

    private val localNetworkPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            when {
                granted -> viewModel.onLocalNetworkPermissionResult(true)
                Build.VERSION.SDK_INT >= 37 &&
                    !shouldShowRequestPermissionRationale(android.Manifest.permission.ACCESS_LOCAL_NETWORK) ->
                    viewModel.showLocalNetworkDialog(LocalNetworkDialog.SETTINGS)
                else -> viewModel.onLocalNetworkPermissionResult(false)
            }
        }

    private val manageStorageSettingsLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            viewModel.onDirectAccessPermissionResult(viewModel.hasDirectAccessPermission())
        }

    // Runs before the window/theme is created, so the cold-start windowBackground (themes.xml's
    // light/dark split) matches the in-app theme preference instead of the system setting --
    // otherwise a Dark-mode user on a light system would see a light flash before Compose corrects it.
    override fun attachBaseContext(newBase: Context) {
        val themeMode = readPersistedThemeMode()
        val baseUiMode = newBase.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()
        val configOverride = Configuration()
        when (themeMode) {
            ThemeMode.DARK -> configOverride.uiMode = baseUiMode or Configuration.UI_MODE_NIGHT_YES
            ThemeMode.LIGHT -> configOverride.uiMode = baseUiMode or Configuration.UI_MODE_NIGHT_NO
            ThemeMode.SYSTEM -> Unit
        }
        super.attachBaseContext(newBase.createConfigurationContext(configOverride))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        if (savedInstanceState?.getBoolean(STATE_PICKER_FOR_HOTSPOT) == true) viewModel.pickerOpenedForHotspot = true
        // Restored on recreation, as the intent may have been replaced since. Read before the share
        // and shortcut handling below clear the action.
        startedFromHomeScreen = savedInstanceState?.getBoolean(STATE_STARTED_FROM_HOME_SCREEN)
            ?: (Build.VERSION.SDK_INT >= 31 && isHomeScreenLaunch())
        updateBackHandling()
        onBackPressedDispatcher.addCallback(this, moveToBackOnBack)

        val relaunched = savedInstanceState != null ||
            intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0
        if (relaunched || !handleShareIntent(intent)) {
            viewModel.purgeStaleCacheOnLaunch()
        }
        if (!relaunched) handleShortcutIntent(intent)

        setContent {
            val uiState by viewModel.uiState.collectAsStateWithLifecycle()
            // Not isSystemInDarkTheme() for the SYSTEM case -- that reads LocalConfiguration, which
            // attachBaseContext's override permanently forced one way if the stored preference was
            // DARK/LIGHT at launch. systemInDarkTheme follows the real device setting instead (see
            // onConfigurationChanged), so switching back to System mid-session takes effect immediately.
            val darkTheme = uiState.themeMode.resolveIsDark(systemInDarkTheme)
            // windowLightStatusBar/windowLightNavigationBar in themes.xml are static, resolved once
            // at window creation -- they never react to a mid-session theme switch, so this keeps them live.
            val configuration = LocalConfiguration.current
            QRServTheme(darkTheme = darkTheme) {
                val shownDarkTheme = MaterialTheme.colorScheme.background.luminance() < 0.5f
                DisposableEffect(shownDarkTheme, configuration) {
                    enableEdgeToEdge(
                        statusBarStyle = SystemBarStyle.auto(TRANSPARENT, TRANSPARENT) { shownDarkTheme },
                        navigationBarStyle = SystemBarStyle.auto(NAVIGATION_SCRIM_LIGHT, NAVIGATION_SCRIM_DARK) { shownDarkTheme },
                    )
                    onDispose {}
                }
                FileDropTarget(onDrop = ::handleDrop) {
                    QRServApp(
                        viewModel = viewModel,
                        onOpenSafPicker = ::openSafPicker,
                        onRequestDamPermission = ::requestDirectAccessPermission,
                        onRequestNotificationPermission = {
                            if (Build.VERSION.SDK_INT >= 33) {
                                notificationPermissionLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                            }
                        },
                        onRequestNearbyPermission = ::handleNearbyPermissionRequest,
                        onLaunchNearbyPrompt = ::launchNearbyPrompt,
                        onRequestLocalNetworkPermission = ::handleLocalNetworkPermissionRequest,
                        onLaunchLocalNetworkPrompt = ::launchLocalNetworkPrompt,
                        onOpenAppSettings = ::openAppSettings,
                    )
                }
            }
        }
    }

    // uiMode is in configChanges, so a system theme switch arrives here instead of recreating the
    // Activity. Compose can't observe Resources.getSystem(), and LocalConfiguration's uiMode stays
    // pinned by attachBaseContext's override, so this state is what makes the SYSTEM theme live.
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        systemInDarkTheme = isSystemActuallyInDarkTheme()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(STATE_STARTED_FROM_HOME_SCREEN, startedFromHomeScreen)
        outState.putBoolean(STATE_PICKER_FOR_HOTSPOT, viewModel.pickerOpenedForHotspot)
    }

    override fun onPause() {
        super.onPause()
        viewModel.onAppPaused()
    }

    override fun onResume() {
        super.onResume()
        viewModel.onAppResumed()
        updateBackHandling()
        // Picks up anything that changed the shortcuts while the app was away (policy, language).
        lifecycleScope.launch(Dispatchers.IO) { publishAppShortcuts(applicationContext) }
    }

    private fun handleNearbyPermissionRequest() {
        viewModel.hotspot.onNearbyPermissionRequestTaken()
        if (Build.VERSION.SDK_INT < 33) return
        val permission = android.Manifest.permission.NEARBY_WIFI_DEVICES
        when {
            isNearbyWifiGranted() -> viewModel.hotspot.onNearbyPermissionResult(true)
            // In the same group from Android 17, so the system grants it without asking.
            Build.VERSION.SDK_INT >= 37 && isLocalNetworkGranted() -> launchNearbyPrompt()
            // Permanently denied: the prompt returns at once and leads to the settings dialog.
            Preferences.wasAskedOnThisInstall(Preferences.PREF_NEARBY_ASKED) && !shouldShowRequestPermissionRationale(permission) ->
                launchNearbyPrompt()
            else -> viewModel.hotspot.showHotspotDialog(HotspotDialog.EXPLAIN_NEARBY)
        }
    }

    private fun launchNearbyPrompt() {
        if (Build.VERSION.SDK_INT < 33) return
        Preferences.markAskedOnThisInstall(Preferences.PREF_NEARBY_ASKED)
        nearbyPermissionLauncher.launch(android.Manifest.permission.NEARBY_WIFI_DEVICES)
    }

    private fun handleLocalNetworkPermissionRequest() {
        viewModel.onLocalNetworkPermissionRequestTaken()
        if (Build.VERSION.SDK_INT < 37 || isLocalNetworkGranted()) {
            viewModel.onLocalNetworkPermissionResult(true)
            return
        }
        val permission = android.Manifest.permission.ACCESS_LOCAL_NETWORK
        when {
            // In the same group, so the system grants it without asking.
            isNearbyWifiGranted() -> launchLocalNetworkPrompt()
            // Permanently denied: the prompt returns at once and leads to the settings dialog.
            Preferences.wasAskedOnThisInstall(Preferences.PREF_LOCAL_NETWORK_ASKED) &&
                !shouldShowRequestPermissionRationale(permission) ->
                launchLocalNetworkPrompt()
            else -> viewModel.showLocalNetworkDialog(LocalNetworkDialog.EXPLAIN)
        }
    }

    private fun launchLocalNetworkPrompt() {
        if (Build.VERSION.SDK_INT < 37) return
        Preferences.markAskedOnThisInstall(Preferences.PREF_LOCAL_NETWORK_ASKED)
        localNetworkPermissionLauncher.launch(android.Manifest.permission.ACCESS_LOCAL_NETWORK)
    }

    override fun onKeyShortcut(keyCode: Int, event: KeyEvent): Boolean {
        if (!event.hasModifiers(KeyEvent.META_CTRL_ON)) return super.onKeyShortcut(keyCode, event)
        when (keyCode) {
            KeyEvent.KEYCODE_O -> viewModel.onSelectFilesShortcut()
            KeyEvent.KEYCODE_C -> {
                val sharing = ServingState.notice.value as? ServingNotice.Sharing
                    ?: return super.onKeyShortcut(keyCode, event)
                copyToClipboard(this, sharing.url, label = "URL")
            }
            KeyEvent.KEYCODE_COMMA -> viewModel.onSettingsShortcut()
            else -> return super.onKeyShortcut(keyCode, event)
        }
        return true
    }

    override fun onProvideKeyboardShortcuts(data: MutableList<KeyboardShortcutGroup>, menu: Menu?, deviceId: Int) {
        super.onProvideKeyboardShortcuts(data, menu, deviceId)
        data += KeyboardShortcutGroup(
            getString(R.string.app_name),
            listOf(
                KeyboardShortcutInfo(getString(R.string.page_landing_label), KeyEvent.KEYCODE_O, KeyEvent.META_CTRL_ON),
                KeyboardShortcutInfo(
                    getString(R.string.page_imported_copy_link_label),
                    KeyEvent.KEYCODE_C,
                    KeyEvent.META_CTRL_ON,
                ),
                KeyboardShortcutInfo(getString(R.string.settings_title), KeyEvent.KEYCODE_COMMA, KeyEvent.META_CTRL_ON),
            ),
        )
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        // Once any other intent reaches the task (a share, even the app's own notification), Android's
        // own back finishes the activity and the share; the home screen's launcher intent doesn't.
        startedFromHomeScreen = startedFromHomeScreen && isHomeScreenLaunch()
        updateBackHandling()
        handleShareIntent(intent)
        handleShortcutIntent(intent)
    }

    // Rechecked on resume, as isTaskRoot can change while the activity lives.
    private fun updateBackHandling() {
        moveToBackOnBack.isEnabled = !(startedFromHomeScreen && isTaskRoot)
    }

    /**
     * Android's own test, on the current intent: exactly a launcher intent, sent by the home screen.
     * In onNewIntent, [getReferrer] is that intent's sender.
     */
    private fun isHomeScreenLaunch(): Boolean {
        val launcherIntent = intent.action == Intent.ACTION_MAIN &&
            intent.categories == setOf(Intent.CATEGORY_LAUNCHER) && intent.data == null && intent.type == null
        if (!launcherIntent) return false
        // Supplied by the launching app, so not to be trusted.
        val callerReferrer = readExtras(intent) {
            hasExtra(Intent.EXTRA_REFERRER) || hasExtra(Intent.EXTRA_REFERRER_NAME)
        } ?: true
        if (callerReferrer) return false
        val home = packageManager.resolveActivity(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME),
            PackageManager.MATCH_DEFAULT_ONLY,
        )?.activityInfo?.packageName
        return home != null && referrer?.host == home
    }

    private fun handleShortcutIntent(intent: Intent) {
        // Only the non-exported alias can carry these: MainActivity itself is open to other apps.
        if (intent.component?.className != SHORTCUT_LAUNCHER) return
        if (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return
        if (intent.action == ACTION_TILE) {
            intent.action = null
            lifecycleScope.launch { lifecycle.withResumed { viewModel.onTileClicked() } }
            return
        }
        val shortcut = AppShortcut.fromAction(intent.action) ?: return
        // Clear the action so a recreation within this process doesn't run it again.
        intent.action = null
        ShortcutManagerCompat.reportShortcutUsed(this, shortcut.id)
        // The hotspot only starts in the foreground.
        lifecycleScope.launch { lifecycle.withResumed { viewModel.onShortcut(shortcut) } }
    }

    // Some builds (TV, Automotive, some locked-down ones) have nothing that handles it.
    private fun openSafPicker() {
        try {
            safPickerLauncher.launch(arrayOf("*/*"))
        } catch (_: ActivityNotFoundException) {
            viewModel.onFilePickerMissing()
        }
    }

    // No public screen for "Wi-Fi control" alone. The app's own page can be missing too, as on some TVs.
    private fun openAppSettings(onMissing: () -> Unit) {
        val launched = launchFirst(
            listOf(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:$packageName".toUri()),
                Intent(Settings.ACTION_SETTINGS),
            ),
        ) { startActivity(it) }
        if (!launched) onMissing()
    }

    private fun requestDirectAccessPermission() {
        if (Build.VERSION.SDK_INT >= 30) {
            val launched = launchFirst(directAccessSettingsIntents()) { manageStorageSettingsLauncher.launch(it) }
            // Without either screen the permission can never be granted, so use the system picker.
            if (!launched) openSafPicker()
        } else {
            legacyStoragePermissionLauncher.launch(android.Manifest.permission.READ_EXTERNAL_STORAGE)
        }
    }

    private fun handleDrop(event: DragEvent): Boolean {
        val clip = event.clipData ?: return false
        val uris = (0 until clip.itemCount).mapNotNull { clip.getItemAt(it).uri }.filter(::isAcceptableShareUri)
        if (uris.isNotEmpty()) {
            val granted = requestDragAndDropPermissions(event) != null
            if (!granted && uris.any { isMediaStoreAuthority(it.authority) }) {
                viewModel.onShareRefused()
                return false
            }
            viewModel.onFilesDropped(uris)
            return true
        }
        val text = (0 until clip.itemCount).firstNotNullOfOrNull { index ->
            clip.getItemAt(index).text?.toString()?.takeIf { it.isNotBlank() }
        } ?: return false
        viewModel.onTextDropped(text)
        return true
    }

    private fun handleShareIntent(intent: Intent?): Boolean {
        if (intent == null) return false
        val uris: List<Uri> = readExtras(intent) {
            when (action) {
                Intent.ACTION_SEND -> listOfNotNull(IntentCompat.getParcelableExtra(this, Intent.EXTRA_STREAM, Uri::class.java))
                Intent.ACTION_SEND_MULTIPLE ->
                    IntentCompat.getParcelableArrayListExtra(this, Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
                else -> emptyList()
            }.filterIsInstance<Uri>().filter(::isAcceptableShareUri)
        } ?: return false

        val granted = urisCoveredByGrant(intent)
        if (uris.any { isMediaStoreAuthority(it.authority) && it !in granted }) {
            viewModel.onShareRefused()
            intent.action = null
            return false
        }

        if (uris.isNotEmpty()) {
            viewModel.onSharedFilesReceived(uris)
            // Clear the action so a recreation within this process doesn't re-import the same share.
            intent.action = null
            return true
        }

        // No file stream -- fall back to shared plain text (e.g. a URL shared from a browser).
        if (intent.action == Intent.ACTION_SEND) {
            val text = readExtras(intent) { getStringExtra(Intent.EXTRA_TEXT) }
            if (!text.isNullOrEmpty()) {
                viewModel.onSharedTextReceived(text)
                intent.action = null
                return true
            }
        }
        return false
    }
}

/** Keeps out files that can only be converted, such as Google Docs. */
private class OpenableMultipleDocuments : ActivityResultContracts.OpenMultipleDocuments() {
    override fun createIntent(context: Context, input: Array<String>): Intent =
        super.createIntent(context, input).addCategory(Intent.CATEGORY_OPENABLE)
}

private const val STATE_STARTED_FROM_HOME_SCREEN = "started_from_home_screen"
private const val STATE_PICKER_FOR_HOTSPOT = "picker_for_hotspot"

// androidx.activity's own scrims, which it keeps internal.
private val NAVIGATION_SCRIM_LIGHT = Color.argb(0xe6, 0xFF, 0xFF, 0xFF)
private val NAVIGATION_SCRIM_DARK = Color.argb(0x80, 0x1b, 0x1b, 0x1b)

/** Launches the first of [intents] that something handles; false when nothing does. */
private inline fun launchFirst(intents: List<Intent>, launch: (Intent) -> Unit): Boolean =
    intents.any { intent ->
        try {
            launch(intent)
            true
        } catch (_: ActivityNotFoundException) {
            false
        }
    }

/** Another app's extras, or null if they can't be unpacked (an unknown class, before Android 13). */
private inline fun <T> readExtras(intent: Intent, read: Intent.() -> T): T? =
    try {
        intent.read()
    } catch (_: RuntimeException) {
        null
    }

/**
 * Only content:// URIs. ContentResolver also opens file:// ones, and nothing on this side stops
 * another app pointing QRServ at a file only QRServ can read, which would then be served.
 */
private fun isAcceptableShareUri(uri: Uri): Boolean =
    uri.scheme.equals(ContentResolver.SCHEME_CONTENT, ignoreCase = true)

/** QRServ's own storage permission reaches MediaStore, so a shared media file needs the sender's grant too. */
private fun urisCoveredByGrant(intent: Intent): Set<Uri> {
    if (intent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION == 0) return emptySet()
    val clip = intent.clipData
    return buildSet {
        intent.data?.let(::add)
        if (clip != null) for (index in 0 until clip.itemCount) clip.getItemAt(index).uri?.let(::add)
    }
}
