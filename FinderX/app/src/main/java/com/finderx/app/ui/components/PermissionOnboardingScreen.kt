package com.finderx.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.finderx.app.ui.icons.OriginalFolderGlyph
import com.finderx.app.ui.theme.LocalFinderColors
import com.finderx.app.ui.tv.LocalIsTv
import com.finderx.app.ui.tv.TvDimensions
import com.finderx.app.ui.tv.tvDialogInitialFocus
import com.finderx.app.ui.tv.tvFocusRing
import com.finderx.app.ui.tv.tvScaled

@Composable
fun PermissionOnboardingScreen(
    isAndroid11OrHigher: Boolean,
    onRequestAllFilesAccess: () -> Unit,
    onPickSafFolder: () -> Unit,
    onContinueLimited: () -> Unit
) {
    val finderColors = LocalFinderColors.current
    val isTv = LocalIsTv.current
    val buttonShape = RoundedCornerShape(10.dp)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(
                horizontal = if (isTv) TvDimensions.overscanHorizontal else 24.dp,
                vertical = if (isTv) TvDimensions.overscanVertical else 24.dp
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Surface(
            modifier = Modifier
                .widthIn(max = if (isTv) 680.dp else 560.dp)
                .fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 4.dp
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(finderColors.chromeSurface)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (!isTv) MacTrafficLights()
                    Text("Welcome to FinderX", style = MaterialTheme.typography.titleMedium)
                }
                HorizontalDivider(thickness = 0.5.dp, color = finderColors.hairline)

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    OriginalFolderGlyph(
                        size = 76.dp.tvScaled(isTv),
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        "Storage Access Required",
                        style = MaterialTheme.typography.headlineMedium,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = if (isAndroid11OrHigher) {
                            "FinderX needs \"All Files Access\" (MANAGE_EXTERNAL_STORAGE) to browse, organize, search, compress, and serve files across internal storage. You can also mount USB drives via Storage Access Framework (SAF)."
                        } else {
                            "FinderX needs storage permission to browse, edit, archive, and manage files on your device."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = finderColors.secondaryText,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(6.dp))
                    Button(
                        onClick = onRequestAllFilesAccess,
                        shape = buttonShape,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(if (isTv) 54.dp else 48.dp)
                            .tvDialogInitialFocus()
                            .tvFocusRing(shape = buttonShape)
                    ) {
                        Text(if (isAndroid11OrHigher) "Grant All Files Access" else "Grant Storage Permission")
                    }
                    OutlinedButton(
                        onClick = onPickSafFolder,
                        shape = buttonShape,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(if (isTv) 52.dp else 46.dp)
                            .tvFocusRing(shape = buttonShape)
                    ) {
                        Text("Mount USB / External Storage via SAF")
                    }
                    TextButton(
                        onClick = onContinueLimited,
                        modifier = Modifier.tvFocusRing(shape = buttonShape)
                    ) {
                        Text("Continue with Limited Access")
                    }
                }
            }
        }
    }
}
