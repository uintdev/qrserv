package dev.uint.qrserv.ui.screens

import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.PortableWifiOff
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItemColors
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.uint.qrserv.R
import dev.uint.qrserv.net.HotspotBand
import dev.uint.qrserv.net.HotspotInfo
import dev.uint.qrserv.net.WifiQr
import dev.uint.qrserv.net.labelRes
import dev.uint.qrserv.ui.components.AppSegmentedListItem
import dev.uint.qrserv.ui.components.BackNavigationIcon
import dev.uint.qrserv.ui.components.CopyFeedback
import dev.uint.qrserv.ui.components.CopyIcon
import dev.uint.qrserv.ui.components.DetailsCardMaxWidth
import dev.uint.qrserv.ui.components.InfoRow
import dev.uint.qrserv.ui.components.KeepScreenOn
import dev.uint.qrserv.ui.components.MiddleEllipsisText
import dev.uint.qrserv.ui.components.PageLoadingIndicator
import dev.uint.qrserv.ui.components.QrCodeImage
import dev.uint.qrserv.ui.components.QrDetailsLayout
import dev.uint.qrserv.ui.components.copyToClipboard
import dev.uint.qrserv.ui.components.qrCardShape
import dev.uint.qrserv.ui.components.rememberAppHaptics
import dev.uint.qrserv.ui.components.rememberCopyFeedback
import dev.uint.qrserv.ui.components.rememberIsWideScreen
import dev.uint.qrserv.ui.components.rememberMaxQrSize
import dev.uint.qrserv.ui.theme.reducedBottomInsetContentWindowInsets
import dev.uint.qrserv.ui.theme.subtleContainerColor
import dev.uint.qrserv.ui.theme.transparentTopAppBarColors
import dev.uint.qrserv.viewmodel.QRServViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HotspotScreen(
    viewModel: QRServViewModel,
    modifier: Modifier = Modifier,
    onBack: () -> Unit,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    // So its warning doesn't come back next time, however the screen was left.
    DisposableEffect(Unit) {
        onDispose { viewModel.hotspot.onCompatibleBandWarningDismissed() }
    }
    // Once the hotspot ends, QRServApp closes this screen, so its last details stay up while it animates out.
    val lastInfo = remember { arrayOf(uiState.hotspot) }
    uiState.hotspot?.let { lastInfo[0] = it }
    val closing = uiState.hotspot == null && !uiState.hotspotStarting
    val info = if (closing) lastInfo[0] ?: return else uiState.hotspot

    KeepScreenOn()

    if (info != null && !closing) uiState.compatibleBandWarning?.let { warning ->
        CompatibleBandWarningDialog(
            warning = warning,
            // Before 36 the band can't be requested, so the restart comes back on the same one.
            sameBand = Build.VERSION.SDK_INT < 36,
            faster = uiState.hotspotRestartFaster,
            // A dual-band hotspot still carries 2.4 GHz.
            fasterDropsTwoGhz = info.fasterBand == HotspotBand.FIVE_GHZ,
            onDismiss = viewModel.hotspot::onCompatibleBandWarningDismissed,
            onRestart = viewModel.hotspot::onCompatibleBandWarningConfirmed,
        )
    }

    val isWideScreen = rememberIsWideScreen()
    var passwordVisible by rememberSaveable { mutableStateOf(false) }

    Scaffold(
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = reducedBottomInsetContentWindowInsets(),
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.hotspot_screen_title)) },
                navigationIcon = { BackNavigationIcon(onClick = onBack) },
                expandedHeight = if (isWideScreen) 40.dp else 48.dp,
                colors = transparentTopAppBarColors(),
                modifier = Modifier.padding(top = 4.dp),
            )
        },
    ) { padding ->
        if (info == null) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(padding).fillMaxSize()) {
                PageLoadingIndicator()
            }
            return@Scaffold
        }
        Column(modifier = Modifier.padding(padding)) {
            val bandLink = when {
                info.band != HotspotBand.TWO_GHZ ->
                    BandLink(stringResource(R.string.hotspot_compatible_link), viewModel.hotspot::onUseCompatibleBandClicked)
                info.fasterBand != null ->
                    BandLink(stringResource(R.string.hotspot_faster_link), viewModel.hotspot::onUseFasterBandClicked)
                else -> null
            }
            QrDetailsLayout(
                isWideScreen = isWideScreen,
                wideEndClearance = 16.dp,
                bottomClearance = 0.dp,
                // The link's touch target already pads it below.
                gap = when {
                    isWideScreen -> 36.dp
                    bandLink != null -> 8.dp
                    else -> 24.dp
                },
                qr = { size -> JoinQrCode(info, size) },
                caption = { JoinCaption(info, bandLink) },
                maxQrSize = rememberMaxQrSize(),
                details = {
                    HotspotDetailsList(
                        info = info,
                        compact = false,
                        passwordVisible = passwordVisible,
                        onTogglePassword = { passwordVisible = !passwordVisible },
                        onStop = viewModel::onStopHotspotClicked,
                    )
                },
                compactDetails = {
                    HotspotDetailsList(
                        info = info,
                        compact = true,
                        passwordVisible = passwordVisible,
                        onTogglePassword = { passwordVisible = !passwordVisible },
                        onStop = viewModel::onStopHotspotClicked,
                    )
                },
            )
        }
    }
}

@Composable
private fun JoinQrCode(info: HotspotInfo, size: Dp) {
    Card(
        shape = qrCardShape(size),
        colors = CardDefaults.cardColors(containerColor = Color.Transparent),
    ) {
        QrCodeImage(data = WifiQr.payload(info.ssid, info.passphrase, info.security), size = size)
    }
}

@Composable
private fun JoinCaption(info: HotspotInfo, bandLink: BandLink?) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            stringResource(R.string.hotspot_scan_hint),
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
        )
        val sessionPrefix = sessionSsidPrefix(info.ssid)
        if (sessionPrefix != null) {
            Text(
                stringResource(R.string.hotspot_forget_older_hint, sessionPrefix),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
        if (bandLink != null) {
            TextButton(onClick = bandLink.onClick, shapes = ButtonDefaults.shapes()) {
                Text(bandLink.label, textAlign = TextAlign.Center)
            }
        }
    }
}

// 5 GHz-only hotspots are invisible to 2.4 GHz-only clients, and a dual-band one may drop its idle
// 2.4 GHz half without telling apps.
private class BandLink(val label: String, val onClick: () -> Unit)

// A client that still has a previous session's network saved may fail to join a new one under a
// different name (seen on iOS). When the name stays the same, rescanning just updates the password.
private fun sessionSsidPrefix(ssid: String): String? {
    val prefix = ssid.substringBeforeLast('_', "")
    val suffix = ssid.substringAfterLast('_')
    return prefix.takeIf { it.isNotEmpty() && suffix.isNotEmpty() && suffix.all(Char::isDigit) }
}

@Composable
private fun HotspotDetailsList(
    info: HotspotInfo,
    compact: Boolean,
    passwordVisible: Boolean,
    onTogglePassword: () -> Unit,
    onStop: () -> Unit,
) {
    val context = LocalContext.current
    val haptics = rememberAppHaptics()
    val networkCopyFeedback = rememberCopyFeedback()
    val passwordCopyFeedback = rememberCopyFeedback()
    val colors: @Composable () -> ListItemColors = { ListItemDefaults.segmentedColors(containerColor = subtleContainerColor()) }
    val hasPassword = info.security != dev.uint.qrserv.net.HotspotSecurity.OPEN
    val securityName = info.securityName ?: stringResource(R.string.hotspot_security_open)
    val bandName = info.band?.let { stringResource(it.labelRes) }
    val count = 1 + (if (hasPassword) 1 else 0) + (if (compact) 0 else 1)
    var index = 0
    Column(modifier = Modifier.widthIn(max = DetailsCardMaxWidth)) {
        Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
            val copyNetwork = {
                copyToClipboard(context, info.ssid, sensitive = false)
                networkCopyFeedback.copied()
            }
            AppSegmentedListItem(
                onClick = copyNetwork,
                shapes = ListItemDefaults.segmentedShapes(index++, count),
                colors = colors,
                leadingContent = { Icon(Icons.Filled.Wifi, contentDescription = null) },
                overlineContent = { Text(stringResource(R.string.hotspot_network)) },
                supportingContent = if (compact) {
                    { Text(listOfNotNull(securityName, bandName).joinToString(" · ")) }
                } else {
                    null
                },
                trailingContent = { CopyButton(stringResource(R.string.hotspot_copy_network), networkCopyFeedback, copyNetwork) },
            ) {
                MiddleEllipsisText(text = info.ssid, textAlign = TextAlign.Start, wrapLines = 2, keepExtension = false)
            }
            if (hasPassword) {
                AppSegmentedListItem(
                    onClick = onTogglePassword,
                    shapes = ListItemDefaults.segmentedShapes(index++, count),
                    colors = colors,
                    leadingContent = { Icon(Icons.Filled.Key, contentDescription = null) },
                    overlineContent = { Text(stringResource(R.string.hotspot_password)) },
                    trailingContent = {
                        Row {
                            IconButton(onClick = onTogglePassword, shapes = IconButtonDefaults.shapes()) {
                                Icon(
                                    if (passwordVisible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                    contentDescription = stringResource(
                                        if (passwordVisible) R.string.hotspot_password_hide else R.string.hotspot_password_show,
                                    ),
                                )
                            }
                            CopyButton(stringResource(R.string.hotspot_copy_password), passwordCopyFeedback) {
                                copyToClipboard(context, info.passphrase, sensitive = true)
                                passwordCopyFeedback.copied()
                            }
                        }
                    },
                ) {
                    val shown = if (passwordVisible) WifiQr.groupForDisplay(info.passphrase) else "•".repeat(info.passphrase.length)
                    Text(
                        text = shown,
                        fontFamily = FontFamily.Monospace,
                        maxLines = if (passwordVisible) 2 else 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.semantics {
                            contentDescription = if (passwordVisible) info.passphrase.toList().joinToString(" ") else ""
                        },
                    )
                }
            }
            if (!compact) {
                AppSegmentedListItem(
                    onClick = null,
                    shapes = ListItemDefaults.segmentedShapes(index++, count),
                    colors = colors,
                    leadingContent = { Icon(Icons.Filled.Security, contentDescription = null) },
                ) {
                    Column {
                        InfoRow(stringResource(R.string.hotspot_security), securityName)
                        if (bandName != null) InfoRow(stringResource(R.string.hotspot_band), bandName)
                    }
                }
            }
        }
        Spacer(Modifier.size(if (compact) 8.dp else 16.dp))
        OutlinedButton(
            onClick = {
                haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                onStop()
            },
            shapes = ButtonDefaults.shapes(),
            modifier = Modifier.fillMaxWidth(),
            contentPadding = ButtonDefaults.contentPaddingFor(ButtonDefaults.MinHeight, hasStartIcon = true),
        ) {
            Icon(Icons.Filled.PortableWifiOff, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.hotspot_stop), textAlign = TextAlign.Center)
        }
    }
}

@Composable
private fun CopyButton(description: String, feedback: CopyFeedback, onClick: () -> Unit) {
    IconButton(onClick = onClick, shapes = IconButtonDefaults.shapes()) {
        CopyIcon(feedback, contentDescription = description)
    }
}
