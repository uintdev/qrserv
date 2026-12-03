package dev.uint.qrserv.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import kotlinx.coroutines.delay
import kotlin.time.Duration.Companion.seconds

private val CopiedShownFor = 2.seconds

private const val CopyIconScale = 0.6f

@Stable
class CopyFeedback internal constructor(private val onCopied: () -> Unit) {
    internal var copies by mutableIntStateOf(0)
    internal var shownCopies by mutableIntStateOf(0)

    val showingCopied: Boolean get() = copies != shownCopies

    fun copied() {
        copies++
        onCopied()
    }
}

@Composable
fun rememberCopyFeedback(): CopyFeedback {
    val haptics by rememberUpdatedState(rememberAppHaptics())
    val feedback = remember { CopyFeedback { haptics.performHapticFeedback(HapticFeedbackType.Confirm) } }
    LaunchedEffect(feedback.copies) {
        if (feedback.copies == feedback.shownCopies) return@LaunchedEffect
        delay(CopiedShownFor)
        feedback.shownCopies = feedback.copies
    }
    return feedback
}

@Composable
fun CopyIcon(feedback: CopyFeedback, contentDescription: String) {
    val motionScheme = MaterialTheme.motionScheme
    AnimatedContent(
        targetState = feedback.showingCopied,
        transitionSpec = {
            (fadeIn(motionScheme.fastEffectsSpec()) + scaleIn(motionScheme.fastSpatialSpec(), initialScale = CopyIconScale))
                .togetherWith(fadeOut(motionScheme.fastEffectsSpec()) + scaleOut(motionScheme.fastSpatialSpec(), targetScale = CopyIconScale))
        },
        label = "copyIcon",
    ) { copied ->
        Icon(if (copied) Icons.Filled.Check else Icons.Filled.ContentCopy, contentDescription = contentDescription)
    }
}
