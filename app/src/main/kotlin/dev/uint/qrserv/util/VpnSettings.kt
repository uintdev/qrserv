package dev.uint.qrserv.util

import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.widget.Toast
import dev.uint.qrserv.R

fun openVpnSettings(context: Context) {
    runCatching { context.startActivity(Intent(Settings.ACTION_VPN_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)) }
        .onFailure { Toast.makeText(context, R.string.info_no_settings, Toast.LENGTH_SHORT).show() }
}
