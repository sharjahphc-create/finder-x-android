package com.finderx.app.data.model

enum class ThemeMode(val label: String) { SYSTEM("Auto (System)"), LIGHT("Light"), DARK("Dark") }

enum class AccentPreset(val label: String, val hex: Long) {
    MAC_BLUE("Finder Blue", 0xFF007AFF), INDIGO("Indigo", 0xFF5856D6), PURPLE("Purple", 0xFFAF52DE),
    ROSE("Rose", 0xFFFF2D55), CORAL("Coral", 0xFFFF3B30), AMBER("Amber", 0xFFFF9500),
    EMERALD("Emerald", 0xFF34C759), GRAPHITE("Graphite", 0xFF636366)
}

data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val accentColorHex: Long = AccentPreset.MAC_BLUE.hex,
    val defaultViewMode: ViewMode = ViewMode.LIST,
    val folderIconScale: Float = 1.0f,
    val dualPaneDefault: Boolean = false,
    val defaultSortField: SortField = SortField.NAME,
    val defaultSortOrder: SortOrder = SortOrder.ASCENDING,
    val showHiddenFiles: Boolean = false,
    val showSelectionCheckboxes: Boolean = true,
    val confirmBeforeDelete: Boolean = true,
    val useRecycleBin: Boolean = true,
    val recycleBinRetentionDays: Int = 30,
    val rootExplorerEnabled: Boolean = false,
    val shizukuEnabled: Boolean = false,
    val ftpPort: Int = 2121,
    val ftpUsername: String = "finderx",
    val ftpPassword: String = "finderx",
    val ftpAnonymous: Boolean = false,
    val ftpReadOnly: Boolean = false,
    val ftpRootPath: String = "",
    val ftpEnableFtps: Boolean = false,
    val ftpRequireTls: Boolean = false,
    val ftpPassivePortStart: Int = 50000,
    val ftpPassivePortEnd: Int = 50100,
    val ftpMaxConnections: Int = 5,
    val ftpIdleTimeoutSeconds: Int = 300,
    val ftpIpAllowList: String = "",
    val webFsPort: Int = 8080,
    val webFsRequireAuth: Boolean = false,
    val webFsUsername: String = "finderx",
    val webFsPassword: String = "finderx",
    val webFsReadOnly: Boolean = false,
    val webFsRootPath: String = "",
    val lastLeftPanePath: String = "",
    val lastRightPanePath: String = "",
    val languageTag: String = "system"
)
