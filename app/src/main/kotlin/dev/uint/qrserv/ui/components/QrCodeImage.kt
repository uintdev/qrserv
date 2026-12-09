package dev.uint.qrserv.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.Dp
import dev.uint.qrserv.util.qrBitmap

@Composable
fun QrCodeImage(data: String, size: Dp, modifier: Modifier = Modifier) {
    val bitmap = remember(data) { qrBitmap(data).asImageBitmap() }

    Image(
        bitmap = bitmap,
        contentDescription = null,
        filterQuality = FilterQuality.None,
        modifier = modifier
            .size(size)
            .background(Color.White)
            .padding(size * QrMarginFraction),
    )
}

private const val QrMarginFraction = 0.136f

private const val QrCornerFraction = 0.16f

fun qrCardShape(size: Dp): Shape = RoundedCornerShape(size * QrCornerFraction)
