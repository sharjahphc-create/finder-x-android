package com.finderx.app.ui.components

import android.view.KeyEvent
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
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Home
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
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.finderx.app.data.model.BookmarkItem
import com.finderx.app.data.model.CloudAccount
import com.finderx.app.data.model.SavedServer
import com.finderx.app.data.model.StorageVolumeInfo
import com.finderx.app.data.model.TagColor
import com.finderx.app.data.model.VolumeType
import com.finderx.app.data.model.formatFileSize
import com.finderx.app.ui.state.AppSection
import com.finderx.app.ui.theme.LocalFinderColors
import com.finderx.app.ui.tv.LocalIsTv
import com.finderx.app.ui.tv.LocalTvFocusController
import com.finderx.app.ui.tv.TvFocusArea
import com.finderx.app.ui.tv.tvFocusRing
import com.finderx.app.ui.tv.tvScaled

@Composable
fun FinderSidebar(
    currentSection: AppSection, activePath: String, activeCloudAccountId: String?, activeTag: TagColor?,
    bookmarks: List<BookmarkItem>, volumes: List<StorageVolumeInfo>,
    savedServers: List<SavedServer>, cloudAccounts: List<CloudAccount>,
    onSelectSection: (AppSection) -> Unit, onNavigatePath: (String) -> Unit,
    onSelectServer: (SavedServer) -> Unit, onSelectCloudAccount: (CloudAccount) -> Unit,
    onSelectTag: (TagColor) -> Unit, onMountSaf: () -> Unit, modifier: Modifier = Modifier
) {
    val finderColors = LocalFinderColors.current
    val isTv = LocalIsTv.current
    val tvFocusController = LocalTvFocusController.current
    val rowShape = RoundedCornerShape(if (isTv) 10.dp else 8.dp)

    Column(
        modifier = modifier
            .fillMaxHeight()
            .background(finderColors.sidebarSurface)
            .onPreviewKeyEvent { keyEvent ->
                if (isTv &&
                    keyEvent.type == KeyEventType.KeyDown &&
                    keyEvent.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_RIGHT &&
                    tvFocusController != null
                ) {
                    tvFocusController.requestAreaFocus(TvFocusArea.TOOLBAR) ||
                        tvFocusController.requestAreaFocus(TvFocusArea.CONTENT)
                } else {
                    false
                }
            }
            .verticalScroll(rememberScrollState())
            .padding(horizontal = if (isTv) 14.dp else 10.dp, vertical = if (isTv) 14.dp else 12.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            androidx.compose.foundation.Image(
                painter = androidx.compose.ui.res.painterResource(com.finderx.app.R.drawable.app_icon),
                contentDescription = "FinderX",
                modifier = Modifier.size(28.dp)
            )
            Text(
                text = "FinderX",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
        Spacer(Modifier.height(8.dp))

        if (isTv) {
            SidebarHeader("TV HOME")
            SidebarItem(
                label = "Home",
                icon = Icons.Outlined.Home,
                selected = currentSection == AppSection.TV_HOME,
                onClick = { onSelectSection(AppSection.TV_HOME) },
                focusKey = "sb_tv_home"
            )
            Spacer(Modifier.height(10.dp))
        }

        SidebarHeader("FAVORITES")
        SidebarItem(
            label = "Recents",
            icon = Icons.Outlined.History,
            selected = currentSection == AppSection.RECENTS,
            onClick = { onSelectSection(AppSection.RECENTS) },
            focusKey = "sb_recents"
        )
        SidebarItem(
            label = "Downloads by type",
            icon = Icons.Outlined.Download,
            selected = currentSection == AppSection.DOWNLOADS_BY_TYPE,
            onClick = { onSelectSection(AppSection.DOWNLOADS_BY_TYPE) },
            focusKey = "sb_downloads_by_type"
        )
        bookmarks.forEach { bm ->
            SidebarItem(
                label = bm.label,
                icon = Icons.Outlined.StarOutline,
                selected = currentSection == AppSection.FILES && activePath == bm.path,
                onClick = { onNavigatePath(bm.path) },
                focusKey = "sb_bm_${bm.id}"
            )
        }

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
            SidebarItem(
                label = vol.label,
                icon = icon,
                selected = currentSection == AppSection.FILES && activePath == vol.path,
                onClick = { onNavigatePath(vol.path) },
                subtitle = subtitle,
                focusKey = "sb_vol_${vol.path}"
            )
        }
        SidebarItem(
            label = "Mount SD / USB (SAF)",
            icon = Icons.Outlined.SdStorage,
            selected = false,
            onClick = onMountSaf,
            focusKey = "sb_mount_saf"
        )
        SidebarItem(
            label = "Storage Analyzer",
            icon = Icons.Outlined.PieChart,
            selected = currentSection == AppSection.STORAGE_ANALYZER,
            onClick = { onSelectSection(AppSection.STORAGE_ANALYZER) },
            focusKey = "sb_analyzer"
        )
        SidebarItem(
            label = "Recycle Bin",
            icon = Icons.Outlined.DeleteOutline,
            selected = currentSection == AppSection.RECYCLE_BIN,
            onClick = { onSelectSection(AppSection.RECYCLE_BIN) },
            focusKey = "sb_bin"
        )

        Spacer(Modifier.height(12.dp))
        SidebarHeader("NETWORK")
        SidebarItem(
            label = "Wi-Fi Share",
            icon = Icons.Outlined.NearMe,
            selected = currentSection == AppSection.WIFI_SHARE,
            onClick = { onSelectSection(AppSection.WIFI_SHARE) },
            subtitle = "Send & Receive (LAN)",
            focusKey = "sb_wifi_share"
        )
        SidebarItem(
            label = "FTP Server",
            icon = Icons.Outlined.WifiTethering,
            selected = currentSection == AppSection.FTP_SERVER,
            onClick = { onSelectSection(AppSection.FTP_SERVER) },
            focusKey = "sb_ftp"
        )
        SidebarItem(
            label = "WebFS & WebDAV",
            icon = Icons.Outlined.CloudQueue,
            selected = currentSection == AppSection.WEBFS_SERVER,
            onClick = { onSelectSection(AppSection.WEBFS_SERVER) },
            focusKey = "sb_webfs"
        )
        SidebarItem(
            label = "Network Connections",
            icon = Icons.Outlined.Lan,
            selected = currentSection == AppSection.NETWORK,
            onClick = { onSelectSection(AppSection.NETWORK) },
            focusKey = "sb_network"
        )
        savedServers.forEach { s ->
            SidebarItem(
                label = s.displayName,
                icon = Icons.Outlined.Dns,
                selected = false,
                onClick = { onSelectServer(s) },
                subtitle = "${s.protocol.label} • ${s.host}",
                focusKey = "sb_srv_${s.id}"
            )
        }

        if (cloudAccounts.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            SidebarHeader("CLOUD STORAGE")
            cloudAccounts.forEach { account ->
                val quotaText = if (account.usedBytes >= 0L && account.totalBytes > 0L) {
                    "${formatFileSize(account.usedBytes)} / ${formatFileSize(account.totalBytes)}"
                } else {
                    account.email.ifBlank { account.displayName }
                }
                SidebarItem(
                    label = account.provider.displayName,
                    icon = Icons.Outlined.CloudQueue,
                    selected = currentSection == AppSection.FILES && activeCloudAccountId == account.id,
                    onClick = { onSelectCloudAccount(account) },
                    subtitle = quotaText,
                    focusKey = "sb_cloud_${account.id}"
                )
            }
        }

        Spacer(Modifier.height(12.dp))
        SidebarHeader("TOOLS & SECURITY")
        SidebarItem(
            label = "Power Tools",
            icon = Icons.Outlined.Build,
            selected = currentSection == AppSection.TOOLS,
            onClick = { onSelectSection(AppSection.TOOLS) },
            focusKey = "sb_tools"
        )
        SidebarItem(
            label = "APK Manager",
            icon = Icons.Outlined.Android,
            selected = currentSection == AppSection.APK_MANAGER,
            onClick = { onSelectSection(AppSection.APK_MANAGER) },
            focusKey = "sb_apk"
        )
        SidebarItem(
            label = "Secure Vault",
            icon = Icons.Outlined.Lock,
            selected = currentSection == AppSection.SECURE_VAULT,
            onClick = { onSelectSection(AppSection.SECURE_VAULT) },
            focusKey = "sb_vault"
        )

        Spacer(Modifier.height(12.dp))
        SidebarHeader("TAGS")
        TagColor.entries.forEach { tag ->
            val selected = currentSection == AppSection.TAG_FILTER && activeTag == tag
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(rowShape)
                    .background(if (selected) finderColors.selectionTint else Color.Transparent)
                    .tvFocusRing(
                        shape = rowShape,
                        area = TvFocusArea.SIDEBAR,
                        focusKey = "sb_tag_${tag.name}",
                        scaleOnFocus = 1.01f
                    )
                    .clickable { onSelectTag(tag) }
                    .padding(horizontal = if (isTv) 14.dp else 10.dp, vertical = if (isTv) 10.dp else 7.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(modifier = Modifier.size(10.dp.tvScaled(isTv)).clip(CircleShape).background(Color(tag.colorHex)))
                Spacer(Modifier.width(if (isTv) 12.dp else 10.dp))
                Text(tag.label, style = MaterialTheme.typography.bodyMedium, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal)
            }
        }

        Spacer(Modifier.height(12.dp))
        HorizontalDivider(thickness = 0.5.dp, color = finderColors.hairline)
        Spacer(Modifier.height(8.dp))
        SidebarItem(
            label = "Settings",
            icon = Icons.Outlined.Settings,
            selected = currentSection == AppSection.SETTINGS,
            onClick = { onSelectSection(AppSection.SETTINGS) },
            focusKey = "sb_settings"
        )
    }
}

@Composable
private fun SidebarHeader(title: String) {
    val isTv = LocalIsTv.current
    Text(
        text = title,
        style = MaterialTheme.typography.labelSmall,
        color = LocalFinderColors.current.secondaryText,
        modifier = Modifier.padding(horizontal = if (isTv) 14.dp else 10.dp, vertical = if (isTv) 6.dp else 4.dp)
    )
}

@Composable
private fun SidebarItem(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    subtitle: String? = null,
    focusKey: String = "sb_$label"
) {
    val finderColors = LocalFinderColors.current
    val accent = MaterialTheme.colorScheme.primary
    val isTv = LocalIsTv.current
    val shape = RoundedCornerShape(if (isTv) 10.dp else 8.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (selected) finderColors.selectionTint else Color.Transparent)
            .tvFocusRing(
                shape = shape,
                area = TvFocusArea.SIDEBAR,
                focusKey = focusKey,
                scaleOnFocus = 1.01f
            )
            .clickable(onClick = onClick)
            .padding(horizontal = if (isTv) 14.dp else 10.dp, vertical = if (isTv) 11.dp else 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (isTv) 12.dp else 9.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (selected) accent else accent.copy(alpha = 0.85f),
            modifier = Modifier.size(18.dp.tvScaled(isTv))
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                color = if (selected) accent else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = finderColors.secondaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
