package dev.uint.qrserv.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.LocalCafe
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemColors
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.uint.qrserv.BuildConfig
import dev.uint.qrserv.R
import dev.uint.qrserv.ui.components.AppSegmentedListItem
import dev.uint.qrserv.ui.components.openLink
import dev.uint.qrserv.ui.theme.recessedGroupColor
import dev.uint.qrserv.ui.theme.ReducedDialogScrim
import dev.uint.qrserv.ui.theme.subtleContainerColor
import dev.uint.qrserv.util.ManifestUtils
import dev.uint.qrserv.util.RELEASES_URL

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AboutDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val hasManageExternalStorage = remember { ManifestUtils.hasManageExternalStorageInManifest(context) }
    BasicAlertDialog(onDismissRequest = onDismiss) {
        ReducedDialogScrim()
        Surface(
            shape = AlertDialogDefaults.shape,
            color = subtleContainerColor(),
            tonalElevation = AlertDialogDefaults.TonalElevation,
        ) {
            Column(modifier = Modifier.padding(24.dp)) {
                Text(stringResource(R.string.about_title), style = MaterialTheme.typography.headlineSmallEmphasized)
                Spacer(Modifier.height(16.dp))
                Text(
                    "${stringResource(R.string.app_name)} v${BuildConfig.VERSION_NAME} " +
                        "(build ${BuildConfig.VERSION_CODE})",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    buildString {
                        append(if (BuildConfig.DEBUG) "Debug" else "Release")
                        append(", ")
                        append(
                            if (hasManageExternalStorage) {
                                "GitHub"
                            } else {
                                "Google Play"
                            },
                        )
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                Spacer(Modifier.height(20.dp))

                val links = listOf(
                    AboutLink(Icons.Filled.Archive, stringResource(R.string.about_releases_title), RELEASES_URL),
                    AboutLink(Icons.Filled.Code, stringResource(R.string.about_opensource_title), "https://github.com/uintdev/qrserv"),
                    AboutLink(Icons.Filled.LocalCafe, stringResource(R.string.about_donate_title), "https://ko-fi.com/uintdev"),
                )
                val linkColors: @Composable () -> ListItemColors = {
                    ListItemDefaults.segmentedColors(containerColor = recessedGroupColor())
                }
                Column(
                    verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
                    modifier = Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                ) {
                    links.forEachIndexed { index, link ->
                        AppSegmentedListItem(
                            onClick = { openLink(context, link.url) },
                            shapes = ListItemDefaults.segmentedShapes(index, links.size),
                            colors = linkColors,
                            leadingContent = {
                                Icon(link.icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            },
                        ) { Text(link.label) }
                    }
                }

                Spacer(Modifier.height(12.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(
                        onClick = onDismiss,
                        shapes = ButtonDefaults.shapes(),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                    ) {
                        Text(stringResource(R.string.about_close))
                    }
                }
            }
        }
    }
}

private class AboutLink(val icon: ImageVector, val label: String, val url: String)
