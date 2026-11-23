package com.finderx.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Android
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.CloudQueue
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Lan
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.NearMe
import androidx.compose.material.icons.outlined.PieChart
import androidx.compose.material.icons.outlined.SdStorage
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Smartphone
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material.icons.outlined.Usb
import androidx.compose.material.icons.outlined.WifiTethering
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import com.finderx.app.data.model.BookmarkItem
import com.finderx.app.data.model.SavedServer
import com.finderx.app.data.model.StorageVolumeInfo
import com.finderx.app.data.model.TagColor
import com.finderx.app.data.model.VolumeType
import com.finderx.app.data.model.formatFileSize
import com.finderx.app.ui.state.AppSection
import com.finderx.app.ui.theme.LocalFinderColors

@Composable
fun FinderSidebar(
    currentSection: AppSection, activePath: String, activeTag: TagColor?,
    bookmarks: List<BookmarkItem>, volumes: List<StorageVolumeInfo>, savedServers: List<SavedServer>,
    onSelectSection: (AppSection) -> Unit, onNavigatePath: (String) -> Unit,
    onSelectServer: (SavedServer) -> Unit, onSelectTag: (TagColor) -> Unit,
    onMountSaf: () -> Unit, modifier: Modifier = Modifier
) {
    val finderColors = LocalFinderColors.current
    Column(
        modifier = modifier.fillMaxHeight().background(finderColors.sidebarSurface)
            .verticalScroll(rememberScrollState()).padding(horizontal = 10.dp, vertical = 12.dp)
    ) {
        SidebarHeader("FAVORITES")
        SidebarItem("Recents", Icons.Outlined.History, currentSection == AppSection.RECENTS, { onSelectSection(AppSection.RECENTS) })
        bookmarks.forEach { bm -> SidebarItem(bm.label, Icons.Outlined.StarOutline, currentSection == AppSection.FILES && activePath == bm.path, { onNavigatePath(bm.path) }) }

        Spacer(Modifier.height(12.dp))
        SidebarHeader("LOCATIONS")
        volumes.forEach { vol ->
            val icon = when (vol.type) {
                VolumeType.INTERNAL -> Icons.Outlined.Smartphone
                VolumeType.SD_CARD -> Icons.Outlined.SdStorage
                VolumeType.USB_OTG -> Icons.Outlined.Usb
                VolumeType.SAF_TREE -> Icons.Outlined.Folder
                VolumeType.SHIZUKU_DATA -> Icons.Outlined.Android
                VolumeType.ROOT -> Icons.Outlined.Dns
            }
            val subtitle = when {
                vol.totalBytes > 0L -> "${formatFileSize(vol.freeBytes)} free"
                vol.type == VolumeType.SHIZUKU_DATA -> "Shizuku"
                else -> null
            }
            SidebarItem(vol.label, icon, currentSection == AppSection.FILES && activePath == vol.path, { onNavigatePath(vol.path) }, subtitle)
        }
        SidebarItem("Mount SD / USB (SAF)", Icons.Outlined.SdStorage, false, onMountSaf)
        SidebarItem("Storage Analyzer", Icons.Outlined.PieChart, currentSection == AppSection.STORAGE_ANALYZER, { onSelectSection(AppSection.STORAGE_ANALYZER) })
        SidebarItem("Recycle Bin", Icons.Outlined.DeleteOutline, currentSection == AppSection.RECYCLE_BIN, { onSelectSection(AppSection.RECYCLE_BIN) })

        Spacer(Modifier.height(12.dp))
        SidebarHeader("NETWORK")
        SidebarItem("Wi-Fi Share", Icons.Outlined.NearMe, currentSection == AppSection.WIFI_SHARE, { onSelectSection(AppSection.WIFI_SHARE) }, "Send & Receive (LAN)")
        SidebarItem("FTP Server", Icons.Outlined.WifiTethering, currentSection == AppSection.FTP_SERVER, { onSelectSection(AppSection.FTP_SERVER) })
        SidebarItem("WebFS & WebDAV", Icons.Outlined.CloudQueue, currentSection == AppSection.WEBFS_SERVER, { onSelectSection(AppSection.WEBFS_SERVER) })
        SidebarItem("Network Connections", Icons.Outlined.Lan, currentSection == AppSection.NETWORK, { onSelectSection(AppSection.NETWORK) })
        savedServers.forEach { s -> SidebarItem(s.displayName, Icons.Outlined.Dns, false, { onSelectServer(s) }, "${s.protocol.label} • ${s.host}") }

        Spacer(Modifier.height(12.dp))
        SidebarHeader("TOOLS & SECURITY")
        SidebarItem("Power Tools", Icons.Outlined.Build, currentSection == AppSection.TOOLS, { onSelectSection(AppSection.TOOLS) })
        SidebarItem("APK Manager", Icons.Outlined.Android, currentSection == AppSection.APK_MANAGER, { onSelectSection(AppSection.APK_MANAGER) })
        SidebarItem("Secure Vault", Icons.Outlined.Lock, currentSection == AppSection.SECURE_VAULT, { onSelectSection(AppSection.SECURE_VAULT) })

        Spacer(Modifier.height(12.dp))
        SidebarHeader("TAGS")
        TagColor.entries.forEach { tag ->
            val selected = currentSection == AppSection.TAG_FILTER && activeTag == tag
            Row(
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                    .background(if (selected) finderColors.selectionTint else Color.Transparent)
                    .clickable { onSelectTag(tag) }.padding(horizontal = 10.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(modifier = Modifier.size(10.dp).clip(CircleShape).background(Color(tag.colorHex)))
                Spacer(Modifier.width(10.dp))
                Text(tag.label, style = MaterialTheme.typography.bodyMedium, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal)
            }
        }

        Spacer(Modifier.height(12.dp))
        HorizontalDivider(thickness = 0.5.dp, color = finderColors.hairline)
        Spacer(Modifier.height(8.dp))
        SidebarItem("Settings", Icons.Outlined.Settings, currentSection == AppSection.SETTINGS, { onSelectSection(AppSection.SETTINGS) })
    }
}

@Composable
private fun SidebarHeader(title: String) {
    Text(title, style = MaterialTheme.typography.labelSmall, color = LocalFinderColors.current.secondaryText, modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp))
}

@Composable
private fun SidebarItem(label: String, icon: ImageVector, selected: Boolean, onClick: () -> Unit, subtitle: String? = null) {
    val finderColors = LocalFinderColors.current; val accent = MaterialTheme.colorScheme.primary
    Row(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
            .background(if (selected) finderColors.selectionTint else Color.Transparent)
            .clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)
    ) {
        Icon(icon, null, tint = if (selected) accent else accent.copy(alpha = 0.85f), modifier = Modifier.size(18.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyMedium, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal, color = if (selected) accent else MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = finderColors.secondaryText, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
