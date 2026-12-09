package dev.uint.qrserv.server

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.graphics.Bitmap
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.annotation.StringRes
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import dev.uint.qrserv.MainActivity
import dev.uint.qrserv.R
import dev.uint.qrserv.ui.components.copyToClipboard
import dev.uint.qrserv.util.canPostNotifications
import dev.uint.qrserv.util.downloadStatus
import dev.uint.qrserv.util.fileCountLabel
import dev.uint.qrserv.util.notifyIfAllowed
import dev.uint.qrserv.util.paddedQrBitmap
import dev.uint.qrserv.util.percentFormat
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

class ServingService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var observing = false
    private var lastStartId = 0
    private var stopJob: Job? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var qr: Pair<String, Bitmap>? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        lastStartId = startId
        // Not started via startForegroundService(), so no startForeground() here -- it could be refused from the background.
        if (intent?.action == ACTION_STOP) {
            if (!ServingState.requestStop()) stopCleanly()
            return START_NOT_STICKY
        }
        if (intent?.action == ACTION_CANCEL_IMPORT) {
            ServingState.requestCancelImport()
            return START_NOT_STICKY
        }
        if (intent?.action == ACTION_COPY_LINK) {
            (ServingState.notice.value as? ServingNotice.Sharing)?.let { copyToClipboard(this, it.url, label = "URL") }
            if (!observing) stopSelf(startId)
            return START_NOT_STICKY
        }

        // Must come first: a startForegroundService() that doesn't reach startForeground() in time crashes.
        promote(ServingState.notice.value, downloadsFor(ServingState.notice.value, ServingState.downloadsByPath.value))
        if (!observing) {
            observing = true
            observe()
        } else if (ServingState.notice.value == null) {
            stopCleanly()
        }
        return START_NOT_STICKY
    }

    private fun observe() {
        scope.launch {
            ServingState.notice.collect { notice -> if (notice == null) stopCleanly() }
        }
        scope.launch {
            combine(ServingState.notice, ServingState.downloadsByPath) { notice, downloads ->
                notice to downloadsFor(notice, downloads)
            }
                .distinctUntilChanged()
                .conflate()
                .collect { (notice, downloads) ->
                    // Posting after stopCleanly() would leave the notification behind.
                    if (notice == null || ServingState.notice.value == null) return@collect
                    post(notice, downloads)
                    // Android drops updates past about 5 a second, which could lose the last one.
                    delay(NOTIFICATION_UPDATE_INTERVAL)
                }
        }
        scope.launch {
            combine(
                ServingState.activeTransfers.map { it > 0 },
                ServingState.notice.map { (it as? ServingNotice.Preparing)?.cancelable == true },
            ) { downloading, importing -> downloading to importing }
                .distinctUntilChanged()
                .collectLatest { (downloading, importing) -> keepAwakeWhile(downloading, importing) }
        }
    }

    // A sleeping device stalls an import from a slow source.
    private suspend fun keepAwakeWhile(downloading: Boolean, importing: Boolean) {
        holdWakeLock(downloading || importing)
        while (downloading || importing) {
            delay(WAKE_LOCK_RENEW)
            holdWakeLock(true)
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        ServingState.notice.value?.let { post(it, downloadsFor(it, ServingState.downloadsByPath.value)) }
    }

    private fun downloadsFor(notice: ServingNotice?, downloads: Map<String, ServingState.Downloads>): ServingState.Downloads =
        (notice as? ServingNotice.Sharing)?.let { downloads[it.filePath] } ?: NoDownloads

    private fun post(notice: ServingNotice, downloads: ServingState.Downloads) {
        notifyIfAllowed(NOTIFICATION_ID) { buildNotification(notice, downloads) }
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        if (!ServingState.requestStop()) stopCleanly()
    }

    override fun onDestroy() {
        scope.cancel()
        holdWakeLock(false)
        super.onDestroy()
    }

    private fun promote(notice: ServingNotice?, downloads: ServingState.Downloads) {
        val type = if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE else 0
        ServiceCompat.startForeground(this, NOTIFICATION_ID, buildNotification(notice, downloads), type)
    }

    private fun stopCleanly() {
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        val startId = lastStartId
        stopJob?.cancel()
        // Still started, so the process isn't cached and killed while the shared file is being deleted.
        stopJob = scope.launch {
            withTimeoutOrNull(PURGE_WAIT) { ServingState.purges.first { it == 0 } }
            // stopSelf(startId): a start queued after this one keeps the service alive.
            stopSelf(startId)
        }
    }

    private fun holdWakeLock(held: Boolean) {
        if (held) {
            val lock = wakeLock ?: (getSystemService(POWER_SERVICE) as PowerManager)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "qrserv:transfer")
                .also {
                    it.setReferenceCounted(false)
                    wakeLock = it
                }
            lock.acquire(WAKE_LOCK_TIMEOUT.inWholeMilliseconds)
        } else {
            wakeLock?.takeIf { it.isHeld }?.release()
        }
    }

    private fun qrFor(url: String): Bitmap =
        qr?.takeIf { it.first == url }?.second ?: paddedQrBitmap(url, QR_SIZE_PX, widthRatio = 2).also { qr = url to it }

    private fun buildNotification(notice: ServingNotice?, downloads: ServingState.Downloads): Notification {
        val channelId = ensureChannel(this)
        val openApp = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val publicVersion = NotificationCompat.Builder(this, channelId)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(getString(R.string.notification_public_title))
            .build()

        val builder = NotificationCompat.Builder(this, channelId)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentIntent(openApp)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setShowWhen(false)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(publicVersion)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)

        val stop = PendingIntent.getService(
            this,
            1,
            Intent(this, ServingService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val cancelImport = PendingIntent.getService(
            this,
            2,
            Intent(this, ServingService::class.java).setAction(ACTION_CANCEL_IMPORT),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val copyLink = PendingIntent.getService(
            this,
            3,
            Intent(this, ServingService::class.java).setAction(ACTION_COPY_LINK),
            PendingIntent.FLAG_IMMUTABLE,
        )
        when (notice) {
            is ServingNotice.Sharing -> {
                builder
                    .setContentTitle(getString(R.string.notification_sharing_title, notice.fileName))
                    .setContentText(
                        notice.hotspotSsid?.let { getString(R.string.notification_hotspot_detail, it) }
                            ?: notice.address,
                    )
                    .setStyle(
                        NotificationCompat.BigPictureStyle().bigPicture(qrFor(notice.url)).also {
                            if (Build.VERSION.SDK_INT >= 31) it.setContentDescription(getString(R.string.notification_qr_description))
                        },
                    )
                    .addAction(0, getString(R.string.notification_action_stop), stop)
                    .addAction(0, getString(R.string.page_imported_copy_link_label), copyLink)
                downloadStatus(resources, downloads)?.let(builder::setSubText)
            }

            ServingNotice.StartingHotspot -> {
                builder.setContentTitle(getString(R.string.notification_starting_hotspot))
            }

            else -> {
                builder.setContentTitle(getString(R.string.notification_preparing_title))
                val preparing = notice as? ServingNotice.Preparing
                val percent = preparing?.percent
                if (percent != null || preparing?.cancelable == true) {
                    val style = NotificationCompat.ProgressStyle()
                    if (percent != null) style.setProgress(percent) else style.setProgressIndeterminate(true)
                    builder.setStyle(style).setRequestPromotedOngoing(true)
                    if (percent != null) {
                        val locale = resources.configuration.locales[0]
                        val label = preparing.currentFile?.let { fileCountLabel(it, preparing.totalFiles, locale) }
                            ?: percentFormat(locale)(percent)
                        builder.setContentText(label).setShortCriticalText(label)
                    }
                }
                if (preparing?.cancelable == true) {
                    builder.addAction(0, getString(android.R.string.cancel), cancelImport)
                }
            }
        }
        return builder.build()
    }

    companion object {
        private const val CHANNEL_ID = "sharing_active"
        private const val LOW_CHANNEL_ID = "sharing"
        private const val IDLE_STOPPED_CHANNEL_ID = "sharing_stopped"
        private const val NOTIFICATION_ID = 1
        private const val IDLE_STOPPED_NOTIFICATION_ID = 2
        private const val PROBLEM_NOTIFICATION_ID = 3
        private const val ACTION_STOP = "dev.uint.qrserv.action.STOP_SHARING"
        private const val ACTION_CANCEL_IMPORT = "dev.uint.qrserv.action.CANCEL_IMPORT"
        private const val ACTION_COPY_LINK = "dev.uint.qrserv.action.COPY_LINK"
        private const val QR_SIZE_PX = 400

        // Safety net against a lost release.
        private val WAKE_LOCK_TIMEOUT = 1.hours
        private val PURGE_WAIT = 30.seconds
        private val WAKE_LOCK_RENEW = WAKE_LOCK_TIMEOUT / 2

        private val NOTIFICATION_UPDATE_INTERVAL = 250.milliseconds

        private var sharingChannelId: String? = null
        private var lowChannelPendingDelete = false

        /** A customized "sharing" channel from before 5.0.0 is kept, settings and all. */
        private fun ensureChannel(context: Context): String {
            val manager = NotificationManagerCompat.from(context)
            val id = sharingChannelId ?: run {
                val low = manager.getNotificationChannelCompat(LOW_CHANNEL_ID)
                lowChannelPendingDelete = low?.importance == NotificationManagerCompat.IMPORTANCE_LOW
                if (low != null && !lowChannelPendingDelete) LOW_CHANNEL_ID else CHANNEL_ID
            }.also { sharingChannelId = it }
            if (id == LOW_CHANNEL_ID) {
                manager.createNotificationChannel(
                    NotificationChannelCompat.Builder(LOW_CHANNEL_ID, NotificationManagerCompat.IMPORTANCE_LOW)
                        .setName(context.getString(R.string.notification_channel_name))
                        .setShowBadge(false)
                        .build(),
                )
                return id
            }
            manager.createNotificationChannel(
                NotificationChannelCompat.Builder(CHANNEL_ID, NotificationManagerCompat.IMPORTANCE_DEFAULT)
                    .setName(context.getString(R.string.notification_channel_name))
                    .setSound(null, null)
                    .setVibrationEnabled(false)
                    .setShowBadge(false)
                    .build(),
            )
            if (lowChannelPendingDelete) {
                manager.deleteNotificationChannel(LOW_CHANNEL_ID)
                lowChannelPendingDelete = false
            }
            return id
        }

        private fun ensureStoppedChannel(context: Context) {
            NotificationManagerCompat.from(context).createNotificationChannel(
                NotificationChannelCompat.Builder(IDLE_STOPPED_CHANNEL_ID, NotificationManagerCompat.IMPORTANCE_HIGH)
                    .setName(context.getString(R.string.notification_channel_idle_name))
                    .setSound(null, null)
                    .setVibrationEnabled(false)
                    .setShowBadge(false)
                    .build(),
            )
        }

        /** Posts a dismissable "sharing stopped" notice; false if notifications aren't allowed. */
        fun notifyIdleStopped(context: Context, minutes: Int): Boolean {
            val manager = NotificationManagerCompat.from(context)
            if (!manager.areNotificationsEnabled() || !context.canPostNotifications()) return false
            // Its own channel, so it can pop up without the ongoing notification doing the same, and can be
            // turned down on its own.
            ensureStoppedChannel(context)
            val openApp = PendingIntent.getActivity(
                context,
                0,
                Intent(context, MainActivity::class.java),
                PendingIntent.FLAG_IMMUTABLE,
            )
            return context.notifyIfAllowed(IDLE_STOPPED_NOTIFICATION_ID) {
                NotificationCompat.Builder(context, IDLE_STOPPED_CHANNEL_ID)
                    .setSmallIcon(R.drawable.ic_notification)
                    .setContentTitle(context.getString(R.string.page_info_idlestopped_label))
                    .setContentText(context.resources.getQuantityString(R.plurals.page_info_idlestopped_msg, minutes, minutes))
                    .setContentIntent(openApp)
                    .setAutoCancel(true)
                    .setCategory(NotificationCompat.CATEGORY_STATUS)
                    .build()
            }
        }

        /** For a failed import or share with the app out of view. */
        fun notifyProblem(context: Context, @StringRes title: Int, @StringRes text: Int? = null) {
            ensureStoppedChannel(context)
            val openApp = PendingIntent.getActivity(
                context,
                0,
                Intent(context, MainActivity::class.java),
                PendingIntent.FLAG_IMMUTABLE,
            )
            context.notifyIfAllowed(PROBLEM_NOTIFICATION_ID) {
                NotificationCompat.Builder(context, IDLE_STOPPED_CHANNEL_ID)
                    .setSmallIcon(R.drawable.ic_notification)
                    .setContentTitle(context.getString(title))
                    .setContentText(text?.let(context::getString))
                    .setContentIntent(openApp)
                    .setAutoCancel(true)
                    .setCategory(NotificationCompat.CATEGORY_STATUS)
                    .build()
            }
        }

        fun start(context: Context) {
            // A new share makes the last one's notices stale.
            NotificationManagerCompat.from(context).cancel(IDLE_STOPPED_NOTIFICATION_ID)
            NotificationManagerCompat.from(context).cancel(PROBLEM_NOTIFICATION_ID)
            try {
                ContextCompat.startForegroundService(context, Intent(context, ServingService::class.java))
            } catch (_: IllegalStateException) {
                // Refused on Android 12+ once the app has left the foreground; sharing just won't survive backgrounding.
            }
        }
    }
}

private val NoDownloads = ServingState.Downloads(active = 0, waiting = 0)
