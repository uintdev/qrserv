package dev.uint.qrserv.ui.components

import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.WavyProgressIndicatorDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

@Composable
fun SmallWavyProgressIndicator(size: Dp, strokeWidth: Dp = 2.dp) {
    val stroke = Stroke(width = with(LocalDensity.current) { strokeWidth.toPx() }, cap = StrokeCap.Round)
    CircularWavyProgressIndicator(
        modifier = Modifier.size(size),
        stroke = stroke,
        trackStroke = stroke,
        gapSize = strokeWidth,
        wavelength = WavyProgressIndicatorDefaults.CircularWavelength / 2,
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PageLoadingIndicator() {
    LoadingIndicator()
}
