package dev.uint.qrserv.ui.screens

import android.os.Build
import android.os.Vibrator
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemColors
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MediumFlexibleTopAppBar
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.uint.qrserv.BuildConfig
import dev.uint.qrserv.R
import dev.uint.qrserv.data.AppUiState
import dev.uint.qrserv.data.IdleStopOptions
import dev.uint.qrserv.data.QuickShareEntry
import dev.uint.qrserv.data.QuickShareMethod
import dev.uint.qrserv.data.ThemeMode
import dev.uint.qrserv.data.ZipCompression
import dev.uint.qrserv.net.HotspotBand
import dev.uint.qrserv.net.labelRes
import dev.uint.qrserv.net.messageRes
import dev.uint.qrserv.ui.components.AppSegmentedListItem
import dev.uint.qrserv.ui.components.BackNavigationIcon
import dev.uint.qrserv.ui.components.SmallWavyProgressIndicator
import dev.uint.qrserv.ui.components.openLink
import dev.uint.qrserv.ui.components.rememberAppHaptics
import dev.uint.qrserv.ui.icons.AppIcons
import dev.uint.qrserv.ui.theme.ReducedDialogScrim
import dev.uint.qrserv.ui.theme.recessedGroupColor
import dev.uint.qrserv.ui.theme.reducedBottomInsetContentWindowInsets
import dev.uint.qrserv.ui.theme.subtleContainerColor
import dev.uint.qrserv.ui.theme.transparentTopAppBarColors
import dev.uint.qrserv.util.ManifestUtils
import dev.uint.qrserv.util.RELEASES_URL
import dev.uint.qrserv.util.UpdateCheckFailure
import dev.uint.qrserv.util.UpdateCheckResult
import dev.uint.qrserv.util.UpdateCheckState
import dev.uint.qrserv.util.openAppLanguageSettings
import dev.uint.qrserv.util.requestAddShareTile
import dev.uint.qrserv.viewmodel.QRServViewModel
import kotlin.time.Duration.Companion.milliseconds

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SettingsScreen(
    viewModel: QRServViewModel,
    modifier: Modifier = Modifier,
    onBack: () -> Unit,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    var showPortDialog by remember { mutableStateOf(false) }
    var showThemeDialog by remember { mutableStateOf(false) }
    var showBandDialog by remember { mutableStateOf(false) }
    var showIdleDialog by remember { mutableStateOf(false) }
    var showZipDialog by remember { mutableStateOf(false) }
    var methodDialogEntry by remember { mutableStateOf<QuickShareEntry?>(null) }
    var showRestoreConfirm by remember { mutableStateOf(false) }
    val updateCheck by viewModel.updateCheck.collectAsStateWithLifecycle()
    val context = LocalContext.current
    // The GitHub version only, told apart from the Play version the same way About does.
    val canCheckForUpdates = remember { ManifestUtils.hasManageExternalStorageInManifest(context) }
    val canVibrate = remember { context.getSystemService(Vibrator::class.java)?.hasVibrator() == true }
    val haptics = rememberAppHaptics()

    fun toggle(wasOn: Boolean, action: () -> Unit) {
        action()
        haptics.performHapticFeedback(if (wasOn) HapticFeedbackType.ToggleOff else HapticFeedbackType.ToggleOn)
    }

    DisposableEffect(viewModel) {
        onDispose { viewModel.cancelUpdateCheck() }
    }

    // Empty where the band can't be chosen (before 36, or no 5 GHz) or the hotspot can't be used.
    val bandOptions = uiState.hotspotBandOptions
    val bandSelectable = bandOptions.isNotEmpty()
    // The hotspot can become unusable while the dialog is open, e.g. a device policy set on return to the app.
    LaunchedEffect(bandSelectable) {
        if (!bandSelectable) showBandDialog = false
    }

    val groupItemColors: @Composable () -> ListItemColors = {
        ListItemDefaults.segmentedColors(
            containerColor = subtleContainerColor(),
            disabledContainerColor = subtleContainerColor(),
        )
    }
    val busyItemColors: @Composable () -> ListItemColors = {
        groupItemColors().let {
            it.copy(
                disabledContentColor = it.contentColor,
                disabledSupportingContentColor = it.supportingContentColor,
                disabledTrailingContentColor = it.trailingContentColor,
            )
        }
    }

    val tallWindow = LocalWindowInfo.current.containerDpSize.height >= TallWindowMinHeight
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val barColors = TopAppBarDefaults.topAppBarColors(
        containerColor = Color.Transparent,
        scrolledContainerColor = Color.Transparent,
    )
    Scaffold(
        modifier = if (tallWindow) modifier.nestedScroll(scrollBehavior.nestedScrollConnection) else modifier,
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = reducedBottomInsetContentWindowInsets(),
        topBar = {
            if (tallWindow) {
                MediumFlexibleTopAppBar(
                    title = { Text(stringResource(R.string.settings_title)) },
                    navigationIcon = { BackNavigationIcon(onClick = onBack) },
                    colors = barColors,
                    scrollBehavior = scrollBehavior,
                    modifier = Modifier.padding(top = 4.dp),
                )
            } else {
                TopAppBar(
                    title = { Text(stringResource(R.string.settings_title)) },
                    navigationIcon = { BackNavigationIcon(onClick = onBack) },
                    colors = transparentTopAppBarColors(),
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .padding(start = 16.dp, end = 16.dp, bottom = 8.dp)
                .clip(RoundedCornerShape(20.dp))
                .verticalScroll(rememberScrollState()),
        ) {
            SectionHeader(stringResource(R.string.settings_subheading_server))
            SettingsGroup {
                AppSegmentedListItem(
                    onClick = { showPortDialog = true },
                    supportingContent = { Text(stringResource(R.string.settings_server_port_list_subtitle)) },
                    shapes = ListItemDefaults.segmentedShapes(0, 3),
                    colors = groupItemColors,
                ) { Text(stringResource(R.string.settings_server_port_list_title)) }
                AppSegmentedListItem(
                    onClick = { toggle(uiState.allInterfacesEnabled, viewModel::toggleAllInterfaces) },
                    modifier = Modifier.switchRow(uiState.allInterfacesEnabled),
                    supportingContent = { Text(stringResource(R.string.settings_server_allinterfaces_list_subtitle)) },
                    trailingContent = {
                        SettingsSwitch(
                            checked = uiState.allInterfacesEnabled,
                        )
                    },
                    shapes = ListItemDefaults.segmentedShapes(1, 3),
                    colors = groupItemColors,
                ) { Text(stringResource(R.string.settings_server_allinterfaces_list_title)) }
                AppSegmentedListItem(
                    onClick = { showIdleDialog = true },
                    supportingContent = {
                        Text(
                            if (uiState.idleStopMinutes <= 0) {
                                stringResource(R.string.settings_server_idle_off)
                            } else {
                                pluralStringResource(R.plurals.settings_server_idle_subtitle, uiState.idleStopMinutes, uiState.idleStopMinutes)
                            },
                        )
                    },
                    shapes = ListItemDefaults.segmentedShapes(2, 3),
                    colors = groupItemColors,
                ) { Text(stringResource(R.string.settings_server_idle_list_title)) }
            }

            // Still shown, disabled, on Android 13 to 15 where 5 GHz exists, since an update would unlock it.
            if (bandSelectable || uiState.hotspotBandNeedsNewerAndroid) {
                SectionHeader(stringResource(R.string.hotspot_screen_title))
                SettingsGroup {
                    AppSegmentedListItem(
                        onClick = { showBandDialog = true },
                        enabled = bandSelectable,
                        supportingContent = {
                            Text(
                                if (bandSelectable) {
                                    stringResource((uiState.hotspotBand ?: bandOptions.first()).labelRes)
                                } else {
                                    stringResource(R.string.settings_hotspot_band_needsandroid)
                                },
                            )
                        },
                        shapes = ListItemDefaults.segmentedShapes(0, 1),
                        colors = groupItemColors,
                    ) { Text(stringResource(R.string.settings_hotspot_band_list_title)) }
                }
            }

            SectionHeader(stringResource(R.string.settings_subheading_client))
            SettingsGroup {
                val damUnavailableRes = when {
                    uiState.damBuildIneligible -> R.string.settings_client_dam_ineligiblebuild
                    uiState.damDeviceUnsupported -> R.string.settings_client_dam_unsupported
                    else -> null
                }
                AppSegmentedListItem(
                    onClick = { toggle(uiState.damEnabled, viewModel::toggleDam) },
                    modifier = Modifier.switchRow(uiState.damEnabled),
                    enabled = damUnavailableRes == null,
                    supportingContent = {
                        Text(
                            if (damUnavailableRes != null) {
                                stringResource(
                                    R.string.settings_client_dam_subtitle_combined,
                                    stringResource(R.string.settings_client_dam_list_subtitle),
                                    stringResource(damUnavailableRes),
                                )
                            } else {
                                stringResource(R.string.settings_client_dam_list_subtitle)
                            },
                        )
                    },
                    trailingContent = {
                        SettingsSwitch(
                            checked = uiState.damEnabled,
                            enabled = damUnavailableRes == null,
                        )
                    },
                    shapes = ListItemDefaults.segmentedShapes(0, 3),
                    colors = groupItemColors,
                ) { Text(stringResource(R.string.settings_client_dam_list_title)) }
                AppSegmentedListItem(
                    onClick = { toggle(uiState.fiuEnabled, viewModel::toggleFiu) },
                    modifier = Modifier.switchRow(uiState.fiuEnabled),
                    supportingContent = { Text(stringResource(R.string.settings_client_fiu_list_subtitle)) },
                    trailingContent = {
                        SettingsSwitch(
                            checked = uiState.fiuEnabled,
                        )
                    },
                    shapes = ListItemDefaults.segmentedShapes(1, 3),
                    colors = groupItemColors,
                ) { Text(stringResource(R.string.settings_client_fiu_list_title)) }
                AppSegmentedListItem(
                    onClick = { showZipDialog = true },
                    supportingContent = {
                        Text(stringResource(zipCompressionLabelRes(uiState.zipCompression)))
                    },
                    shapes = ListItemDefaults.segmentedShapes(2, 3),
                    colors = groupItemColors,
                ) { Text(stringResource(R.string.settings_client_zip_list_title)) }
            }

            SectionHeader(stringResource(R.string.settings_subheading_quick))
            SettingsGroup {
                val canAddTile = Build.VERSION.SDK_INT >= 33
                val firstMethodIndex = if (canAddTile) 1 else 0
                val quickCount = firstMethodIndex + QuickShareEntry.entries.size
                if (canAddTile) {
                    AppSegmentedListItem(
                        onClick = { requestAddShareTile(context) },
                        supportingContent = { Text(stringResource(R.string.settings_tile_add_list_subtitle)) },
                        shapes = ListItemDefaults.segmentedShapes(0, quickCount),
                        colors = groupItemColors,
                    ) { Text(stringResource(R.string.settings_tile_add_list_title)) }
                }
                val hotspotUnavailable = uiState.hotspotAvailability.unavailable
                QuickShareEntry.entries.forEachIndexed { index, entry ->
                    AppSegmentedListItem(
                        onClick = { methodDialogEntry = entry },
                        enabled = hotspotUnavailable == null,
                        supportingContent = {
                            Text(stringResource(hotspotUnavailable?.messageRes ?: quickShareMethodLabelRes(uiState.quickShareMethod(entry))))
                        },
                        shapes = ListItemDefaults.segmentedShapes(firstMethodIndex + index, quickCount),
                        colors = groupItemColors,
                    ) { Text(stringResource(entry.titleRes)) }
                }
            }

            SectionHeader(stringResource(R.string.settings_subheading_general))
            SettingsGroup {
                val showLanguage = Build.VERSION.SDK_INT >= 33
                val hapticsIndex = if (showLanguage) 2 else 1
                val updateIndex = hapticsIndex + if (canVibrate) 1 else 0
                val generalCount = updateIndex + if (canCheckForUpdates) 2 else 1
                AppSegmentedListItem(
                    onClick = { showThemeDialog = true },
                    supportingContent = { Text(themeModeLabel(uiState.themeMode)) },
                    shapes = ListItemDefaults.segmentedShapes(0, generalCount),
                    colors = groupItemColors,
                ) { Text(stringResource(R.string.settings_general_theme_list_title)) }
                if (showLanguage) {
                    AppSegmentedListItem(
                        onClick = { openAppLanguageSettings(context) },
                        supportingContent = { Text(uiState.appLanguage ?: stringResource(R.string.settings_general_theme_option_system)) },
                        shapes = ListItemDefaults.segmentedShapes(1, generalCount),
                        colors = groupItemColors,
                    ) { Text(stringResource(R.string.settings_general_language_list_title)) }
                }
                if (canVibrate) {
                    AppSegmentedListItem(
                        onClick = { toggle(uiState.hapticsEnabled, viewModel::toggleHaptics) },
                        modifier = Modifier.switchRow(uiState.hapticsEnabled),
                        supportingContent = { Text(stringResource(R.string.settings_general_haptics_list_subtitle)) },
                        trailingContent = {
                            SettingsSwitch(
                                checked = uiState.hapticsEnabled,
                            )
                        },
                        shapes = ListItemDefaults.segmentedShapes(hapticsIndex, generalCount),
                        colors = groupItemColors,
                    ) { Text(stringResource(R.string.settings_general_haptics_list_title)) }
                }
                if (canCheckForUpdates) {
                    val checking = updateCheck == UpdateCheckState.Checking
                    AppSegmentedListItem(
                        onClick = { viewModel.checkForUpdates() },
                        enabled = !checking,
                        supportingContent = { Text(stringResource(R.string.settings_update_version, BuildConfig.VERSION_NAME)) },
                        // Always there, so the spinner showing up doesn't shift the text; the result is a dialog.
                        trailingContent = {
                            Box(modifier = Modifier.size(24.dp), contentAlignment = Alignment.Center) {
                                if (checking) SmallWavyProgressIndicator(20.dp)
                            }
                        },
                        shapes = ListItemDefaults.segmentedShapes(updateIndex, generalCount),
                        colors = busyItemColors,
                    ) { Text(stringResource(R.string.settings_update_check_title)) }
                }
                AppSegmentedListItem(
                    onClick = { showRestoreConfirm = true },
                    shapes = ListItemDefaults.segmentedShapes(generalCount - 1, generalCount),
                    colors = groupItemColors,
                ) { Text(stringResource(R.string.settings_general_defaults_list_title)) }
            }
        }
    }

    if (showPortDialog) {
        PortDialog(
            currentPort = uiState.savedPort,
            serverRunning = uiState.serverRunning,
            onDismiss = { showPortDialog = false },
            onSave = { port -> viewModel.trySavePort(port) { showPortDialog = false } },
        )
    }

    if (showThemeDialog) {
        ChoiceDialog(
            title = stringResource(R.string.settings_general_theme_list_title),
            options = ThemeMode.entries,
            current = uiState.themeMode,
            label = { themeModeLabel(it) },
            onDismiss = { showThemeDialog = false },
            onSelect = { mode -> viewModel.setThemeMode(mode, after = DialogExitDuration) },
        )
    }

    if (showBandDialog && bandSelectable) {
        ChoiceDialog(
            title = stringResource(R.string.settings_hotspot_band_list_title),
            options = bandOptions,
            current = uiState.hotspotBand ?: bandOptions.firstOrNull(),
            label = { stringResource(it.labelRes) },
            description = { stringResource(bandDescriptionRes(it)) },
            onDismiss = { showBandDialog = false },
            onSelect = { band -> viewModel.hotspot.setHotspotBand(band) },
        )
    }

    if (showZipDialog) {
        ChoiceDialog(
            title = stringResource(R.string.settings_client_zip_list_title),
            options = ZipCompression.entries,
            current = uiState.zipCompression,
            label = { stringResource(zipCompressionLabelRes(it)) },
            note = stringResource(R.string.settings_client_zip_note),
            onDismiss = { showZipDialog = false },
            onSelect = { compression -> viewModel.setZipCompression(compression) },
        )
    }

    methodDialogEntry?.let { entry ->
        ChoiceDialog(
            title = stringResource(entry.titleRes),
            options = QuickShareMethod.entries,
            current = uiState.quickShareMethod(entry),
            label = { stringResource(quickShareMethodLabelRes(it)) },
            onDismiss = { methodDialogEntry = null },
            onSelect = { method -> viewModel.setQuickShareMethod(entry, method) },
            note = stringResource(entry.noteRes),
        )
    }

    if (showIdleDialog) {
        ChoiceDialog(
            title = stringResource(R.string.settings_server_idle_list_title),
            options = IdleStopOptions,
            current = uiState.idleStopMinutes,
            label = { minutes ->
                if (minutes <= 0) {
                    stringResource(R.string.settings_server_idle_off)
                } else {
                    pluralStringResource(R.plurals.settings_server_idle_option, minutes, minutes)
                }
            },
            onDismiss = { showIdleDialog = false },
            onSelect = { minutes -> viewModel.setIdleStopMinutes(minutes) },
        )
    }

    (updateCheck as? UpdateCheckState.Done)?.let { done ->
        UpdateResultDialog(
            result = done.result,
            onOpenLink = { url ->
                openLink(context, url)
                viewModel.cancelUpdateCheck()
            },
            onDismiss = viewModel::cancelUpdateCheck,
        )
    }

    if (showRestoreConfirm) {
        AlertDialog(
            onDismissRequest = { showRestoreConfirm = false },
            containerColor = subtleContainerColor(),
            title = {
                ReducedDialogScrim()
                Text(stringResource(R.string.settings_general_defaults_list_title))
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                        viewModel.restoreDefaults(themeAfter = DialogExitDuration)
                        showRestoreConfirm = false
                    },
                    shapes = ButtonDefaults.shapes(),
                ) { Text(stringResource(android.R.string.ok)) }
            },
            dismissButton = {
                TextButton(onClick = { showRestoreConfirm = false }, shapes = ButtonDefaults.shapes()) { Text(stringResource(android.R.string.cancel)) }
            },
        )
    }
}

@Composable
private fun UpdateResultDialog(result: UpdateCheckResult, onOpenLink: (String) -> Unit, onDismiss: () -> Unit) {
    val message = when (result) {
        is UpdateCheckResult.UpdateAvailable -> stringResource(R.string.settings_update_available, result.version)
        UpdateCheckResult.UpToDate -> stringResource(R.string.settings_update_latest)
        is UpdateCheckResult.NewerThanLatest -> stringResource(R.string.settings_update_newer, result.latestVersion)
        is UpdateCheckResult.Failed -> stringResource(R.string.settings_update_failed)
    }
    // On a line of its own, under the message.
    val reason = (result as? UpdateCheckResult.Failed)?.let { failureReason(it.reason) }
    val link = when (result) {
        is UpdateCheckResult.UpdateAvailable -> R.string.settings_update_view_release to result.releaseUrl
        is UpdateCheckResult.Failed -> R.string.settings_update_open_releases to RELEASES_URL
        else -> null
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = subtleContainerColor(),
        title = {
            ReducedDialogScrim()
            Text(stringResource(R.string.settings_update_dialog_title))
        },
        text = {
            Column {
                Text(message)
                reason?.let { Text(it) }
            }
        },
        confirmButton = {
            if (link != null) {
                TextButton(onClick = { onOpenLink(link.second) }, shapes = ButtonDefaults.shapes()) { Text(stringResource(link.first)) }
            } else {
                TextButton(onClick = onDismiss, shapes = ButtonDefaults.shapes()) { Text(stringResource(android.R.string.ok)) }
            }
        },
        dismissButton = link?.let {
            { TextButton(onClick = onDismiss, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.about_close)) } }
        },
    )
}

// The HTTP status goes in as text so it keeps its usual digits in every locale, e.g. not ۴۰۳ in Persian.
@Composable
private fun failureReason(failure: UpdateCheckFailure): String? = when (failure) {
    is UpdateCheckFailure.HttpError -> stringResource(R.string.settings_update_failed_http, failure.status.toString())
    UpdateCheckFailure.InvalidResponse -> stringResource(R.string.settings_update_failed_invalid)
    UpdateCheckFailure.TimedOut -> stringResource(R.string.settings_update_failed_timeout)
    UpdateCheckFailure.CertificateInvalid -> stringResource(R.string.settings_update_failed_certificate)
    UpdateCheckFailure.NoConnection -> stringResource(R.string.settings_update_failed_noconnection)
    UpdateCheckFailure.Other -> null
}

private val DialogExitDuration = 250.milliseconds

@Composable
private fun SectionHeader(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 20.dp, bottom = 4.dp).semantics { heading() },
    )
}

@Composable
private fun SettingsGroup(content: @Composable ColumnScope.() -> Unit) {
    Column(
        verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
        modifier = Modifier.fillMaxWidth(),
        content = content,
    )
}

@Composable
private fun PortDialog(
    currentPort: Int,
    serverRunning: Boolean,
    onDismiss: () -> Unit,
    onSave: (Int?) -> Unit,
) {
    var textFieldValue by remember {
        val initial = if (currentPort > 0) currentPort.toString() else ""
        mutableStateOf(TextFieldValue(text = initial, selection = TextRange(0, initial.length)))
    }
    val text = textFieldValue.text
    val portMin = 1024
    val portMax = 65535

    val parsedValue: Int? = text.toIntOrNull()
    val valid = text.isEmpty() || (parsedValue != null && parsedValue in portMin..portMax)
    fun save() = onSave(if (text.isEmpty()) null else parsedValue)

    val focusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current
    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
        keyboardController?.show()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = subtleContainerColor(),
        title = {
            ReducedDialogScrim()
            Text(stringResource(R.string.settings_server_port_list_title))
        },
        text = {
            Column {
                Text(
                    stringResource(
                        R.string.settings_server_port_dialog_description,
                        portMin.toString(),
                        portMax.toString(),
                    ),
                    style = MaterialTheme.typography.bodySmall,
                )
                if (serverRunning) {
                    Text(
                        stringResource(R.string.settings_server_port_dialog_serveractive),
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
                OutlinedTextField(
                    value = textFieldValue,
                    onValueChange = { newValue ->
                        val filtered = newValue.text.filter { c -> c.isDigit() }
                        textFieldValue = newValue.copy(
                            text = filtered,
                            selection = TextRange(
                                newValue.selection.start.coerceIn(0, filtered.length),
                                newValue.selection.end.coerceIn(0, filtered.length),
                            ),
                        )
                    },
                    label = { Text(stringResource(R.string.settings_server_port_list_title)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { if (valid) save() }),
                    isError = !valid,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp)
                        .focusRequester(focusRequester),
                )
            }
        },
        confirmButton = {
            Button(
                enabled = valid,
                shapes = ButtonDefaults.shapes(),
                onClick = ::save,
            ) { Text(stringResource(R.string.settings_server_port_dialog_submit)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, shapes = ButtonDefaults.shapes()) { Text(stringResource(android.R.string.cancel)) }
        },
    )
}

@Composable
private fun themeModeLabel(mode: ThemeMode): String = when (mode) {
    ThemeMode.SYSTEM -> stringResource(R.string.settings_general_theme_option_system)
    ThemeMode.DARK -> stringResource(R.string.settings_general_theme_option_dark)
    ThemeMode.LIGHT -> stringResource(R.string.settings_general_theme_option_light)
}

private fun bandDescriptionRes(band: HotspotBand): Int = when (band) {
    HotspotBand.DUAL -> R.string.settings_hotspot_band_dual_description
    HotspotBand.FIVE_GHZ -> R.string.settings_hotspot_band_5ghz_description
    HotspotBand.TWO_GHZ -> R.string.settings_hotspot_band_2ghz_description
    // Never offered; see HotspotBand.SIX_GHZ.
    HotspotBand.SIX_GHZ -> R.string.settings_hotspot_band_5ghz_description
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun <T> ChoiceDialog(
    title: String,
    options: List<T>,
    current: T?,
    label: @Composable (T) -> String,
    onDismiss: () -> Unit,
    onSelect: (T) -> Unit,
    description: (@Composable (T) -> String)? = null,
    note: String? = null,
) {
    val haptics = rememberAppHaptics()
    BasicAlertDialog(onDismissRequest = onDismiss) {
        ReducedDialogScrim()
        Surface(
            shape = AlertDialogDefaults.shape,
            color = subtleContainerColor(),
            tonalElevation = AlertDialogDefaults.TonalElevation,
        ) {
            Column(modifier = Modifier.padding(24.dp).selectableGroup()) {
                Text(title, style = MaterialTheme.typography.headlineSmallEmphasized)
                if (note != null) {
                    Spacer(Modifier.height(8.dp))
                    Text(note, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(Modifier.height(16.dp))
                val optionColors: @Composable () -> ListItemColors = {
                    ListItemDefaults.segmentedColors(containerColor = recessedGroupColor())
                }
                Column(
                    verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
                    modifier = Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                ) {
                    options.forEachIndexed { index, option ->
                        val selected = option == current
                        AppSegmentedListItem(
                            selected = selected,
                            onClick = {
                                if (!selected) {
                                    haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                                    onSelect(option)
                                    onDismiss()
                                }
                            },
                            shapes = ListItemDefaults.segmentedShapes(index, options.size),
                            colors = optionColors,
                            leadingContent = { RadioButton(selected = selected, onClick = null) },
                            supportingContent = description?.let { describe -> { Text(describe(option)) } },
                        ) { Text(label(option)) }
                    }
                }
            }
        }
    }
}

@StringRes
private fun quickShareMethodLabelRes(method: QuickShareMethod): Int = when (method) {
    QuickShareMethod.NETWORK -> R.string.settings_quick_method_network
    QuickShareMethod.HOTSPOT -> R.string.hotspot_screen_title
}

private fun AppUiState.quickShareMethod(entry: QuickShareEntry): QuickShareMethod =
    quickShareMethods[entry] ?: QuickShareMethod.NETWORK

private val QuickShareEntry.titleRes: Int
    get() = when (this) {
        QuickShareEntry.TILE -> R.string.settings_tile_action_list_title
        QuickShareEntry.DROP -> R.string.settings_drop_action_list_title
        QuickShareEntry.KEYBOARD -> R.string.settings_keyboard_action_list_title
    }

private val QuickShareEntry.noteRes: Int
    get() = when (this) {
        QuickShareEntry.TILE -> R.string.settings_tile_action_note
        QuickShareEntry.DROP -> R.string.settings_drop_action_note
        QuickShareEntry.KEYBOARD -> R.string.settings_keyboard_action_note
    }

private fun zipCompressionLabelRes(compression: ZipCompression): Int = when (compression) {
    ZipCompression.NONE -> R.string.settings_client_zip_none
    ZipCompression.FAST -> R.string.settings_client_zip_fast
    ZipCompression.NORMAL -> R.string.settings_client_zip_normal
}

private val TallWindowMinHeight = 480.dp

/** The row is the switch, so TalkBack reads its title with the state in one stop. */
private fun Modifier.switchRow(checked: Boolean) = semantics {
    toggleableState = ToggleableState(checked)
    role = Role.Switch
}

@Composable
private fun SettingsSwitch(checked: Boolean, enabled: Boolean = true) {
    Switch(
        checked = checked,
        onCheckedChange = null,
        enabled = enabled,
        thumbContent = if (checked) {
            { Icon(AppIcons.Check, contentDescription = null, modifier = Modifier.size(SwitchDefaults.IconSize)) }
        } else {
            null
        },
    )
}
