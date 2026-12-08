package dev.uint.qrserv.util

import android.content.res.Resources
import dev.uint.qrserv.R
import dev.uint.qrserv.server.ServingState.Downloads

fun downloadStatus(resources: Resources, downloads: Downloads): String? {
    val active = downloads.active.takeIf { it > 0 }?.let {
        resources.getQuantityString(R.plurals.notification_downloads_active, it, it)
    }
    val waiting = downloads.waiting.takeIf { it > 0 }?.let {
        val plural = if (active != null) R.plurals.notification_downloads_also_waiting else R.plurals.notification_downloads_waiting
        resources.getQuantityString(plural, it, it)
    }
    return when {
        active != null && waiting != null -> resources.getString(R.string.page_imported_size_downloads, active, waiting)
        else -> active ?: waiting
    }
}
