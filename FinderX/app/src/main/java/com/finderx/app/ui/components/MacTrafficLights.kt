package com.finderx.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.finderx.app.ui.theme.TrafficGreen
import com.finderx.app.ui.theme.TrafficRed
import com.finderx.app.ui.theme.TrafficYellow

@Composable
fun MacTrafficLights(
    onClose: (() -> Unit)? = null,
    onMinimize: (() -> Unit)? = null,
    onExpand: (() -> Unit)? = null,
    dotSize: Dp = 11.dp,
    modifier: Modifier = Modifier
) {
    val haptics = LocalHapticFeedback.current
    Row(modifier = modifier, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        TrafficDot(TrafficRed, "Close", dotSize, onClose?.let { cb -> { haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove); cb() } })
        TrafficDot(TrafficYellow, "Minimize", dotSize, onMinimize?.let { cb -> { haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove); cb() } })
        TrafficDot(TrafficGreen, "Expand", dotSize, onExpand?.let { cb -> { haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove); cb() } })
    }
}

@Composable
private fun TrafficDot(color: Color, description: String, size: Dp, onClick: (() -> Unit)?) {
    Box(
        modifier = Modifier.size(size).clip(CircleShape).background(color)
            .border(0.5.dp, Color.Black.copy(alpha = 0.16f), CircleShape)
            .semantics { contentDescription = description }
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
    )
}
