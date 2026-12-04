package com.finderx.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudQueue
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.InstallMobile
import androidx.compose.material.icons.outlined.Lan
import androidx.compose.material.icons.outlined.Smartphone
import androidx.compose.material.icons.outlined.WifiTethering
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.finderx.app.data.model.StorageVolumeInfo
import com.finderx.app.data.model.VolumeType
import com.finderx.app.data.model.formatFileSize
import com.finderx.app.ui.theme.LocalFinderColors
import com.finderx.app.ui.tv.TvFocusArea
import com.finderx.app.ui.tv.tvDialogInitialFocus
import com.finderx.app.ui.tv.tvFocusRing

private data class TvHomeTile(
    val key: String,
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val accent: Color,
    val onClick: () -> Unit
)

@Composable
fun TvHomeScreen(
    volumes: List<StorageVolumeInfo>,
    savedServersCount: Int,
    pairedPhonesCount: Int = 0,
    ftpRunning: Boolean,
    webFsRunning: Boolean,
    dualPaneEnabled: Boolean,
    onOpenStorage: () -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenReceiveApps: () -> Unit,
    onOpenFtpServer: () -> Unit,
    onOpenWebFsServer: () -> Unit,
    onOpenNetwork: () -> Unit,
    onOpenRecent: () -> Unit
) {
    val finderColors = LocalFinderColors.current
    val internalVol = volumes.firstOrNull { it.type == VolumeType.INTERNAL } ?: volumes.firstOrNull()
    val storageSubtitle = if (internalVol != null && internalVol.totalBytes > 0L) {
        "${formatFileSize(internalVol.freeBytes)} free of ${formatFileSize(internalVol.totalBytes)}"
    } else {
        "Browse local folders & volumes"
    }

    val tiles = listOf(
        TvHomeTile(
            key = "tv_home_storage",
            title = "Storage",
            subtitle = storageSubtitle,
            icon = Icons.Outlined.Smartphone,
            accent = MaterialTheme.colorScheme.primary,
            onClick = onOpenStorage
        ),
        TvHomeTile(
            key = "tv_home_downloads",
            title = "Downloads",
            subtitle = "Saved files, APKs & archives",
            icon = Icons.Outlined.Download,
            accent = Color(0xFF0A84FF),
            onClick = onOpenDownloads
        ),
        TvHomeTile(
            key = "tv_home_receive_apps",
            title = "Receive apps from phone",
            subtitle = if (pairedPhonesCount > 0) "$pairedPhonesCount paired phone(s) • Wi-Fi Share" else "Pair phone via QR or 6-digit code",
            icon = Icons.Outlined.InstallMobile,
            accent = Color(0xFF34C759),
            onClick = onOpenReceiveApps
        ),
        TvHomeTile(
            key = "tv_home_ftp",
            title = "FTP server",
            subtitle = if (ftpRunning) "Online • Active on LAN" else "Start wireless FTP server",
            icon = Icons.Outlined.WifiTethering,
            accent = if (ftpRunning) Color(0xFF34C759) else Color(0xFFFF9500),
            onClick = onOpenFtpServer
        ),
        TvHomeTile(
            key = "tv_home_webfs",
            title = "WebFS server",
            subtitle = if (webFsRunning) "Online • Browser & WebDAV" else "Browser UI & WebDAV drive",
            icon = Icons.Outlined.CloudQueue,
            accent = if (webFsRunning) Color(0xFF34C759) else Color(0xFF5856D6),
            onClick = onOpenWebFsServer
        ),
        TvHomeTile(
            key = "tv_home_network",
            title = "Network",
            subtitle = if (savedServersCount > 0) "$savedServersCount saved connection(s)" else "SMB, SFTP, FTP & WebDAV",
            icon = Icons.Outlined.Lan,
            accent = Color(0xFF00C7BE),
            onClick = onOpenNetwork
        ),
        TvHomeTile(
            key = "tv_home_recent",
            title = "Recent",
            subtitle = "Recently opened & modified files",
            icon = Icons.Outlined.History,
            accent = Color(0xFFAF52DE),
            onClick = onOpenRecent
        )
    )

    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 260.dp),
        modifier = Modifier
            .fillMaxSize()
            .padding(20.dp),
        contentPadding = PaddingValues(6.dp),
        horizontalArrangement = Arrangement.spacedBy(18.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                androidx.compose.foundation.Image(
                    painter = androidx.compose.ui.res.painterResource(com.finderx.app.R.drawable.app_icon),
                    contentDescription = "FinderX Logo",
                    modifier = Modifier.size(54.dp)
                )
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "FinderX for TV",
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Use D-pad to navigate • Long-hold OK on files for menu • Press Y to toggle Dual Pane (${if (dualPaneEnabled) "On" else "Off"})",
                        style = MaterialTheme.typography.bodySmall,
                        color = finderColors.secondaryText
                    )
                }
            }
        }

        itemsIndexed(tiles, key = { _, tile -> tile.key }) { index, tile ->
            val cardShape = RoundedCornerShape(16.dp)
            Surface(
                shape = cardShape,
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 2.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(164.dp)
                    .clip(cardShape)
                    .then(if (index == 0) Modifier.tvDialogInitialFocus() else Modifier)
                    .tvFocusRing(
                        shape = cardShape,
                        area = TvFocusArea.CONTENT,
                        focusKey = tile.key,
                        scaleOnFocus = 1.03f
                    )
                    .clickable(onClick = tile.onClick)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(20.dp),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Box(
                        modifier = Modifier
                            .size(56.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(tile.accent.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = tile.icon,
                            contentDescription = tile.title,
                            tint = tile.accent,
                            modifier = Modifier.size(34.dp)
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = tile.title,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = tile.subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = finderColors.secondaryText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}
