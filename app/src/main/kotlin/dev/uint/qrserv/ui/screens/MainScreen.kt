package dev.uint.qrserv.ui.screens

import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.HourglassEmpty
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lan
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.PortableWifiOff
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SignalWifiOff
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.TimerOff
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.WifiLock
import androidx.compose.material.icons.filled.WifiTethering
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.ListItemColors
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SelectableDropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.VerticalFloatingToolbar
import androidx.compose.material3.rememberTooltipState
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.collapse
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.expand
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.uint.qrserv.BuildConfig
import dev.uint.qrserv.R
import dev.uint.qrserv.data.AddressGroup
import dev.uint.qrserv.data.AppUiState
import dev.uint.qrserv.data.ImportProgress
import dev.uint.qrserv.data.PageType
import dev.uint.qrserv.net.HotspotFailure
import dev.uint.qrserv.server.ServingState.Downloads
import dev.uint.qrserv.server.shareUrl
import dev.uint.qrserv.ui.components.AppSegmentedListItem
import dev.uint.qrserv.ui.components.CopyIcon
import dev.uint.qrserv.ui.components.DetailsCardMaxWidth
import dev.uint.qrserv.ui.components.HotspotButton
import dev.uint.qrserv.ui.components.HotspotOption
import dev.uint.qrserv.ui.components.KeepScreenOn
import dev.uint.qrserv.ui.components.MenuCheckIcon
import dev.uint.qrserv.ui.components.MenuGroup
import dev.uint.qrserv.ui.components.MiddleEllipsisText
import dev.uint.qrserv.ui.components.QrCodeImage
import dev.uint.qrserv.ui.components.QrDetailsLayout
import dev.uint.qrserv.ui.components.SmallWavyProgressIndicator
import dev.uint.qrserv.ui.components.StatusCard
import dev.uint.qrserv.ui.components.StatusIcon
import dev.uint.qrserv.ui.components.TonalIconButton
import dev.uint.qrserv.ui.components.WrapHint
import dev.uint.qrserv.ui.components.copyToClipboard
import dev.uint.qrserv.ui.components.hotspotNote
import dev.uint.qrserv.ui.components.qrCardShape
import dev.uint.qrserv.ui.components.rememberAppHaptics
import dev.uint.qrserv.ui.components.rememberCopyFeedback
import dev.uint.qrserv.ui.components.rememberIsWideScreen
import dev.uint.qrserv.ui.components.rememberMaxQrSize
import dev.uint.qrserv.ui.components.selectableMenuItemColors
import dev.uint.qrserv.ui.components.shareText
import dev.uint.qrserv.ui.theme.reducedBottomInsetContentWindowInsets
import dev.uint.qrserv.ui.theme.subtleContainerColor
import dev.uint.qrserv.ui.theme.transparentTopAppBarColors
import dev.uint.qrserv.util.FileSizeFormatter
import dev.uint.qrserv.util.downloadStatus
import dev.uint.qrserv.util.fileCountLabel
import dev.uint.qrserv.util.iconForFileName
import dev.uint.qrserv.util.openVpnSettings
import dev.uint.qrserv.util.percentFormat
import dev.uint.qrserv.viewmodel.QRServViewModel
import dev.uint.qrserv.viewmodel.hotspotFailureMessageRes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(
    viewModel: QRServViewModel,
    modifier: Modifier = Modifier,
    onOpenSettings: () -> Unit,
    onOpenAbout: () -> Unit,
    onOpenHotspot: () -> Unit,
    onHotspotScreenDue: () -> Unit,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val debugBuildToastMessage = stringResource(R.string.debug_build_toast)
    // The import can finish before the bar's fill animation; progressBarPending and lastProgress
    // keep the card up until it reaches 100%.
    val progressAnim = remember { Animatable(0f) }
    var progressBarPending by remember { mutableStateOf(false) }
    var lastProgress by remember { mutableStateOf<ImportProgress?>(null) }
    var progressRun by remember { mutableIntStateOf(NoRun) }
    val operationShowedProgress = progressRun == uiState.loadingRun
    var cancelShownOnCard by remember { mutableStateOf(false) }
    val finishedProgress = remember { uiState.importProgress.takeIf { !uiState.actionButtonLoading } }
    LaunchedEffect(uiState.actionButtonLoading) {
        if (!uiState.actionButtonLoading && uiState.importProgress?.isFinal != true) progressBarPending = false
    }
    // Keyed on Unit, so a new value doesn't cancel the fill to 100% and strand progressBarPending.
    LaunchedEffect(Unit) {
        snapshotFlow { uiState.importProgress?.let { uiState.loadingRun to it } }
            .filterNotNull()
            .filter { (_, progress) -> progress !== finishedProgress }
            .collect { (run, progress) ->
                // Left over from an import that ended early.
                if (!progress.isFinal && !uiState.actionButtonLoading) return@collect
                if (progressRun != run) progressAnim.snapTo(0f)
                lastProgress = progress
                progressBarPending = true
                progressRun = run
                // A little longer than the 100 ms between updates, so steps run together.
                progressAnim.animateTo(progress.fraction, animationSpec = tween(durationMillis = 150, easing = LinearEasing))
                if (progress.isFinal || !uiState.actionButtonLoading) progressBarPending = false
            }
    }
    // Waits for the progress bar too: its fill to 100% outlives the loading state.
    LaunchedEffect(uiState.hotspotScreenPending, uiState.actionButtonLoading, progressBarPending) {
        if (uiState.hotspotScreenPending && !uiState.actionButtonLoading && !progressBarPending) {
            onHotspotScreenDue()
        }
    }
    val settledState = remember { arrayOf(uiState) }
    SideEffect { if (!uiState.hotspotScreenPending) settledState[0] = uiState }
    val shownState = if (uiState.hotspotScreenPending) settledState[0] else uiState

    // After a moment, so quick re-imports don't flash the card.
    var importTakingAWhile by remember { mutableStateOf(false) }
    LaunchedEffect(uiState.importCancelable) {
        importTakingAWhile = false
        if (uiState.importCancelable) {
            delay(1.seconds)
            importTakingAWhile = true
        }
    }
    // Held at 100% so the hotspot screen replaces the card without the imported screen flashing up.
    val progressCardShown = progressBarPending || (uiState.hotspotScreenPending && operationShowedProgress) ||
        // Shutting down cancels the import first; don't show the sharing screen on the way out.
        (cancelShownOnCard && shownState.serverPoweringDown) ||
        // Starting the hotspot shows on its own button instead, as the import FAB does.
        (shownState.actionButtonLoading && !shownState.hotspotStarting &&
            (shownState.pageType != PageType.IMPORTED || shownState.importProgress != null || importTakingAWhile))
    // Stays once shown, disabled, so the card doesn't resize as it finishes filling.
    LaunchedEffect(uiState.importCancelable, progressCardShown) {
        if (!progressCardShown) cancelShownOnCard = false else if (uiState.importCancelable) cancelShownOnCard = true
    }
    // Cleared as the card goes, so the next one doesn't open on this one's 100%.
    LaunchedEffect(progressCardShown) {
        if (!progressCardShown && !uiState.actionButtonLoading) progressRun = NoRun
    }

    var menuExpanded by remember { mutableStateOf(false) }
    val isWideScreen = rememberIsWideScreen()

    Scaffold(
        modifier = modifier,
        contentWindowInsets = reducedBottomInsetContentWindowInsets(),
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        stringResource(R.string.app_name),
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(start = 8.dp),
                    )
                },
                expandedHeight = if (isWideScreen) 40.dp else 48.dp,
                colors = transparentTopAppBarColors(),
                modifier = Modifier.padding(top = 4.dp),
                actions = {
                    if (BuildConfig.DEBUG) {
                        TonalIconButton(
                            onClick = {
                                Toast.makeText(context, debugBuildToastMessage, Toast.LENGTH_LONG).show()
                            },
                        ) {
                            Icon(Icons.Filled.BugReport, contentDescription = debugBuildToastMessage)
                        }
                        Spacer(Modifier.width(4.dp))
                    }
                    Box {
                        TonalIconButton(onClick = { menuExpanded = true }) {
                            Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.menu_more_options))
                        }
                        DropdownMenuPopup(
                            expanded = menuExpanded,
                            onDismissRequest = { menuExpanded = false },
                        ) {
                            MenuGroup(index = 0, count = 1) {
                                DropdownMenuItem(
                                    onClick = { menuExpanded = false; onOpenAbout() },
                                    text = { Text(stringResource(R.string.about_title)) },
                                    shape = MenuDefaults.itemShape(0, 2).shape,
                                    leadingIcon = { Icon(Icons.Filled.Info, contentDescription = null) },
                                )
                                DropdownMenuItem(
                                    onClick = { menuExpanded = false; onOpenSettings() },
                                    text = { Text(stringResource(R.string.settings_title)) },
                                    shape = MenuDefaults.itemShape(1, 2).shape,
                                    leadingIcon = { Icon(Icons.Filled.Settings, contentDescription = null) },
                                )
                            }
                        }
                    }
                    Spacer(Modifier.width(12.dp))
                },
            )
        },
    ) { padding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            val controlsBeside = isWideScreen && maxHeight < WideControlsColumnHeight
            val page = when {
                progressCardShown -> MainPage.Progress
                shownState.pageType == PageType.IMPORTED -> MainPage.Imported
                shownState.pageType == PageType.UNHANDLED_ERROR -> MainPage.UnhandledError
                else -> MainPage.Message(shownState.pageType)
            }
            val motionScheme = MaterialTheme.motionScheme
            AnimatedContent(
                targetState = PageSlot(page, shownState),
                contentKey = { it.page },
                contentAlignment = Alignment.Center,
                transitionSpec = {
                    (fadeIn(motionScheme.defaultEffectsSpec()) + scaleIn(motionScheme.defaultSpatialSpec(), initialScale = PageEnterScale))
                        .togetherWith(fadeOut(motionScheme.fastEffectsSpec()))
                        .using(null)
                },
                label = "mainPage",
                modifier = Modifier.fillMaxSize(),
            ) { slot ->
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    when (slot.page) {
                        MainPage.Progress -> {
                            val leaving = transition.targetState == EnterExitState.PostExit
                            val cancelHeld = remember { booleanArrayOf(false) }
                            if (!leaving) cancelHeld[0] = cancelShownOnCard || uiState.importCancelable
                            val preparingTitle = stringResource(R.string.notification_preparing_title)
                            Card(
                                shape = MaterialTheme.shapes.extraLarge,
                                colors = CardDefaults.cardColors(containerColor = subtleContainerColor()),
                                modifier = Modifier.semantics { paneTitle = preparingTitle },
                            ) {
                                Box(modifier = Modifier.padding(20.dp)) {
                                    val progressHeld = remember { arrayOfNulls<ImportProgress>(1) }
                                    if (!leaving) progressHeld[0] = lastProgress.takeIf { operationShowedProgress }
                                    val progress = progressHeld[0]
                                    val labelHeld = remember { arrayOf("") }
                                    // In 10% steps, so TalkBack doesn't read out every percent.
                                    val spokenHeld = remember { arrayOf("") }
                                    val locale = LocalConfiguration.current.locales[0]
                                    val percent = remember(locale) { percentFormat(locale) }
                                    if (progress != null) {
                                        val fileCount = progress.currentFile?.let { fileCountLabel(it, progress.totalFiles, locale) }
                                        labelHeld[0] = fileCount ?: percent((progressAnim.value * 100).toInt())
                                        spokenHeld[0] = fileCount ?: percent((progress.fraction * 10).toInt() * 10)
                                    }
                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        if (progress != null) {
                                            LinearWavyProgressIndicator(
                                                progress = { progressAnim.value },
                                                modifier = Modifier.width(140.dp),
                                            )
                                        } else {
                                            LinearWavyProgressIndicator(modifier = Modifier.width(140.dp))
                                        }
                                        val labelAlpha by animateFloatAsState(
                                            targetValue = if (progress != null) 1f else 0f,
                                            animationSpec = motionScheme.defaultEffectsSpec(),
                                            label = "importProgressLabel",
                                        )
                                        val spoken = spokenHeld[0]
                                        Text(
                                            labelHeld[0],
                                            style = MaterialTheme.typography.bodySmall,
                                            modifier = Modifier
                                                .padding(top = 8.dp)
                                                .graphicsLayer { alpha = labelAlpha }
                                                .clearAndSetSemantics {
                                                    if (spoken.isNotEmpty()) {
                                                        contentDescription = spoken
                                                        liveRegion = LiveRegionMode.Polite
                                                    }
                                                },
                                        )
                                    }
                                }
                                if (cancelHeld[0]) {
                                    TextButton(
                                        onClick = { viewModel.cancelImport() },
                                        shapes = ButtonDefaults.shapes(),
                                        enabled = uiState.importCancelable,
                                        modifier = Modifier.align(Alignment.CenterHorizontally).padding(bottom = 8.dp),
                                    ) {
                                        Text(stringResource(android.R.string.cancel))
                                    }
                                }
                            }
                        }
                        MainPage.Imported -> ImportedContent(slot.state, viewModel, isWideScreen, controlsBeside, onOpenHotspot)
                        MainPage.UnhandledError -> UnhandledErrorContent(slot.state, viewModel, isWideScreen)
                        is MainPage.Message -> MessageForPageType(slot.state, viewModel)
                    }
                }
            }
            FabRow(
                uiState = shownState,
                viewModel = viewModel,
                isWideScreen = isWideScreen,
                controlsBeside = controlsBeside,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

private sealed interface MainPage {
    data object Progress : MainPage
    data object Imported : MainPage
    data object UnhandledError : MainPage
    data class Message(val type: PageType) : MainPage
}

// The outgoing page keeps the state it was last shown with.
private data class PageSlot(val page: MainPage, val state: AppUiState)

private const val NoRun = -1

// From Material's fade through pattern.
private const val PageEnterScale = 0.92f

@Composable
private fun MessageForPageType(uiState: AppUiState, viewModel: QRServViewModel) {
    if (uiState.pageType == PageType.HOTSPOT_FAILED) {
        HotspotFailedContent(uiState, viewModel)
        return
    }
    if (uiState.pageType == PageType.IDLE_STOPPED) {
        StatusCard(
            icon = Icons.Filled.TimerOff,
            label = stringResource(R.string.page_info_idlestopped_label),
            message = pluralStringResource(R.plurals.page_info_idlestopped_msg, uiState.idleStoppedMinutes, uiState.idleStoppedMinutes),
            footer = { HotspotOption(uiState.hotspotAvailability, uiState.hotspotStarting, onClick = viewModel.hotspot::onHotspotClicked) },
        )
        return
    }
    val (icon, labelRes, msgRes) = when (uiState.pageType) {
        PageType.LANDING -> Triple(Icons.AutoMirrored.Filled.InsertDriveFile, R.string.page_landing_label, R.string.page_landing_msg)
        PageType.NO_CONNECTION -> Triple(Icons.Filled.SignalWifiOff, R.string.page_info_noconnection_label, R.string.page_info_noconnection_msg)
        PageType.INTERFACE_LOOKUP_ERROR -> Triple(Icons.Filled.Error, R.string.page_info_interfacelookuperror_label, R.string.page_info_interfacelookuperror_msg)
        PageType.FILE_REMOVED -> Triple(Icons.Filled.Block, R.string.page_info_fileremoved_label, R.string.page_info_fileremoved_msg)
        PageType.FILE_MODIFIED -> Triple(Icons.Filled.Edit, R.string.page_info_filemodified_label, R.string.page_info_filemodified_msg)
        PageType.FILE_INCOMPLETE -> Triple(Icons.Filled.Error, R.string.page_info_incomplete_label, R.string.page_info_incomplete_msg)
        PageType.INSUFFICIENT_STORAGE -> Triple(Icons.Filled.Storage, R.string.page_info_insufficientstorage_label, R.string.page_info_insufficientstorage_msg)
        PageType.PORT_IN_USE -> Triple(Icons.Filled.Error, R.string.page_info_portinuse_label, R.string.page_info_portinuse_msg)
        PageType.IMPORTED, PageType.UNHANDLED_ERROR ->
            Triple(Icons.Filled.Error, R.string.page_info_unhandlederror_label, R.string.page_info_unhandlederror_msg)
    }
    StatusCard(
        icon = icon,
        label = stringResource(labelRes),
        message = stringResource(msgRes),
        footer = { HotspotOption(
            uiState.hotspotAvailability,
            uiState.hotspotStarting,
            onClick = viewModel.hotspot::onHotspotClicked
        ) },
    )
}

@Composable
private fun HotspotFailedContent(uiState: AppUiState, viewModel: QRServViewModel) {
    val reason = uiState.hotspotFailure ?: HotspotFailure.GENERIC
    StatusCard(
        icon = Icons.Filled.PortableWifiOff,
        label = stringResource(R.string.hotspot_failed_label),
        message = stringResource(hotspotFailureMessageRes(reason)),
        footer = if (reason == HotspotFailure.TETHERING_DISALLOWED) {
            null
        } else {
            {
                HotspotButton(
                    icon = Icons.Filled.Refresh,
                    text = stringResource(R.string.hotspot_try_again),
                    enabled = uiState.hotspotAvailability.unavailable == null,
                    loading = uiState.hotspotStarting,
                    onClick = viewModel.hotspot::onHotspotClicked,
                )
            }
        },
    )
}

@Composable
private fun UnhandledErrorContent(uiState: AppUiState, viewModel: QRServViewModel, isWideScreen: Boolean) {
    val errorTitle = stringResource(R.string.page_info_unhandlederror_label)
    BoxWithConstraints(modifier = Modifier.semantics { paneTitle = errorTitle }) {
        val cardPadding = if (maxHeight < 360.dp) 20.dp else 32.dp

        if (isWideScreen) {
            // Measured rather than IntrinsicSize, which stack-overflows inside BoxWithConstraints.
            var leftHeightPx by remember { mutableIntStateOf(0) }
            val density = LocalDensity.current
            Card(
                modifier = Modifier.widthIn(max = 560.dp),
                shape = MaterialTheme.shapes.extraLarge,
                colors = CardDefaults.cardColors(containerColor = subtleContainerColor()),
            ) {
                Row(modifier = Modifier.padding(cardPadding), verticalAlignment = Alignment.CenterVertically) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.weight(1f).onSizeChanged { leftHeightPx = it.height },
                    ) {
                        UnhandledErrorHeader()
                        Spacer(Modifier.size(16.dp))
                        HotspotOption(
                            uiState.hotspotAvailability,
                            uiState.hotspotStarting,
                            onClick = viewModel.hotspot::onHotspotClicked
                        )
                    }
                    Spacer(Modifier.width(24.dp))
                    Column(modifier = Modifier.weight(1.2f)) {
                        val boxHeight = with(density) { leftHeightPx.toDp() } - UnhandledErrorHintAllowance
                        UnhandledErrorDetail(uiState.errorDetail, Modifier.height(boxHeight.coerceAtLeast(56.dp)))
                        Spacer(Modifier.size(8.dp))
                        UnhandledErrorHint()
                    }
                }
            }
        } else {
            // Scales with the height, so the hint below stays on screen in landscape.
            val detailMaxHeight = (maxHeight * 0.3f).coerceIn(56.dp, 160.dp)
            Card(
                modifier = Modifier.widthIn(max = 320.dp),
                shape = MaterialTheme.shapes.extraLarge,
                colors = CardDefaults.cardColors(containerColor = subtleContainerColor()),
            ) {
                Column(
                    modifier = Modifier.padding(cardPadding),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    UnhandledErrorHeader()
                    Spacer(Modifier.size(16.dp))
                    UnhandledErrorDetail(uiState.errorDetail, Modifier.heightIn(max = detailMaxHeight))
                    Spacer(Modifier.size(8.dp))
                    UnhandledErrorHint()
                    Spacer(Modifier.size(16.dp))
                    HotspotOption(
                        uiState.hotspotAvailability,
                        uiState.hotspotStarting,
                        onClick = viewModel.hotspot::onHotspotClicked
                    )
                }
            }
        }
    }
}

private val UnhandledErrorHintAllowance = 28.dp

@Composable
private fun UnhandledErrorHeader() {
    StatusIcon(Icons.Filled.Error, contentDescription = stringResource(R.string.page_info_unhandlederror_label))
    Spacer(Modifier.size(20.dp))
    Text(
        text = stringResource(R.string.page_info_unhandlederror_msg),
        style = MaterialTheme.typography.bodyMedium,
        textAlign = TextAlign.Center,
    )
}

private val ErrorDetailShape = RoundedCornerShape(12.dp)

@Composable
private fun UnhandledErrorDetail(detail: String, modifier: Modifier) {
    val context = LocalContext.current
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(ErrorDetailShape)
            .background(MaterialTheme.colorScheme.background)
            .combinedClickable(
                interactionSource = null,
                indication = ripple(focusRingShape = ErrorDetailShape),
                onClick = {},
                onLongClick = { shareText(context, detail) },
            )
            .padding(12.dp)
            .verticalScroll(rememberScrollState()),
    ) {
        Text(
            text = detail,
            style = MaterialTheme.typography.bodySmall,
            fontFamily = FontFamily.Monospace,
        )
    }
}

@Composable
private fun UnhandledErrorHint() {
    Text(
        text = stringResource(R.string.page_info_unhandlederror_hint),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** Keeps [ImportedContent]'s portrait layout clear of the floating toolbar along the bottom. */
private val FabClearance = 96.dp

/** Keeps the wide layout clear of the vertical floating toolbar along the trailing edge. */
private val WideFabClearance = 96.dp

private val WideBesideFabClearance = 172.dp

/** The vertical toolbar with the import button below it, and the margin under them. */
private val WideControlsColumnHeight = 268.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ImportedContent(
    uiState: AppUiState,
    viewModel: QRServViewModel,
    isWideScreen: Boolean,
    controlsBeside: Boolean,
    onOpenHotspot: () -> Unit,
) {
    KeepScreenOn()
    val url = remember(uiState.selectedIp, uiState.port, uiState.fiuEnabled, uiState.fileInfo) {
        shareUrl(uiState.selectedIp, uiState.port, uiState.fileInfo.name.takeIf { uiState.fiuEnabled })
    }
    val locale = LocalConfiguration.current.locales[0]
    val sizeHuman = remember(uiState.fileInfo, locale) { FileSizeFormatter.humanReadable(uiState.fileInfo.length, locale) }
    val sharingTitle = stringResource(R.string.notification_sharing_title, uiState.fileInfo.name)

    Box(modifier = Modifier.semantics { paneTitle = sharingTitle }) {
        QrDetailsLayout(
            isWideScreen = isWideScreen,
            wideEndClearance = if (controlsBeside) WideBesideFabClearance else WideFabClearance,
            bottomClearance = FabClearance,
            gap = 36.dp,
            qr = { size -> QrCodeCard(url, size) },
            details = { ShareDetailsList(uiState, viewModel, sizeHuman, onOpenHotspot) },
            maxQrSize = rememberMaxQrSize(),
        )
    }
}

@Composable
private fun QrCodeCard(url: String, size: Dp) {
    Card(
        shape = qrCardShape(size),
        // QrCodeImage paints its own white background.
        colors = CardDefaults.cardColors(containerColor = Color.Transparent),
    ) {
        QrCodeImage(data = url, size = size)
    }
}

@Composable
private fun ShareDetailsList(
    uiState: AppUiState,
    viewModel: QRServViewModel,
    sizeHuman: String,
    onOpenHotspot: () -> Unit,
) {
    val colors: @Composable () -> ListItemColors = { ListItemDefaults.segmentedColors(containerColor = subtleContainerColor()) }
    val hotspot = uiState.hotspot
    val suggestedIp = uiState.suggestedIp?.takeIf { hotspot == null }
    val count = 2 + (if (suggestedIp != null) 1 else 0) + (if (uiState.vpnLockdown) 1 else 0)
    val downloadsByPath by viewModel.downloadsByPath.collectAsStateWithLifecycle()
    val downloads = downloadsByPath[uiState.fileInfo.path] ?: NoDownloads
    var index = 0
    Column(
        verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
        modifier = Modifier.widthIn(max = DetailsCardMaxWidth),
    ) {
        FileItem(uiState, sizeHuman, downloads, ListItemDefaults.segmentedShapes(index++, count), colors)
        if (hotspot != null) {
            HotspotNetworkItem(
                hotspot.ssid,
                hostWithPort(uiState.selectedIp, uiState.port),
                onOpenHotspot,
                ListItemDefaults.segmentedShapes(index++, count),
                colors,
            )
        } else {
            AddressItem(uiState, viewModel, ListItemDefaults.segmentedShapes(index++, count), colors)
        }
        if (suggestedIp != null) {
            AppSegmentedListItem(
                onClick = { viewModel.onIpSelected(suggestedIp) },
                shapes = ListItemDefaults.segmentedShapes(index++, count),
                colors = {
                    ListItemDefaults.segmentedColors(
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        leadingContentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                },
                leadingContent = { Icon(Icons.Filled.SwapHoriz, contentDescription = null) },
            ) {
                Text(
                    stringResource(R.string.page_imported_iface_suggestion, suggestedIp),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
        if (uiState.vpnLockdown) {
            val context = LocalContext.current
            val openVpnSettingsLabel = stringResource(R.string.page_imported_vpn_settings)
            AppSegmentedListItem(
                onClick = { openVpnSettings(context) },
                modifier = Modifier.semantics { onClick(label = openVpnSettingsLabel) { openVpnSettings(context); true } },
                shapes = ListItemDefaults.segmentedShapes(index++, count),
                colors = {
                    ListItemDefaults.segmentedColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.onErrorContainer,
                        leadingContentColor = MaterialTheme.colorScheme.onErrorContainer,
                    )
                },
                leadingContent = { Icon(Icons.Filled.Warning, contentDescription = null) },
            ) {
                Text(stringResource(R.string.page_imported_vpn_lockdown), style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FileItem(
    uiState: AppUiState,
    sizeHuman: String,
    downloads: Downloads,
    shapes: ListItemShapes,
    colors: @Composable () -> ListItemColors,
) {
    val name = uiState.fileInfo.name
    val archived = uiState.fileInfo.archived
    val locale = LocalConfiguration.current.locales[0]
    val largestArchivedFiles = remember(archived) { archived.sortedByDescending { it.size }.take(5) }
    val remainingArchivedCount = archived.size - largestArchivedFiles.size
    val tooltipState = rememberTooltipState(isPersistent = true)
    val scope = rememberCoroutineScope()
    val motionScheme = MaterialTheme.motionScheme
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
        tooltip = {
            PlainTooltip(caretShape = TooltipDefaults.caretShape()) {
                Column {
                    Text(name)
                    largestArchivedFiles.forEach { entry ->
                        Text("${entry.name} (${FileSizeFormatter.humanReadable(entry.size, locale)})")
                    }
                    if (remainingArchivedCount > 0) {
                        Text(pluralStringResource(R.plurals.page_imported_archive_morefiles, remainingArchivedCount, remainingArchivedCount))
                    }
                }
            }
        },
        state = tooltipState,
        enableUserInput = false,
    ) {
        AppSegmentedListItem(
            onClick = { scope.launch { tooltipState.show() } },
            modifier = Modifier.animateContentSize(RowResizeSpec),
            shapes = shapes,
            colors = colors,
            leadingContent = {
                AnimatedContent(
                    targetState = when {
                        downloads.active > 0 -> FileActivity.Sending
                        downloads.waiting > 0 -> FileActivity.Waiting
                        else -> FileActivity.Idle
                    },
                    contentAlignment = Alignment.Center,
                    transitionSpec = {
                        (fadeIn(motionScheme.fastEffectsSpec()) + scaleIn(motionScheme.fastSpatialSpec(), initialScale = LeadingSwapScale))
                            .togetherWith(fadeOut(motionScheme.fastEffectsSpec()) + scaleOut(motionScheme.fastSpatialSpec(), targetScale = LeadingSwapScale))
                            .using(null)
                    },
                    label = "fileLeading",
                ) { activity ->
                    when (activity) {
                        FileActivity.Sending -> SmallWavyProgressIndicator(24.dp)
                        FileActivity.Waiting -> Icon(Icons.Filled.HourglassEmpty, contentDescription = null)
                        FileActivity.Idle -> Icon(iconForFileName(name), contentDescription = null)
                    }
                }
            },
            supportingContent = { SizeAndDownloads(sizeHuman, downloads) },
        ) {
            MiddleEllipsisText(text = name, textAlign = TextAlign.Start)
        }
    }
}

@Composable
private fun SizeAndDownloads(sizeHuman: String, downloads: Downloads) {
    val motionScheme = MaterialTheme.motionScheme
    val lastDownloads = remember { object { var value = downloads } }
    if (downloads != NoDownloads) lastDownloads.value = downloads
    val visible = downloads != NoDownloads
    val alpha by animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = if (visible) motionScheme.defaultEffectsSpec() else motionScheme.fastEffectsSpec(),
        label = "downloadStatusAlpha",
    )
    val showLine = visible || alpha > 0f
    key(showLine) {
        Column {
            Text(sizeHuman)
            if (showLine) {
                AnimatedContent(
                    targetState = lastDownloads.value,
                    contentKey = { it.kind },
                    transitionSpec = {
                        (fadeIn(motionScheme.defaultEffectsSpec()) togetherWith fadeOut(motionScheme.fastEffectsSpec())).using(null)
                    },
                    modifier = Modifier.graphicsLayer { this.alpha = alpha },
                    label = "downloadStatusKind",
                ) { shown ->
                    Text(downloadStatus(LocalResources.current, shown).orEmpty(), maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
private val RowResizeSpec = MotionScheme.standard().slowSpatialSpec<IntSize>()

private enum class FileActivity { Idle, Sending, Waiting }

/** Which status texts show, so a change in count alone doesn't fade the text. */
private val Downloads.kind: Pair<Boolean, Boolean> get() = (active > 0) to (waiting > 0)

private val NoDownloads = Downloads(active = 0, waiting = 0)

private const val LeadingSwapScale = 0.6f

@Composable
private fun HotspotNetworkItem(ssid: String, address: String, onClick: () -> Unit, shapes: ListItemShapes, colors: @Composable () -> ListItemColors) {
    val description = stringResource(R.string.hotspot_open_details)
    AppSegmentedListItem(
        onClick = onClick,
        shapes = shapes,
        colors = colors,
        modifier = Modifier.semantics { onClick(label = description) { onClick(); true } },
        leadingContent = { Icon(Icons.Filled.WifiLock, contentDescription = null) },
        supportingContent = { MiddleEllipsisText(text = wrappableHostWithPort(address), textAlign = TextAlign.Start, wrapLines = 2, keepExtension = false) },
        trailingContent = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null) },
    ) {
        MiddleEllipsisText(text = ssid, textAlign = TextAlign.Start, wrapLines = 2, keepExtension = false)
    }
}

private val DropdownMenuMargin = 60.dp

private val SwitchEntryAllowance = 88.dp

private val PinnedListMinHeight = 144.dp

private val PinnedListShortMinHeight = 96.dp

private val MenuWindowMargin = 48.dp

private const val AnchorSettleMaxFrames = 6

private fun addressGroupLabel(group: AddressGroup): Int = when (group) {
    AddressGroup.ROUTABLE -> R.string.page_imported_iface_group_network
    AddressGroup.HOSTED -> R.string.page_imported_iface_group_tethering
    AddressGroup.LINK_LOCAL -> R.string.page_imported_iface_group_linklocal
    AddressGroup.LOOPBACK -> R.string.page_imported_iface_group_loopback
}

private fun addressGroupIcon(group: AddressGroup?): ImageVector = when (group) {
    AddressGroup.HOSTED -> Icons.Filled.WifiTethering
    AddressGroup.LINK_LOCAL -> Icons.Filled.Link
    AddressGroup.LOOPBACK -> Icons.Filled.PhoneAndroid
    AddressGroup.ROUTABLE, null -> Icons.Filled.Lan
}

private fun hostWithPort(ip: String, port: Int): String = if (':' in ip) "[$ip]:$port" else "$ip:$port"

internal fun wrappableHostWithPort(hostWithPort: String): String {
    val portColon = hostWithPort.lastIndexOf(':')
    if (portColon <= 0) return hostWithPort
    val host = hostWithPort.substring(0, portColon)
    val separator = if (host.startsWith('[')) ':' else '.'
    return host.replace("$separator", "$separator$WrapHint") + WrapHint + hostWithPort.substring(portColon)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddressItem(uiState: AppUiState, viewModel: QRServViewModel, shapes: ListItemShapes, colors: @Composable () -> ListItemColors) {
    var expanded by remember { mutableStateOf(false) }
    val density = LocalDensity.current
    var anchorBounds by remember { mutableStateOf<Rect?>(null) }
    val windowSize = LocalWindowInfo.current.containerSize
    var settledWindowSize by remember { mutableStateOf(windowSize) }
    val anchorSettling = settledWindowSize != windowSize
    val windowHeightPx = windowSize.height
    val barsTopPx = WindowInsets.systemBars.getTop(density)
    val barsBottomPx = WindowInsets.systemBars.getBottom(density)

    val shownInterfaces = remember(expanded) { uiState.interfaces }

    LaunchedEffect(windowSize) {
        var previous = anchorBounds
        for (frame in 0 until AnchorSettleMaxFrames) {
            withFrameNanos { }
            val current = anchorBounds
            if (current == previous) break
            previous = current
        }
        settledWindowSize = windowSize
    }

    Box(modifier = Modifier.onGloballyPositioned { anchorBounds = it.boundsInWindow() }) {
        val group = uiState.interfaces.firstOrNull { it.address == uiState.selectedIp }?.group
        AppSegmentedListItem(
            onClick = { expanded = !expanded },
            shapes = shapes,
            colors = colors,
            modifier = Modifier.semantics {
                role = Role.DropdownList
                if (expanded) {
                    collapse { expanded = false; true }
                } else {
                    expand { expanded = true; true }
                }
            },
            leadingContent = { Icon(addressGroupIcon(group), contentDescription = null) },
            supportingContent = group?.let { { Text(stringResource(addressGroupLabel(it))) } },
            trailingContent = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
        ) {
            MiddleEllipsisText(text = wrappableHostWithPort(hostWithPort(uiState.selectedIp, uiState.port)), textAlign = TextAlign.Start, wrapLines = 2, keepExtension = false)
        }
        val anchorWidth = anchorBounds?.let { with(density) { it.width.toDp() } }
        DropdownMenuPopup(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = (if (anchorWidth != null) Modifier.width(anchorWidth) else Modifier)
                .alpha(if (anchorSettling) 0f else 1f),
        ) {
            val (menuMaxHeight, pinned) = anchorBounds?.let { bounds ->
                with(density) {
                    val beside = maxOf(bounds.top - barsTopPx, windowHeightPx - barsBottomPx - bounds.bottom).toDp() -
                        DropdownMenuMargin
                    if (beside - SwitchEntryAllowance >= PinnedListMinHeight) {
                        beside to true
                    } else {
                        val whole = (windowHeightPx - barsTopPx - barsBottomPx).toDp() - MenuWindowMargin * 2
                        whole to (whole - SwitchEntryAllowance >= PinnedListShortMinHeight)
                    }
                }
            } ?: (null to false)
            Column(
                modifier = Modifier
                    .heightIn(max = menuMaxHeight ?: Dp.Unspecified)
                    .then(if (pinned) Modifier else Modifier.verticalScroll(rememberScrollState())),
            ) {
                MenuGroup(index = 0, count = 1, modifier = if (pinned) Modifier.weight(1f, fill = false) else Modifier) {
                    Column(
                        modifier = if (pinned) {
                            Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())
                        } else {
                            Modifier
                        },
                    ) {
                        AddressGroup.entries.forEach { group ->
                            val addresses = shownInterfaces.filter { it.group == group }
                            // A heading with nothing under it says less than no heading at all.
                            if (addresses.isEmpty()) return@forEach
                            MenuDefaults.DropdownMenuGroupLabel { Text(stringResource(addressGroupLabel(group))) }
                            addresses.forEachIndexed { index, entry ->
                                SelectableDropdownMenuItem(
                                    selected = entry.address == uiState.selectedIp,
                                    onClick = {
                                        viewModel.onIpSelected(entry.address)
                                        expanded = false
                                    },
                                    text = { Text(entry.address, overflow = TextOverflow.Ellipsis, maxLines = 2) },
                                    shapes = MenuDefaults.itemShape(index, addresses.size),
                                    selectedLeadingIcon = { MenuCheckIcon() },
                                    colors = selectableMenuItemColors(),
                                )
                            }
                        }
                    }
                    val note = hotspotNote(uiState.hotspotAvailability)
                    HorizontalDivider(modifier = Modifier.padding(MenuDefaults.HorizontalDividerPadding))
                    DropdownMenuItem(
                        text = {
                            Column {
                                Text(stringResource(R.string.hotspot_switch))
                                if (note != null) {
                                    Text(
                                        note,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        },
                        shape = MenuDefaults.itemShape(0, 1).shape,
                        leadingIcon = { Icon(Icons.Filled.WifiLock, contentDescription = null) },
                        enabled = uiState.hotspotAvailability.unavailable == null,
                        onClick = {
                            expanded = false
                            viewModel.hotspot.onSwitchToHotspotClicked()
                        },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FabRow(
    uiState: AppUiState,
    viewModel: QRServViewModel,
    isWideScreen: Boolean,
    controlsBeside: Boolean,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val url = remember(uiState.selectedIp, uiState.port, uiState.fiuEnabled, uiState.fileInfo) {
        shareUrl(uiState.selectedIp, uiState.port, uiState.fileInfo.name.takeIf { uiState.fiuEnabled })
    }
    val sharing = uiState.pageType == PageType.IMPORTED
    val tooltipPosition = if (isWideScreen) TooltipAnchorPosition.Start else TooltipAnchorPosition.Above
    val selectFileLabel = stringResource(R.string.fab_selectfile_label)
    val shutdownLabel = stringResource(R.string.fab_shutdownserver_label)
    val shareLabel = stringResource(R.string.page_imported_share_sheet_label)
    val copyLabel = stringResource(R.string.page_imported_copy_link_label)
    val haptics = rememberAppHaptics()
    val copyFeedback = rememberCopyFeedback()
    val importFab = @Composable {
        ActionTooltip(selectFileLabel, tooltipPosition) {
            FilledIconButton(
                onClick = { viewModel.onImportClicked() },
                shapes = IconButtonDefaults.shapes(IconButtonDefaults.mediumRoundShape, IconButtonDefaults.mediumPressedShape),
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                ),
                modifier = Modifier.size(IconButtonDefaults.mediumContainerSize()),
            ) {
                if (uiState.actionButtonLoading) {
                    Box(Modifier.semantics { contentDescription = selectFileLabel }) {
                        SmallWavyProgressIndicator(IconButtonDefaults.mediumIconSize)
                    }
                } else {
                    Icon(
                        Icons.AutoMirrored.Filled.InsertDriveFile,
                        contentDescription = selectFileLabel,
                        modifier = Modifier.size(IconButtonDefaults.mediumIconSize),
                    )
                }
            }
        }
    }
    val stopButton = @Composable {
        ActionTooltip(shutdownLabel, tooltipPosition) {
            FilledIconButton(
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                    viewModel.onShutdownClicked()
                },
                shapes = IconButtonDefaults.shapes(),
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                ),
            ) {
                Icon(Icons.Filled.PowerSettingsNew, contentDescription = shutdownLabel)
            }
        }
    }
    val shareButton = @Composable {
        ActionTooltip(shareLabel, tooltipPosition) {
            IconButton(onClick = { shareText(context, url, title = uiState.fileInfo.name.takeIf { uiState.fiuEnabled }) }, shapes = IconButtonDefaults.shapes(), enabled = sharing) {
                Icon(Icons.Filled.Share, contentDescription = shareLabel)
            }
        }
    }
    val copyButton = @Composable {
        ActionTooltip(copyLabel, tooltipPosition) {
            IconButton(
                onClick = {
                    copyToClipboard(context, url, label = "URL")
                    copyFeedback.copied()
                },
                shapes = IconButtonDefaults.shapes(),
                enabled = sharing,
            ) {
                CopyIcon(copyFeedback, contentDescription = copyLabel)
            }
        }
    }
    val colors = FloatingToolbarDefaults.standardFloatingToolbarColors(toolbarContainerColor = subtleContainerColor())
    val motionScheme = MaterialTheme.motionScheme

    Box(modifier = modifier) {
        if (isWideScreen) {
            val verticalToolbar: @Composable () -> Unit = {
                VerticalFloatingToolbar(expanded = true, colors = colors) {
                    stopButton()
                    Spacer(Modifier.size(ToolbarItemGap))
                    shareButton()
                    Spacer(Modifier.size(ToolbarItemGap))
                    copyButton()
                }
            }
            if (controlsBeside) {
                Row(
                    verticalAlignment = Alignment.Bottom,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = FloatingToolbarDefaults.ScreenOffset, bottom = FloatingToolbarDefaults.ScreenOffset),
                ) {
                    AnimatedVisibility(
                        visible = uiState.serverRunning,
                        enter = fadeIn(motionScheme.fastEffectsSpec()) + expandHorizontally(motionScheme.fastSpatialSpec(), expandFrom = Alignment.End),
                        exit = fadeOut(motionScheme.fastEffectsSpec()) + shrinkHorizontally(motionScheme.fastSpatialSpec(), shrinkTowards = Alignment.End),
                    ) {
                        Row {
                            verticalToolbar()
                            Spacer(Modifier.size(ToolbarFabGap))
                        }
                    }
                    importFab()
                }
            } else {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(ToolbarFabGap),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = FloatingToolbarDefaults.ScreenOffset, bottom = FloatingToolbarDefaults.ScreenOffset)
                        .width(FloatingToolbarDefaults.ContainerSize),
                ) {
                    AnimatedVisibility(
                        visible = uiState.serverRunning,
                        enter = fadeIn(motionScheme.fastEffectsSpec()) + expandVertically(motionScheme.fastSpatialSpec(), expandFrom = Alignment.Bottom),
                        exit = fadeOut(motionScheme.fastEffectsSpec()) + shrinkVertically(motionScheme.fastSpatialSpec(), shrinkTowards = Alignment.Bottom),
                    ) {
                        verticalToolbar()
                    }
                    importFab()
                }
            }
        } else {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = FloatingToolbarDefaults.ScreenOffset)
                    .height(FloatingToolbarDefaults.ContainerSize),
            ) {
                AnimatedVisibility(
                    visible = uiState.serverRunning,
                    enter = fadeIn(motionScheme.fastEffectsSpec()) + expandHorizontally(motionScheme.fastSpatialSpec(), expandFrom = Alignment.End),
                    exit = fadeOut(motionScheme.fastEffectsSpec()) + shrinkHorizontally(motionScheme.fastSpatialSpec(), shrinkTowards = Alignment.End),
                ) {
                    Row {
                        HorizontalFloatingToolbar(expanded = true, colors = colors) {
                            stopButton()
                            Spacer(Modifier.size(ToolbarItemGap))
                            shareButton()
                            Spacer(Modifier.size(ToolbarItemGap))
                            copyButton()
                        }
                        Spacer(Modifier.size(ToolbarFabGap))
                    }
                }
                importFab()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ActionTooltip(label: String, position: TooltipAnchorPosition, content: @Composable () -> Unit) {
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(position),
        tooltip = { PlainTooltip(caretShape = TooltipDefaults.caretShape()) { Text(label) } },
        state = rememberTooltipState(),
        content = content,
    )
}

private val ToolbarItemGap = 8.dp

private val ToolbarFabGap = 20.dp
