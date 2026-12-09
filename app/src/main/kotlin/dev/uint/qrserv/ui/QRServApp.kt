package dev.uint.qrserv.ui

import android.widget.Toast
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.uint.qrserv.ui.components.ProvideAppHaptics
import dev.uint.qrserv.ui.screens.AboutDialog
import dev.uint.qrserv.ui.screens.DamBrowserScreen
import dev.uint.qrserv.ui.screens.HotspotPermissionDialog
import dev.uint.qrserv.ui.screens.HotspotScreen
import dev.uint.qrserv.ui.screens.LocalNetworkPermissionDialog
import dev.uint.qrserv.ui.screens.MainScreen
import dev.uint.qrserv.ui.screens.NotificationPermissionDialog
import dev.uint.qrserv.ui.screens.SettingsScreen
import dev.uint.qrserv.viewmodel.QRServViewModel
import dev.uint.qrserv.viewmodel.UiEvent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

private enum class Screen { MAIN, SETTINGS, DAM_BROWSER, HOTSPOT }

private const val ScreenEnterOffset = 0.1f
private const val PeekShift = 0.03f
private const val HotspotBehindHoldFade = 0.9f

// Same curve as AOSP's BackGestureInterpolator, PathInterpolator(0.1, 0.1, 0, 1).
private val BackGestureEasing = CubicBezierEasing(0.1f, 0.1f, 0f, 1f)

/** The finish of a committed back gesture, also played for back-button taps. */
private suspend fun playBackCommitAnimation(
    backProgressAnim: Animatable<Float, AnimationVector1D>,
    commitFadeAnim: Animatable<Float, AnimationVector1D>,
    initialVelocity: Float = 0.5f,
) {
    coroutineScope {
        launch {
            backProgressAnim.animateTo(
                targetValue = 1f,
                animationSpec = spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessMediumLow),
                initialVelocity = initialVelocity,
            )
        }
        launch { commitFadeAnim.animateTo(1f, spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)) }
    }
}

@Composable
fun QRServApp(
    viewModel: QRServViewModel,
    onOpenSafPicker: () -> Unit,
    onRequestDamPermission: () -> Unit,
    onRequestNotificationPermission: () -> Unit,
    onRequestNearbyPermission: () -> Unit,
    onLaunchNearbyPrompt: () -> Unit,
    onRequestLocalNetworkPermission: () -> Unit,
    onLaunchLocalNetworkPrompt: () -> Unit,
    onOpenAppSettings: (onMissing: () -> Unit) -> Unit,
) {
    var screen by rememberSaveable { mutableStateOf(Screen.MAIN) }
    var showAbout by rememberSaveable { mutableStateOf(false) }

    val context by rememberUpdatedState(LocalContext.current)
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    // A second animateTo would cancel the first, and the screen change after it.
    var isPlayingBackTransition by remember { mutableStateOf(false) }

    // A share-sheet import can start while another screen is open, so return to MAIN. Only on the
    // false -> true edge, so opening another screen during an import still works.
    LaunchedEffect(uiState.actionButtonLoading) {
        if (uiState.actionButtonLoading && uiState.loadingRun != viewModel.handledLoadingRun) {
            viewModel.handledLoadingRun = uiState.loadingRun
            // A band restart or stop is shown on the hotspot screen.
            val onHotspotScreen = screen == Screen.HOTSPOT && (uiState.hotspotStarting || uiState.hotspotStopping)
            // A file picked in the browser starts loading while the browser is still closing.
            if (screen != Screen.MAIN && !onHotspotScreen && !isPlayingBackTransition) screen = Screen.MAIN
            showAbout = false
        }
    }

    LaunchedEffect(uiState.nearbyPermissionRequest) {
        if (uiState.nearbyPermissionRequest) onRequestNearbyPermission()
    }

    LaunchedEffect(uiState.localNetworkPermissionRequest) {
        if (uiState.localNetworkPermissionRequest) onRequestLocalNetworkPermission()
    }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                UiEvent.OpenSafPicker -> onOpenSafPicker()
                UiEvent.OpenDamBrowser -> screen = Screen.DAM_BROWSER
                UiEvent.RequestDamPermission -> onRequestDamPermission()
                UiEvent.OpenSettings -> if (screen == Screen.MAIN && !showAbout) screen = Screen.SETTINGS
                // Navigation only: the browser's cancel cleanup would undo the action that follows.
                UiEvent.ShowMainScreen, UiEvent.OpenHotspotScreen -> {
                    showAbout = false
                    screen = if (event == UiEvent.OpenHotspotScreen) Screen.HOTSPOT else Screen.MAIN
                }
                is UiEvent.Toast -> {
                    val message = if (event.event.args.isEmpty()) {
                        context.getString(event.event.resId)
                    } else {
                        context.getString(event.event.resId, *event.event.args.toTypedArray())
                    }
                    Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    val scope = rememberCoroutineScope()
    val backProgressAnim = remember { Animatable(0f) }
    // Stays 0 during the drag; runs only once the gesture commits.
    val commitFadeAnim = remember { Animatable(0f) }
    // Progress at release; the commit interpolates from here on commitFadeAnim's timeline so shallow
    // releases don't rush.
    var commitStartProgress by remember { mutableFloatStateOf(0f) }

    // Not reset inline after `screen = MAIN`: that disables PredictiveBackHandler and cancels its coroutine.
    LaunchedEffect(screen) {
        if (screen == Screen.MAIN) {
            backProgressAnim.snapTo(0f)
            commitFadeAnim.snapTo(0f)
            isPlayingBackTransition = false
        }
    }

    // Waits for a closing browser, whose end would otherwise replace the hotspot screen.
    var hotspotScreenDue by remember { mutableStateOf(false) }
    LaunchedEffect(hotspotScreenDue) {
        if (!hotspotScreenDue) return@LaunchedEffect
        snapshotFlow { isPlayingBackTransition || backProgressAnim.value > 0f }.first { !it }
        hotspotScreenDue = false
        if (uiState.hotspot != null) screen = Screen.HOTSPOT
        viewModel.hotspot.onHotspotScreenOpened()
    }

    PredictiveBackHandler(enabled = screen != Screen.MAIN) { progress ->
        var committed = false
        try {
            // Finger speed at release, carried into the commit spring.
            var lastProgress = 0f
            var lastTimeNanos = System.nanoTime()
            var releaseVelocity = 0f
            progress.collect { event ->
                // Always animates as a left-edge swipe, whichever edge the gesture started from.
                val easedProgress = BackGestureEasing.transform(event.progress)
                val now = System.nanoTime()
                val deltaSeconds = (now - lastTimeNanos) / 1_000_000_000f
                if (deltaSeconds > 0f) {
                    releaseVelocity = (easedProgress - lastProgress) / deltaSeconds
                }
                lastProgress = easedProgress
                lastTimeNanos = now
                backProgressAnim.snapTo(easedProgress)
            }
            // Higher velocities overshoot too hard.
            val commitVelocity = releaseVelocity.coerceIn(0.5f, 2.5f)
            commitStartProgress = backProgressAnim.value
            committed = true
            isPlayingBackTransition = true
            playBackCommitAnimation(backProgressAnim, commitFadeAnim, commitVelocity)
            // The same cleanup as DamBrowserScreen's Cancel button.
            if (screen == Screen.DAM_BROWSER) viewModel.onImportCanceled()
            screen = Screen.MAIN
        } catch (_: CancellationException) {
            if (committed) isPlayingBackTransition = false
            // This coroutine is being canceled, so the spring back runs in another scope.
            scope.launch {
                backProgressAnim.animateTo(0f, spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow))
            }
        }
    }
    // Progress itself is read in the graphicsLayer blocks, so dragging doesn't recompose.
    val showPeek by remember { derivedStateOf { screen != Screen.MAIN && backProgressAnim.value > 0f } }

    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    // Like the system's back preview: the screen shrinks and rounds while sliding right.
    val predictiveBackShape = remember { RoundedCornerShape(28.dp) }
    val predictiveBackModifier = remember(isRtl) {
        Modifier.graphicsLayer {
            val commitProgress = commitFadeAnim.value.coerceIn(0f, 1f)
            val backProgress = if (commitProgress > 0f) {
                commitStartProgress + (1f - commitStartProgress) * commitProgress
            } else {
                backProgressAnim.value
            }
            transformOrigin = TransformOrigin(if (isRtl) 1f else 0f, 0.5f)
            val scale = 1f - backProgress * 0.1f
            scaleX = scale
            scaleY = scale
            val dragShift = backProgress * (size.width * 0.12f)
            val commitFlick = commitProgress * (size.width * 0.18f)
            translationX = (dragShift + commitFlick) * if (isRtl) -1f else 1f
            // Fixed radius, so the clip outline isn't rebuilt every frame.
            shape = predictiveBackShape
            clip = true
            alpha = (1f - commitProgress * 1.4f).coerceAtLeast(0f)
        }
    }

    // The screen underneath also shrinks a little while dragging.
    val peekBackgroundModifier = remember(isRtl) {
        Modifier.graphicsLayer {
            val commitProgress = commitFadeAnim.value.coerceIn(0f, 1f)
            val backProgress = if (commitProgress > 0f) {
                commitStartProgress + (1f - commitStartProgress) * commitProgress
            } else {
                backProgressAnim.value
            }
            transformOrigin = TransformOrigin(if (isRtl) 1f else 0f, 0.5f)
            val dragShrink = backProgress * 0.14f
            val scale = 1f - dragShrink * (1f - commitProgress)
            scaleX = scale
            scaleY = scale
            val peekShift = size.width * PeekShift
            val dragOffset = (1f - backProgress) * peekShift
            translationX = -dragOffset * (1f - commitProgress) * if (isRtl) -1f else 1f
        }
    }
    // Heavier in dark theme, like the system's scrim.
    val isDarkTheme = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val maxScrimAlpha = if (isDarkTheme) 0.275f else 0.125f
    val peekScrimModifier = remember(maxScrimAlpha) {
        Modifier
            .graphicsLayer {
                // Constant while dragging; clears more slowly than the screen fades.
                val commitProgress = commitFadeAnim.value.coerceIn(0f, 1f)
                alpha = ((1f - commitProgress) * maxScrimAlpha).coerceAtLeast(0f)
            }
            .background(Color.Black)
    }

    // The main screen drifts to where the back preview starts from.
    val motionScheme = MaterialTheme.motionScheme
    val restoredScreen = remember { booleanArrayOf(true) }
    val enterSlide = remember(screen) {
        val shownAlready = restoredScreen[0] || screen == Screen.MAIN
        restoredScreen[0] = false
        Animatable(if (shownAlready) 1f else 0f)
    }
    val enterFade = remember(enterSlide) { Animatable(enterSlide.value) }
    val behindFade = remember(enterSlide) { Animatable(enterSlide.value) }
    LaunchedEffect(enterSlide) {
        launch { enterSlide.animateTo(1f, motionScheme.defaultSpatialSpec()) }
        launch {
            if (screen == Screen.HOTSPOT) snapshotFlow { enterFade.value }.first { it >= HotspotBehindHoldFade }
            behindFade.animateTo(1f, motionScheme.fastEffectsSpec())
        }
        enterFade.animateTo(1f, motionScheme.defaultEffectsSpec())
    }
    val enterModifier = Modifier.graphicsLayer {
        val direction = if (isRtl) -1f else 1f
        translationX = (1f - enterSlide.value) * size.width * ScreenEnterOffset * direction
        alpha = enterFade.value
    }
    val enterBehindModifier = Modifier.graphicsLayer {
        val direction = if (isRtl) -1f else 1f
        translationX = -enterSlide.value * size.width * PeekShift * direction
        alpha = 1f - behindFade.value
    }

    // Back buttons play the same transition as a committed swipe.
    fun playButtonBackTransition(onSettled: () -> Unit) {
        if (isPlayingBackTransition) return
        isPlayingBackTransition = true
        commitStartProgress = 0f
        scope.launch {
            playBackCommitAnimation(backProgressAnim, commitFadeAnim)
            onSettled()
        }
    }

    LaunchedEffect(uiState.hotspot, uiState.hotspotStarting) {
        if (uiState.hotspot == null && !uiState.hotspotStarting && screen == Screen.HOTSPOT) {
            playButtonBackTransition { if (screen == Screen.HOTSPOT) screen = Screen.MAIN }
        }
    }

    val hapticsEnabled = remember(viewModel) { { viewModel.uiState.value.hapticsEnabled } }
    ProvideAppHaptics(hapticsEnabled) {
        // Each screen handles its own insets.
        Scaffold(contentWindowInsets = WindowInsets(0, 0, 0, 0)) { padding ->
            Box(modifier = Modifier.fillMaxSize()) {
                // Always composed, so the back transition doesn't remount it and flash.
                MainScreen(
                    viewModel = viewModel,
                    modifier = Modifier.padding(padding).then(
                        when {
                            showPeek -> peekBackgroundModifier
                            screen != Screen.MAIN -> enterBehindModifier
                            else -> Modifier
                        },
                    ),
                    onOpenSettings = { if (screen == Screen.MAIN) screen = Screen.SETTINGS },
                    onOpenAbout = { if (screen == Screen.MAIN) showAbout = true },
                    onOpenHotspot = { if (screen == Screen.MAIN) screen = Screen.HOTSPOT },
                    onHotspotScreenDue = { hotspotScreenDue = true },
                )
                if (showPeek) {
                    Box(modifier = Modifier.fillMaxSize().then(peekScrimModifier))
                }
                when (screen) {
                    Screen.MAIN -> Unit
                    Screen.SETTINGS -> SettingsScreen(
                        viewModel = viewModel,
                        modifier = Modifier.padding(padding).then(enterModifier).then(predictiveBackModifier),
                        onBack = {
                            playButtonBackTransition {
                                screen = Screen.MAIN
                            }
                        },
                    )
                    Screen.HOTSPOT -> HotspotScreen(
                        viewModel = viewModel,
                        modifier = Modifier.padding(padding).then(enterModifier).then(predictiveBackModifier),
                        onBack = { playButtonBackTransition { screen = Screen.MAIN } },
                    )
                    Screen.DAM_BROWSER -> DamBrowserScreen(
                        viewModel = viewModel,
                        modifier = Modifier.padding(padding).then(enterModifier).then(predictiveBackModifier),
                        onFileChosen = { path ->
                            if (!isPlayingBackTransition) {
                                playButtonBackTransition { screen = Screen.MAIN }
                                viewModel.onDirectAccessFileChosen(path)
                            }
                        },
                        onCancel = {
                            playButtonBackTransition {
                                viewModel.onImportCanceled()
                                screen = Screen.MAIN
                            }
                        },
                    )
                }

                if (showAbout) {
                    AboutDialog(onDismiss = { showAbout = false })
                }
                uiState.hotspotDialog?.let { dialog ->
                    HotspotPermissionDialog(
                        dialog = dialog,
                        onDismiss = viewModel.hotspot::onHotspotDialogDismissed,
                        onContinue = {
                            viewModel.hotspot.onHotspotDialogContinue()
                            onLaunchNearbyPrompt()
                        },
                        onOpenSettings = { onOpenAppSettings(viewModel.hotspot::onAppSettingsMissing) },
                    )
                }
                uiState.localNetworkDialog?.let { dialog ->
                    LocalNetworkPermissionDialog(
                        dialog = dialog,
                        onDismiss = viewModel::onLocalNetworkDialogDismissed,
                        onContinue = {
                            viewModel.onLocalNetworkDialogContinue()
                            onLaunchLocalNetworkPrompt()
                        },
                        onOpenSettings = { onOpenAppSettings(viewModel::onLocalNetworkSettingsMissing) },
                    )
                }
                if (uiState.notificationPermissionPending) {
                    NotificationPermissionDialog(
                        onDismiss = viewModel::onNotificationDialogDismissed,
                        onContinue = {
                            viewModel.onNotificationPermissionRequested()
                            onRequestNotificationPermission()
                        },
                    )
                }
            }
        }
    }
}
