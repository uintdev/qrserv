package dev.uint.qrserv.ui.components

import androidx.compose.foundation.background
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
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.uint.qrserv.ui.theme.subtleContainerColor

@Composable
fun StatusCard(
    icon: ImageVector,
    label: String,
    message: String,
    modifier: Modifier = Modifier,
    isError: Boolean = false,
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
            StatusIcon(icon, contentDescription = label, isError = isError)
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
@Composable
fun StatusIcon(icon: ImageVector, contentDescription: String?, isError: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(72.dp)
            .background(
                if (isError) colors.errorContainer else colors.secondaryContainer,
                MaterialShapes.Cookie9Sided.toShape(),
            ),
    ) {
        Icon(
            icon,
            contentDescription = contentDescription,
            tint = if (isError) colors.onErrorContainer else colors.onSecondaryContainer,
            modifier = Modifier.size(36.dp),
        )
    }
}
