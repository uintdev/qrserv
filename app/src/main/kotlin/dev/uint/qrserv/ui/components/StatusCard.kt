package dev.uint.qrserv.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.toPath
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.Morph
import dev.uint.qrserv.ui.theme.subtleContainerColor

@Composable
fun StatusCard(
    icon: ImageVector,
    label: String,
    message: String,
    modifier: Modifier = Modifier,
    morphIn: Boolean = true,
    footer: (@Composable ColumnScope.() -> Unit)? = null,
) {
    Card(
        modifier = modifier.widthIn(max = 320.dp).semantics { paneTitle = label },
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = subtleContainerColor()),
    ) {
        Column(
            modifier = Modifier.padding(if (isShortWindow()) 20.dp else 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            StatusIcon(icon, contentDescription = label, morphIn = morphIn)
            androidx.compose.foundation.layout.Spacer(Modifier.size(20.dp))
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
            )
            if (footer != null) {
                androidx.compose.foundation.layout.Spacer(Modifier.size(16.dp))
                footer()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
private val StatusIconMorph = Morph(MaterialShapes.Circle, MaterialShapes.Cookie9Sided)

private const val StatusIconTwist = -40f

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun StatusIcon(icon: ImageVector, contentDescription: String?, morphIn: Boolean = true) {
    val colors = MaterialTheme.colorScheme
    val progress = remember { Animatable(if (morphIn) 0f else 1f) }
    val spec = MaterialTheme.motionScheme.slowSpatialSpec<Float>()
    LaunchedEffect(Unit) { progress.animateTo(1f, spec) }
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(72.dp)
            .drawWithCache {
                val path = Path()
                onDrawBehind {
                    val shown = progress.value
                    path.rewind()
                    StatusIconMorph.toPath(shown.coerceIn(0f, 1f), path)
                    rotate((1f - shown) * StatusIconTwist) {
                        scale(size.width, size.height, pivot = Offset.Zero) {
                            drawPath(path, colors.secondaryContainer)
                        }
                    }
                }
            },
    ) {
        Icon(
            icon,
            contentDescription = contentDescription,
            tint = colors.onSecondaryContainer,
            modifier = Modifier.size(36.dp),
        )
    }
}
