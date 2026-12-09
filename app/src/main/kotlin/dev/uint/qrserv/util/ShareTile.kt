package dev.uint.qrserv.util

import android.app.PendingIntent
import android.app.StatusBarManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.widget.Toast
import androidx.annotation.RequiresApi
import androidx.core.service.quicksettings.PendingIntentActivityWrapper
import androidx.core.service.quicksettings.TileServiceCompat
import dev.uint.qrserv.R
import dev.uint.qrserv.data.QuickShareEntry
import dev.uint.qrserv.data.QuickShareMethod
import dev.uint.qrserv.data.readPersistedQuickShareMethod
import dev.uint.qrserv.net.hotspotUnavailableNow
import dev.uint.qrserv.server.ServingNotice
import dev.uint.qrserv.server.ServingState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/** Sent through [SHORTCUT_LAUNCHER] by the Quick Settings tile; see QRServViewModel.onTileClicked. */
const val ACTION_TILE = "dev.uint.qrserv.action.TILE"

class ShareTileService : TileService() {
    private var listening: CoroutineScope? = null

    override fun onStartListening() {
        super.onStartListening()
        listening?.cancel()
        listening = MainScope().also { scope -> scope.launch { ServingState.notice.collect(::show) } }
    }

    override fun onStopListening() {
        listening?.cancel()
        listening = null
        super.onStopListening()
    }

    override fun onClick() {
        super.onClick()
        openApp()
    }

    private fun openApp() {
        val intent = Intent(ACTION_TILE).setClassName(this, SHORTCUT_LAUNCHER).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        TileServiceCompat.startActivityAndCollapse(
            this,
            PendingIntentActivityWrapper(this, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT, false),
        )
    }

    private fun show(notice: ServingNotice?) {
        val tile = qsTile ?: return
        tile.state = if (notice == null) Tile.STATE_INACTIVE else Tile.STATE_ACTIVE
        tile.label = getString(R.string.app_name)
        if (Build.VERSION.SDK_INT >= 29) {
            val subtitle = when (notice) {
                null -> getString(
                    if (quickShareMethod(QuickShareEntry.TILE) == QuickShareMethod.HOTSPOT) R.string.hotspot_share_button else R.string.shortcut_share_file_long,
                )
                is ServingNotice.Preparing -> getString(R.string.notification_preparing_title)
                ServingNotice.StartingHotspot -> getString(R.string.notification_starting_hotspot)
                is ServingNotice.Sharing ->
                    if (isLocked && isSecure) getString(R.string.notification_public_title) else notice.fileName
            }
            tile.subtitle = subtitle
            if (Build.VERSION.SDK_INT >= 30) tile.stateDescription = subtitle
        }
        tile.updateTile()
    }
}

/** The chosen [QuickShareMethod], or the network where the private hotspot can't be used now. */
fun Context.quickShareMethod(entry: QuickShareEntry): QuickShareMethod =
    readPersistedQuickShareMethod(entry).takeIf { hotspotUnavailableNow() == null } ?: QuickShareMethod.NETWORK

/** Asks the system to add the tile, saying so if it's already there. Android 13 and later. */
@RequiresApi(33)
fun requestAddShareTile(context: Context) {
    val statusBar = context.getSystemService(StatusBarManager::class.java) ?: return
    statusBar.requestAddTileService(
        ComponentName(context, ShareTileService::class.java),
        context.getString(R.string.app_name),
        Icon.createWithResource(context, R.drawable.ic_notification),
        context.mainExecutor,
    ) { result ->
        if (result == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED) {
            Toast.makeText(context, R.string.info_tile_already_added, Toast.LENGTH_SHORT).show()
        }
    }
}
