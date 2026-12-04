package com.finderx.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.DriveFileMove
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.NoteAdd
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.finderx.app.ui.theme.LocalFinderColors
import com.finderx.app.ui.tv.LocalIsTv
import com.finderx.app.ui.tv.TvFocusArea
import com.finderx.app.ui.tv.tvDialogInitialFocus
import com.finderx.app.ui.tv.tvFocusRing
import com.finderx.app.ui.tv.tvScaled

@Composable
fun SpeedDialFab(
    expanded: Boolean,
    showNewFile: Boolean,
    showOrganizeFolder: Boolean = false,
    onToggleExpanded: () -> Unit,
    onNewFolder: () -> Unit,
    onNewFile: () -> Unit,
    onNewConnection: () -> Unit,
    onOrganizeFolder: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val isTv = LocalIsTv.current
    val haptic = LocalHapticFeedback.current
    val rotation by animateFloatAsState(
        targetValue = if (expanded) 45f else 0f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "speed_dial_fab_rotation"
    )

    val fabShape = RoundedCornerShape(if (isTv) 16.dp else 14.dp)
    val fabSize = if (isTv) 58.dp else 52.dp

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.End,
        verticalArrangement = Arrangement.spacedBy(if (isTv) 12.dp else 10.dp)
    ) {
        AnimatedVisibility(
            visible = expanded,
            enter = fadeIn(spring(stiffness = Spring.StiffnessMediumLow)) +
                slideInVertically(
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioLowBouncy,
                        stiffness = Spring.StiffnessMediumLow
                    ),
                    initialOffsetY = { it / 2 }
                ) +
                scaleIn(
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioLowBouncy,
                        stiffness = Spring.StiffnessMediumLow
                    ),
                    initialScale = 0.88f
                ),
            exit = fadeOut() + slideOutVertically(targetOffsetY = { it / 3 }) + scaleOut(targetScale = 0.9f)
        ) {
            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(if (isTv) 10.dp else 8.dp)
            ) {
                if (showOrganizeFolder) {
                    SpeedDialMenuPill(
                        label = "Organize this folder",
                        icon = Icons.AutoMirrored.Outlined.DriveFileMove,
                        focusKey = "speed_dial_organize_folder",
                        isInitialTvFocus = false,
                        onClick = onOrganizeFolder
                    )
                }
                SpeedDialMenuPill(
                    label = "New connection",
                    icon = Icons.Outlined.Dns,
                    focusKey = "speed_dial_new_connection",
                    isInitialTvFocus = false,
                    onClick = onNewConnection
                )
                if (showNewFile) {
                    SpeedDialMenuPill(
                        label = "New file",
                        icon = Icons.Outlined.NoteAdd,
                        focusKey = "speed_dial_new_file",
                        isInitialTvFocus = false,
                        onClick = onNewFile
                    )
                }
                SpeedDialMenuPill(
                    label = "New folder",
                    icon = Icons.Outlined.CreateNewFolder,
                    focusKey = "speed_dial_new_folder",
                    isInitialTvFocus = true,
                    onClick = onNewFolder
                )
            }
        }

        Surface(
            shape = fabShape,
            color = MaterialTheme.colorScheme.primary,
            contentColor = Color.White,
            tonalElevation = 4.dp,
            shadowElevation = 6.dp,
            modifier = Modifier
                .size(fabSize)
                .shadow(6.dp, fabShape)
                .clip(fabShape)
                .border(0.5.dp, Color.White.copy(alpha = 0.28f), fabShape)
                .tvFocusRing(
                    shape = fabShape,
                    area = TvFocusArea.CONTENT,
                    focusKey = "speed_dial_fab_main",
                    scaleOnFocus = 1.06f
                )
                .semantics {
                    contentDescription = if (expanded) "Close quick actions" else "Open quick actions"
                }
                .clickable {
                    if (!expanded) {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    }
                    onToggleExpanded()
                }
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Outlined.Add,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier
                        .size(24.dp.tvScaled(isTv))
                        .rotate(rotation)
                )
            }
        }
    }
}

@Composable
private fun SpeedDialMenuPill(
    label: String,
    icon: ImageVector,
    focusKey: String,
    isInitialTvFocus: Boolean,
    onClick: () -> Unit
) {
    val finderColors = LocalFinderColors.current
    val isTv = LocalIsTv.current
    val pillShape = RoundedCornerShape(12.dp)

    Surface(
        shape = pillShape,
        color = finderColors.chromeSurface,
        tonalElevation = 2.dp,
        shadowElevation = 4.dp,
        modifier = Modifier
            .shadow(4.dp, pillShape)
            .clip(pillShape)
            .border(0.5.dp, finderColors.hairline, pillShape)
            .then(if (isInitialTvFocus) Modifier.tvDialogInitialFocus() else Modifier)
            .tvFocusRing(
                shape = pillShape,
                area = TvFocusArea.CONTENT,
                focusKey = focusKey,
                scaleOnFocus = 1.03f
            )
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.94f))
                .padding(
                    horizontal = if (isTv) 16.dp else 14.dp,
                    vertical = if (isTv) 12.dp else 10.dp
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (isTv) 12.dp else 10.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(19.dp.tvScaled(isTv))
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}
