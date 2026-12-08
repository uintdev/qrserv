package dev.uint.qrserv.ui.components

import android.view.View
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.window.core.layout.WindowSizeClass
import androidx.window.core.layout.computeWindowSizeClass
import androidx.window.layout.FoldingFeature
import androidx.window.layout.WindowInfoTracker
import kotlinx.coroutines.flow.map
import java.util.WeakHashMap

@Composable
fun rememberIsWideScreen(): Boolean {
    // The real hosting window, unlike Configuration's screen size in multi-window.
    val containerDpSize = LocalWindowInfo.current.containerDpSize
    // A half-open foldable with a horizontal hinge gets the side-by-side layout too.
    val activity = LocalActivity.current
    val isTabletopPosture by produceState(initialValue = false, activity) {
        if (activity == null) return@produceState
        WindowInfoTracker.getOrCreate(activity).windowLayoutInfo(activity)
            .map { layoutInfo ->
                layoutInfo.displayFeatures.filterIsInstance<FoldingFeature>().any {
                    it.state == FoldingFeature.State.HALF_OPENED && it.orientation == FoldingFeature.Orientation.HORIZONTAL
                }
            }
            .collect { value = it }
    }
    // Side by side only where height is scarce: landscape at medium width and up, or a short landscape window.
    val windowSizeClass = remember(containerDpSize) {
        WindowSizeClass.BREAKPOINTS_V1.computeWindowSizeClass(
            widthDp = containerDpSize.width.value,
            heightDp = containerDpSize.height.value,
        )
    }
    val landscape = containerDpSize.width > containerDpSize.height
    val wideEnough = windowSizeClass.isWidthAtLeastBreakpoint(WindowSizeClass.WIDTH_DP_MEDIUM_LOWER_BOUND)
    val short = !windowSizeClass.isHeightAtLeastBreakpoint(WindowSizeClass.HEIGHT_DP_MEDIUM_LOWER_BOUND)
    return (landscape && (wideEnough || short)) || isTabletopPosture
}

/** Large windows get a larger QR code, still shrunk by [QrDetailsLayout] when space runs short. */
@Composable
fun rememberMaxQrSize(): Dp {
    val size = LocalWindowInfo.current.containerDpSize
    return if (minOf(size.width, size.height) >= 600.dp) 240.dp else 208.dp
}

@Composable
fun isShortWindow(): Boolean = LocalWindowInfo.current.containerDpSize.height < 480.dp

private val keepScreenOnHolders = WeakHashMap<View, Int>()

@Composable
fun KeepScreenOn() {
    val view = LocalView.current
    DisposableEffect(view) {
        keepScreenOnHolders[view] = (keepScreenOnHolders[view] ?: 0) + 1
        view.keepScreenOn = true
        onDispose {
            val remaining = (keepScreenOnHolders[view] ?: 1) - 1
            if (remaining > 0) {
                keepScreenOnHolders[view] = remaining
            } else {
                keepScreenOnHolders.remove(view)
                view.keepScreenOn = false
            }
        }
    }
}
