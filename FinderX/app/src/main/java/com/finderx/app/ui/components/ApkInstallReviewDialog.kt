package com.finderx.app.ui.components

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Android
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Tv
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.finderx.app.data.model.formatFileSize
import com.finderx.app.data.network.ReceivedApkEvent
import com.finderx.app.data.tools.ApkSafetyReport
import com.finderx.app.data.tools.SignatureComparisonStatus
import com.finderx.app.data.tools.VersionChangeType
import com.finderx.app.ui.state.ReceivedApkReviewState
import com.finderx.app.ui.theme.FinderMono
import com.finderx.app.ui.theme.LocalFinderColors
import com.finderx.app.ui.tv.LocalIsTv
import com.finderx.app.ui.tv.tvDialogInitialFocus
import com.finderx.app.ui.tv.tvFocusRing
import com.finderx.app.ui.tv.tvScaled

private val reviewControlShape = RoundedCornerShape(8.dp)
private val dangerRed = Color(0xFFFF3B30)
private val warningAmber = Color(0xFFFF9500)
private val safeGreen = Color(0xFF28A745)

@Composable
fun ApkInstallReviewDialog(
    state: ReceivedApkReviewState,
    remainingInQueue: Int,
    onInstall: (ReceivedApkEvent) -> Unit,
    onCancel: (ReceivedApkEvent) -> Unit,
    onToggleTrustSender: (deviceId: String, trusted: Boolean) -> Unit,
    onCopiedMessage: (String) -> Unit
) {
    val isTv = LocalIsTv.current
    val finderColors = LocalFinderColors.current
    val clipboard = LocalClipboardManager.current
    val report = state.report
    val queueSuffix = if (remainingInQueue > 1) " (1 of $remainingInQueue)" else ""

    var showNormalPermissions by remember(state.event.transferId) { mutableStateOf(false) }

    val iconBitmap = remember(report?.file?.absolutePath, report?.appIcon) {
        report?.appIcon?.let { drawableToImageBitmap(it) }
    }

    val isSignatureDanger = report != null && !report.isBlocked &&
        report.signatureAssessment.signatureStatus == SignatureComparisonStatus.MISMATCH
    val isSignatureUnknownOnUpdate = report != null && !report.isBlocked &&
        report.signatureAssessment.signatureStatus == SignatureComparisonStatus.UNKNOWN &&
        report.signatureAssessment.installedVersionCode != null

    AlertDialog(
        onDismissRequest = { onCancel(state.event) },
        properties = DialogProperties(usePlatformDefaultWidth = false),
        modifier = Modifier
            .fillMaxWidth(if (isTv) 0.78f else 0.94f),
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = when {
                        report?.isBlocked == true -> Icons.Outlined.ErrorOutline
                        isSignatureDanger -> Icons.Outlined.WarningAmber
                        else -> Icons.Outlined.Security
                    },
                    contentDescription = null,
                    tint = when {
                        report?.isBlocked == true || isSignatureDanger -> dangerRed
                        else -> MaterialTheme.colorScheme.primary
                    },
                    modifier = Modifier.size(26.dp.tvScaled(isTv))
                )
                Text(
                    text = when {
                        state.isInspecting -> "Inspecting received app$queueSuffix"
                        report?.isBlocked == true -> "Package blocked$queueSuffix"
                        else -> "Review received app$queueSuffix"
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        },
        text = {
            if (state.isInspecting || report == null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(28.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(state.event.fileName, fontWeight = FontWeight.SemiBold)
                        Text(
                            "Checking archive safety, permissions, SHA-256 hash, and signing certificate...",
                            style = MaterialTheme.typography.bodySmall,
                            color = finderColors.secondaryText
                        )
                    }
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = if (isTv) 470.dp else 520.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (report.isBlocked) {
                        BlockedPackageContent(
                            event = state.event,
                            report = report,
                            onCopySha256 = {
                                clipboard.setText(AnnotatedString(report.fileSha256))
                                onCopiedMessage("Copied file SHA-256")
                            }
                        )
                    } else {
                        // App Identity Header
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.background
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                if (iconBitmap != null) {
                                    Image(
                                        bitmap = iconBitmap,
                                        contentDescription = report.appName,
                                        modifier = Modifier
                                            .size(52.dp.tvScaled(isTv))
                                            .clip(RoundedCornerShape(12.dp))
                                    )
                                } else {
                                    Box(
                                        modifier = Modifier
                                            .size(52.dp.tvScaled(isTv))
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            Icons.Outlined.Android,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(30.dp.tvScaled(isTv))
                                        )
                                    }
                                }

                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = report.appName,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (report.packageName.isNotBlank()) {
                                        Text(
                                            text = report.packageName,
                                            style = FinderMono,
                                            color = finderColors.secondaryText,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Text(
                                        text = buildString {
                                            append("v${report.versionName} (code ${report.versionCode})")
                                            append(" • ")
                                            append(formatFileSize(report.fileSizeBytes))
                                            if (report.isSplitBundle) {
                                                append(" • ${report.splitApkCount} split APKs")
                                            }
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = finderColors.secondaryText
                                    )
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        Icon(
                                            imageVector = if (state.isPairedSender) Icons.Outlined.VerifiedUser else Icons.Outlined.Info,
                                            contentDescription = null,
                                            tint = if (state.isPairedSender) safeGreen else finderColors.secondaryText,
                                            modifier = Modifier.size(14.dp.tvScaled(isTv))
                                        )
                                        Text(
                                            text = if (state.isPairedSender) "Paired sender: ${state.event.senderName}"
                                            else "Received from ${state.event.senderName} (unpaired)",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (state.isPairedSender) safeGreen else finderColors.secondaryText
                                        )
                                    }
                                }
                            }
                        }

                        // RED SIGNATURE MISMATCH WARNING
                        if (isSignatureDanger) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = dangerRed.copy(alpha = 0.14f),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(1.5.dp, dangerRed, RoundedCornerShape(10.dp))
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(Icons.Outlined.WarningAmber, null, tint = dangerRed)
                                        Text(
                                            text = "SIGNING CERTIFICATE MISMATCH",
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.Bold,
                                            color = dangerRed
                                        )
                                    }
                                    Text(
                                        text = "The already-installed app is signed with a different key than this incoming APK. Android will reject an in-place update, and a different signature can indicate an unofficial or tampered build.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    if (state.isSenderTrusted) {
                                        Text(
                                            text = "Confirmation is always required when a signing key changes, even for trusted paired phones.",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = dangerRed
                                        )
                                    }
                                    report.signatureAssessment.installedCertSha256.firstOrNull()?.let { oldCert ->
                                        Text("Installed cert SHA-256:", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
                                        Text(oldCert, style = FinderMono, color = finderColors.secondaryText)
                                    }
                                    report.signingCertSha256.firstOrNull()?.let { newCert ->
                                        Text("Incoming cert SHA-256:", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold, color = dangerRed)
                                        Text(newCert, style = FinderMono, color = dangerRed)
                                    }
                                }
                            }
                        } else if (isSignatureUnknownOnUpdate) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = warningAmber.copy(alpha = 0.14f),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(1.dp, warningAmber, RoundedCornerShape(10.dp))
                            ) {
                                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(
                                        "Unverified signature on update",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = warningAmber
                                    )
                                    Text(
                                        "Could not verify signing certificate against the installed app. Confirm only if you trust this build.",
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                }
                            }
                        }

                        // Update / Downgrade Status Card
                        val assess = report.signatureAssessment
                        val isDowngrade = assess.versionChange == VersionChangeType.DOWNGRADE
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (isDowngrade) warningAmber.copy(alpha = 0.14f) else MaterialTheme.colorScheme.background,
                            modifier = if (isDowngrade) {
                                Modifier.fillMaxWidth().border(1.dp, warningAmber, RoundedCornerShape(10.dp))
                            } else Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                val versionHeadline = when (assess.versionChange) {
                                    VersionChangeType.NEW_INSTALL -> "New install"
                                    VersionChangeType.UPGRADE -> "Update: v${assess.installedVersionName} (${assess.installedVersionCode}) → v${report.versionName} (${report.versionCode})"
                                    VersionChangeType.SAME_VERSION -> "Reinstall same version: v${report.versionName} (${report.versionCode})"
                                    VersionChangeType.DOWNGRADE -> "Downgrade warning: v${assess.installedVersionName} (${assess.installedVersionCode}) → v${report.versionName} (${report.versionCode})"
                                }
                                Text(
                                    text = versionHeadline,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = when {
                                        isDowngrade -> warningAmber
                                        assess.versionChange == VersionChangeType.UPGRADE && assess.signatureStatus == SignatureComparisonStatus.MATCH -> safeGreen
                                        else -> MaterialTheme.colorScheme.onSurface
                                    }
                                )
                                if (isDowngrade) {
                                    Text(
                                        text = "Incoming version code is lower than the installed version. Android usually blocks downgrades unless the existing app is uninstalled first.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                } else if (assess.signatureStatus == SignatureComparisonStatus.MATCH) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Icon(Icons.Outlined.CheckCircle, null, tint = safeGreen, modifier = Modifier.size(16.dp))
                                        Text(
                                            "Signing certificate matches the currently installed app.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = safeGreen
                                        )
                                    }
                                }
                            }
                        }

                        // Compatibility Notes (SDK, Leanback/TV, Google Play Services)
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.background,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("Compatibility", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                                val minSdkLabel = if (report.minSdk > 0) "API ${report.minSdk}" else "Unknown"
                                val targetSdkLabel = if (report.targetSdk > 0) "API ${report.targetSdk}" else "Unknown"
                                Text(
                                    text = "minSdk: $minSdkLabel • targetSdk: $targetSdkLabel • This device: API ${report.deviceSdk}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (report.isMinSdkUnsupported) dangerRed else finderColors.secondaryText
                                )
                                if (report.isMinSdkUnsupported) {
                                    Text(
                                        text = "Incompatible Android version: this app requires API ${report.minSdk}, newer than this device (API ${report.deviceSdk}).",
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = dangerRed
                                    )
                                }
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Icon(
                                        Icons.Outlined.Tv,
                                        null,
                                        tint = if (report.hasLeanbackSupport) safeGreen else warningAmber,
                                        modifier = Modifier.size(16.dp.tvScaled(isTv))
                                    )
                                    Text(
                                        text = report.leanbackNote,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (report.hasLeanbackSupport) safeGreen else MaterialTheme.colorScheme.onSurface
                                    )
                                }
                                report.playServicesNote?.let { gmsNote ->
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Icon(
                                            if (report.deviceHasPlayServices) Icons.Outlined.CheckCircle else Icons.Outlined.WarningAmber,
                                            null,
                                            tint = if (report.deviceHasPlayServices) safeGreen else warningAmber,
                                            modifier = Modifier.size(16.dp.tvScaled(isTv))
                                        )
                                        Text(
                                            text = gmsNote,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = if (report.deviceHasPlayServices) finderColors.secondaryText else warningAmber
                                        )
                                    }
                                }
                            }
                        }

                        // Hashes & Signing Certificate Fingerprint Card
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.background,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("Verification Hashes", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                                CopyableHashRow(
                                    label = "File SHA-256",
                                    value = report.fileSha256.ifBlank { "Unavailable" },
                                    isTv = isTv,
                                    onCopy = {
                                        if (report.fileSha256.isNotBlank()) {
                                            clipboard.setText(AnnotatedString(report.fileSha256))
                                            onCopiedMessage("Copied file SHA-256")
                                        }
                                    }
                                )
                                HorizontalDivider(thickness = 0.5.dp, color = finderColors.hairline)
                                val certText = report.signingCertSha256.joinToString("\n").ifBlank { "Unavailable" }
                                CopyableHashRow(
                                    label = "Signing Cert SHA-256",
                                    value = certText,
                                    isTv = isTv,
                                    onCopy = {
                                        if (report.signingCertSha256.isNotEmpty()) {
                                            clipboard.setText(AnnotatedString(certText))
                                            onCopiedMessage("Copied signing certificate SHA-256")
                                        }
                                    }
                                )
                            }
                        }

                        // Requested Permissions Card
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.background,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                val dangerousList = report.permissions.filter { it.isDangerous }
                                val normalList = report.permissions.filterNot { it.isDangerous }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        "Requested Permissions (${report.permissions.size})",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    if (dangerousList.isNotEmpty()) {
                                        Text(
                                            "${dangerousList.size} sensitive",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = dangerRed
                                        )
                                    }
                                }

                                if (report.permissions.isEmpty()) {
                                    Text(
                                        "No special permissions requested.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = safeGreen
                                    )
                                } else {
                                    dangerousList.forEach { perm ->
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(dangerRed.copy(alpha = 0.10f))
                                                .padding(horizontal = 10.dp, vertical = 6.dp),
                                            verticalArrangement = Arrangement.spacedBy(2.dp)
                                        ) {
                                            Text(
                                                text = "⚠ ${perm.shortLabel}",
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.SemiBold,
                                                color = dangerRed
                                            )
                                            if (perm.riskSummary.isNotBlank()) {
                                                Text(
                                                    text = perm.riskSummary,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurface
                                                )
                                            }
                                            Text(
                                                text = perm.permissionName,
                                                style = FinderMono,
                                                color = finderColors.secondaryText,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }

                                    if (normalList.isNotEmpty()) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(reviewControlShape)
                                                .tvFocusRing(reviewControlShape)
                                                .clickable { showNormalPermissions = !showNormalPermissions }
                                                .padding(vertical = 4.dp, horizontal = 4.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = if (showNormalPermissions) "Hide ${normalList.size} normal permission(s)"
                                                else "Show ${normalList.size} normal permission(s)",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                            Icon(
                                                if (showNormalPermissions) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(18.dp.tvScaled(isTv))
                                            )
                                        }
                                        if (showNormalPermissions) {
                                            normalList.forEach { perm ->
                                                Text(
                                                    text = "• ${perm.shortLabel} (${perm.permissionName})",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = finderColors.secondaryText,
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // "Trust this phone" Toggle (for paired senders only)
                        val senderId = state.event.senderDeviceId
                        if (state.isPairedSender && senderId != null) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.background,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .tvFocusRing(RoundedCornerShape(10.dp))
                                        .clickable { onToggleTrustSender(senderId, !state.isSenderTrusted) }
                                        .padding(12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                                        Text(
                                            "Trust ${state.event.senderName} for future installs",
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Text(
                                            "Skips this review screen for valid apps from this phone. Signature changes, downgrades, and invalid bundles still confirm.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = finderColors.secondaryText
                                        )
                                    }
                                    Switch(
                                        checked = state.isSenderTrusted,
                                        onCheckedChange = { onToggleTrustSender(senderId, it) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (!state.isInspecting && report != null) {
                if (report.isBlocked) {
                    Button(
                        onClick = { onCancel(state.event) },
                        modifier = Modifier.tvDialogInitialFocus().tvFocusRing(reviewControlShape)
                    ) {
                        Text("Dismiss")
                    }
                } else {
                    val installLabel = when {
                        isSignatureDanger -> "Install Anyway"
                        report.signatureAssessment.versionChange == VersionChangeType.UPGRADE -> "Update App"
                        else -> "Install"
                    }
                    Button(
                        onClick = { onInstall(state.event) },
                        colors = if (isSignatureDanger) {
                            ButtonDefaults.buttonColors(containerColor = dangerRed)
                        } else {
                            ButtonDefaults.buttonColors()
                        },
                        modifier = Modifier
                            .then(if (!isSignatureDanger) Modifier.tvDialogInitialFocus() else Modifier)
                            .tvFocusRing(reviewControlShape)
                    ) {
                        Text(installLabel)
                    }
                }
            }
        },
        dismissButton = {
            if (state.isInspecting || report?.isBlocked != true) {
                TextButton(
                    onClick = { onCancel(state.event) },
                    modifier = Modifier
                        .then(if (isSignatureDanger) Modifier.tvDialogInitialFocus() else Modifier)
                        .tvFocusRing(reviewControlShape)
                ) {
                    Text(if (remainingInQueue > 1) "Skip" else "Cancel")
                }
            }
        }
    )
}

@Composable
private fun BlockedPackageContent(
    event: ReceivedApkEvent,
    report: ApkSafetyReport,
    onCopySha256: () -> Unit
) {
    val finderColors = LocalFinderColors.current
    val isTv = LocalIsTv.current
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = dangerRed.copy(alpha = 0.14f),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.5.dp, dangerRed, RoundedCornerShape(10.dp))
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = "Installation blocked — unsafe or invalid package",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = dangerRed
            )
            Text(
                text = report.validationError ?: "Invalid package archive",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = "File: ${event.fileName} (${formatFileSize(report.fileSizeBytes)}) from ${event.senderName}",
                style = MaterialTheme.typography.bodySmall,
                color = finderColors.secondaryText
            )
            if (report.fileSha256.isNotBlank()) {
                HorizontalDivider(thickness = 0.5.dp, color = finderColors.hairline)
                CopyableHashRow(
                    label = "File SHA-256",
                    value = report.fileSha256,
                    isTv = isTv,
                    onCopy = onCopySha256
                )
            }
        }
    }
}

@Composable
private fun CopyableHashRow(
    label: String,
    value: String,
    isTv: Boolean,
    onCopy: () -> Unit
) {
    val finderColors = LocalFinderColors.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = finderColors.secondaryText)
            Text(value, style = FinderMono, color = MaterialTheme.colorScheme.onSurface)
        }
        IconButton(
            onClick = onCopy,
            modifier = Modifier.size(if (isTv) 40.dp else 32.dp).tvFocusRing(reviewControlShape)
        ) {
            Icon(
                Icons.Outlined.ContentCopy,
                contentDescription = "Copy $label",
                modifier = Modifier.size(16.dp.tvScaled(isTv))
            )
        }
    }
}

private fun drawableToImageBitmap(drawable: Drawable): ImageBitmap? {
    return runCatching {
        if (drawable is BitmapDrawable && drawable.bitmap != null) {
            return drawable.bitmap.asImageBitmap()
        }
        val width = drawable.intrinsicWidth.takeIf { it > 0 }?.coerceAtMost(192) ?: 96
        val height = drawable.intrinsicHeight.takeIf { it > 0 }?.coerceAtMost(192) ?: 96
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        drawable.setBounds(0, 0, canvas.width, canvas.height)
        drawable.draw(canvas)
        bitmap.asImageBitmap()
    }.getOrNull()
}
