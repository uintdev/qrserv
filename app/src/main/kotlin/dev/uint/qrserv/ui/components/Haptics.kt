package dev.uint.qrserv.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback

private val LocalHapticsEnabled = staticCompositionLocalOf<() -> Boolean> { { true } }

// Dialogs and popups provide their own LocalHapticFeedback, so app code uses rememberAppHaptics to keep the setting there.
@Composable
fun ProvideAppHaptics(enabled: () -> Boolean, content: @Composable () -> Unit) {
    val platform = LocalHapticFeedback.current
    val gated = remember(platform, enabled) { GatedHapticFeedback(platform, enabled) }
    CompositionLocalProvider(
        LocalHapticsEnabled provides enabled,
        LocalHapticFeedback provides gated,
        content = content,
    )
}

@Composable
fun rememberAppHaptics(): HapticFeedback {
    val platform = LocalHapticFeedback.current
    val enabled = LocalHapticsEnabled.current
    return remember(platform, enabled) { GatedHapticFeedback(platform, enabled) }
}

private class GatedHapticFeedback(private val platform: HapticFeedback, private val enabled: () -> Boolean) : HapticFeedback {
    override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {
        if (enabled()) platform.performHapticFeedback(hapticFeedbackType)
    }
}
