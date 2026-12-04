package com.finderx.app.data.preferences

import android.content.Context
import android.os.Environment
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.finderx.app.data.model.AccentPreset
import com.finderx.app.data.model.AppSettings
import com.finderx.app.data.model.BookmarkItem
import com.finderx.app.data.model.SortField
import com.finderx.app.data.model.SortOrder
import com.finderx.app.data.model.TagColor
import com.finderx.app.data.model.ThemeMode
import com.finderx.app.data.model.ViewMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

private val Context.finderDataStore: DataStore<Preferences> by preferencesDataStore(name = "finderx_settings")

class SettingsRepository(private val context: Context) {

    private val defaultRoot: String get() = Environment.getExternalStorageDirectory().absolutePath

    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val ACCENT_COLOR = longPreferencesKey("accent_color")
        val VIEW_MODE = stringPreferencesKey("view_mode")
        val FOLDER_ICON_SCALE = floatPreferencesKey("folder_icon_scale")
        val DUAL_PANE_DEFAULT = booleanPreferencesKey("dual_pane_default")
        val SORT_FIELD = stringPreferencesKey("sort_field")
        val SORT_ORDER = stringPreferencesKey("sort_order")
        val SHOW_HIDDEN = booleanPreferencesKey("show_hidden")
        val SHOW_SELECTION_CHECKBOXES = booleanPreferencesKey("show_selection_checkboxes")
        val CONFIRM_DELETE = booleanPreferencesKey("confirm_delete")
        val USE_RECYCLE_BIN = booleanPreferencesKey("use_recycle_bin")
        val RECYCLE_RETENTION_DAYS = intPreferencesKey("recycle_retention_days")
        val ROOT_EXPLORER = booleanPreferencesKey("root_explorer")
        val SHIZUKU_ENABLED = booleanPreferencesKey("shizuku_enabled")
        val FTP_PORT = intPreferencesKey("ftp_port")
        val FTP_USER = stringPreferencesKey("ftp_user")
        val FTP_PASS = stringPreferencesKey("ftp_pass")
        val FTP_ANON = booleanPreferencesKey("ftp_anon")
        val FTP_RO = booleanPreferencesKey("ftp_ro")
        val FTP_ROOT = stringPreferencesKey("ftp_root")
        val FTP_ENABLE_FTPS = booleanPreferencesKey("ftp_enable_ftps")
        val FTP_REQUIRE_TLS = booleanPreferencesKey("ftp_require_tls")
        val FTP_PASSIVE_START = intPreferencesKey("ftp_passive_start")
        val FTP_PASSIVE_END = intPreferencesKey("ftp_passive_end")
        val FTP_MAX_CONN = intPreferencesKey("ftp_max_conn")
        val FTP_IDLE_TIMEOUT = intPreferencesKey("ftp_idle_timeout")
        val FTP_IP_ALLOW_LIST = stringPreferencesKey("ftp_ip_allow_list")
        val WEBFS_PORT = intPreferencesKey("webfs_port")
        val WEBFS_AUTH = booleanPreferencesKey("webfs_auth")
        val WEBFS_USER = stringPreferencesKey("webfs_user")
        val WEBFS_PASS = stringPreferencesKey("webfs_pass")
        val WEBFS_RO = booleanPreferencesKey("webfs_ro")
        val WEBFS_ROOT = stringPreferencesKey("webfs_root")
        val LAST_LEFT_PATH = stringPreferencesKey("last_left_path")
        val LAST_RIGHT_PATH = stringPreferencesKey("last_right_path")
        val LANGUAGE_TAG = stringPreferencesKey("language_tag")
        val BOOKMARKS_JSON = stringPreferencesKey("bookmarks_json")
        val TAGS_JSON = stringPreferencesKey("tags_json")
        val RECENTS_JSON = stringPreferencesKey("recents_json")
    }

    val settingsFlow: Flow<AppSettings> = context.finderDataStore.data.map { prefs -> readFromPrefs(prefs) }

    val bookmarksFlow: Flow<List<BookmarkItem>> = context.finderDataStore.data.map { prefs ->
        val raw = prefs[Keys.BOOKMARKS_JSON]
        if (raw.isNullOrBlank()) defaultBookmarks() else parseBookmarks(raw)
    }

    val tagsFlow: Flow<Map<String, TagColor>> = context.finderDataStore.data.map { prefs ->
        val raw = prefs[Keys.TAGS_JSON] ?: return@map emptyMap()
        parseTags(raw)
    }

    suspend fun updateSettings(transform: (AppSettings) -> AppSettings) {
        context.finderDataStore.edit { prefs ->
            val updated = transform(readFromPrefs(prefs))
            prefs[Keys.THEME_MODE] = updated.themeMode.name
            prefs[Keys.ACCENT_COLOR] = updated.accentColorHex
            prefs[Keys.VIEW_MODE] = updated.defaultViewMode.name
            prefs[Keys.FOLDER_ICON_SCALE] = updated.folderIconScale.coerceIn(0.65f, 1.85f)
            prefs[Keys.DUAL_PANE_DEFAULT] = updated.dualPaneDefault
            prefs[Keys.SORT_FIELD] = updated.defaultSortField.name
            prefs[Keys.SORT_ORDER] = updated.defaultSortOrder.name
            prefs[Keys.SHOW_HIDDEN] = updated.showHiddenFiles
            prefs[Keys.SHOW_SELECTION_CHECKBOXES] = updated.showSelectionCheckboxes
            prefs[Keys.CONFIRM_DELETE] = updated.confirmBeforeDelete
            prefs[Keys.USE_RECYCLE_BIN] = updated.useRecycleBin
            prefs[Keys.RECYCLE_RETENTION_DAYS] = updated.recycleBinRetentionDays
            prefs[Keys.ROOT_EXPLORER] = updated.rootExplorerEnabled
            prefs[Keys.SHIZUKU_ENABLED] = updated.shizukuEnabled
            prefs[Keys.FTP_PORT] = updated.ftpPort
            prefs[Keys.FTP_USER] = updated.ftpUsername
            prefs[Keys.FTP_PASS] = updated.ftpPassword
            prefs[Keys.FTP_ANON] = updated.ftpAnonymous
            prefs[Keys.FTP_RO] = updated.ftpReadOnly
            prefs[Keys.FTP_ROOT] = updated.ftpRootPath
            prefs[Keys.FTP_ENABLE_FTPS] = updated.ftpEnableFtps
            prefs[Keys.FTP_REQUIRE_TLS] = updated.ftpRequireTls
            prefs[Keys.FTP_PASSIVE_START] = updated.ftpPassivePortStart.coerceIn(1024, 65535)
            prefs[Keys.FTP_PASSIVE_END] = updated.ftpPassivePortEnd.coerceIn(1024, 65535)
            prefs[Keys.FTP_MAX_CONN] = updated.ftpMaxConnections.coerceIn(1, 32)
            prefs[Keys.FTP_IDLE_TIMEOUT] = updated.ftpIdleTimeoutSeconds.coerceIn(30, 3600)
            prefs[Keys.FTP_IP_ALLOW_LIST] = updated.ftpIpAllowList
            prefs[Keys.WEBFS_PORT] = updated.webFsPort
            prefs[Keys.WEBFS_AUTH] = updated.webFsRequireAuth
            prefs[Keys.WEBFS_USER] = updated.webFsUsername
            prefs[Keys.WEBFS_PASS] = updated.webFsPassword
            prefs[Keys.WEBFS_RO] = updated.webFsReadOnly
            prefs[Keys.WEBFS_ROOT] = updated.webFsRootPath
            prefs[Keys.LAST_LEFT_PATH] = updated.lastLeftPanePath
            prefs[Keys.LAST_RIGHT_PATH] = updated.lastRightPanePath
            prefs[Keys.LANGUAGE_TAG] = updated.languageTag
        }
    }

    suspend fun saveBookmarks(bookmarks: List<BookmarkItem>) {
        val arr = JSONArray()
        bookmarks.forEach { b ->
            arr.put(JSONObject().apply { put("id", b.id); put("label", b.label); put("path", b.path) })
        }
        context.finderDataStore.edit { it[Keys.BOOKMARKS_JSON] = arr.toString() }
    }

    suspend fun setFileTag(path: String, tagColor: TagColor?) {
        context.finderDataStore.edit { prefs ->
            val current = parseTags(prefs[Keys.TAGS_JSON] ?: "{}").toMutableMap()
            if (tagColor == null) current.remove(path) else current[path] = tagColor
            val obj = JSONObject()
            current.forEach { (k, v) -> obj.put(k, v.name) }
            prefs[Keys.TAGS_JSON] = obj.toString()
        }
    }

    suspend fun recordRecentPath(path: String) {
        context.finderDataStore.edit { prefs ->
            val existing = runCatching {
                val arr = JSONArray(prefs[Keys.RECENTS_JSON] ?: "[]")
                (0 until arr.length()).map { arr.getString(it) }
            }.getOrDefault(emptyList())
            val next = (listOf(path) + existing.filterNot { it == path }).take(50)
            val out = JSONArray()
            next.forEach { out.put(it) }
            prefs[Keys.RECENTS_JSON] = out.toString()
        }
    }

    private fun readFromPrefs(prefs: Preferences): AppSettings = AppSettings(
        themeMode = runCatching { ThemeMode.valueOf(prefs[Keys.THEME_MODE] ?: ThemeMode.SYSTEM.name) }.getOrDefault(ThemeMode.SYSTEM),
        accentColorHex = prefs[Keys.ACCENT_COLOR] ?: AccentPreset.MAC_BLUE.hex,
        defaultViewMode = runCatching { ViewMode.valueOf(prefs[Keys.VIEW_MODE] ?: ViewMode.LIST.name) }.getOrDefault(ViewMode.LIST),
        folderIconScale = (prefs[Keys.FOLDER_ICON_SCALE] ?: 1.0f).coerceIn(0.65f, 1.85f),
        dualPaneDefault = prefs[Keys.DUAL_PANE_DEFAULT] ?: false,
        defaultSortField = runCatching { SortField.valueOf(prefs[Keys.SORT_FIELD] ?: SortField.NAME.name) }.getOrDefault(SortField.NAME),
        defaultSortOrder = runCatching { SortOrder.valueOf(prefs[Keys.SORT_ORDER] ?: SortOrder.ASCENDING.name) }.getOrDefault(SortOrder.ASCENDING),
        showHiddenFiles = prefs[Keys.SHOW_HIDDEN] ?: false,
        showSelectionCheckboxes = prefs[Keys.SHOW_SELECTION_CHECKBOXES] ?: true,
        confirmBeforeDelete = prefs[Keys.CONFIRM_DELETE] ?: true,
        useRecycleBin = prefs[Keys.USE_RECYCLE_BIN] ?: true,
        recycleBinRetentionDays = prefs[Keys.RECYCLE_RETENTION_DAYS] ?: 30,
        rootExplorerEnabled = prefs[Keys.ROOT_EXPLORER] ?: false,
        shizukuEnabled = prefs[Keys.SHIZUKU_ENABLED] ?: false,
        ftpPort = prefs[Keys.FTP_PORT] ?: 2121,
        ftpUsername = prefs[Keys.FTP_USER] ?: "finderx",
        ftpPassword = prefs[Keys.FTP_PASS] ?: "finderx",
        ftpAnonymous = prefs[Keys.FTP_ANON] ?: false,
        ftpReadOnly = prefs[Keys.FTP_RO] ?: false,
        ftpRootPath = prefs[Keys.FTP_ROOT]?.ifBlank { defaultRoot } ?: defaultRoot,
        ftpEnableFtps = prefs[Keys.FTP_ENABLE_FTPS] ?: false,
        ftpRequireTls = prefs[Keys.FTP_REQUIRE_TLS] ?: false,
        ftpPassivePortStart = (prefs[Keys.FTP_PASSIVE_START] ?: 50000).coerceIn(1024, 65535),
        ftpPassivePortEnd = (prefs[Keys.FTP_PASSIVE_END] ?: 50100).coerceIn(1024, 65535),
        ftpMaxConnections = (prefs[Keys.FTP_MAX_CONN] ?: 5).coerceIn(1, 32),
        ftpIdleTimeoutSeconds = (prefs[Keys.FTP_IDLE_TIMEOUT] ?: 300).coerceIn(30, 3600),
        ftpIpAllowList = prefs[Keys.FTP_IP_ALLOW_LIST] ?: "",
        webFsPort = prefs[Keys.WEBFS_PORT] ?: 8080,
        webFsRequireAuth = prefs[Keys.WEBFS_AUTH] ?: false,
        webFsUsername = prefs[Keys.WEBFS_USER] ?: "finderx",
        webFsPassword = prefs[Keys.WEBFS_PASS] ?: "finderx",
        webFsReadOnly = prefs[Keys.WEBFS_RO] ?: false,
        webFsRootPath = prefs[Keys.WEBFS_ROOT]?.ifBlank { defaultRoot } ?: defaultRoot,
        lastLeftPanePath = prefs[Keys.LAST_LEFT_PATH]?.ifBlank { defaultRoot } ?: defaultRoot,
        lastRightPanePath = prefs[Keys.LAST_RIGHT_PATH]?.ifBlank { "$defaultRoot/Download" } ?: "$defaultRoot/Download",
        languageTag = prefs[Keys.LANGUAGE_TAG] ?: "system"
    )

    private fun defaultBookmarks(): List<BookmarkItem> {
        val root = defaultRoot
        return listOf(
            BookmarkItem("downloads", "Downloads", "$root/Download"),
            BookmarkItem("documents", "Documents", "$root/Documents"),
            BookmarkItem("pictures", "Pictures", "$root/Pictures"),
            BookmarkItem("dcim", "Camera", "$root/DCIM"),
            BookmarkItem("music", "Music", "$root/Music"),
            BookmarkItem("movies", "Movies", "$root/Movies")
        )
    }

    private fun parseBookmarks(raw: String): List<BookmarkItem> = runCatching {
        val arr = JSONArray(raw)
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            BookmarkItem(o.getString("id"), o.getString("label"), o.getString("path"))
        }
    }.getOrElse { defaultBookmarks() }

    private fun parseTags(raw: String): Map<String, TagColor> = runCatching {
        val obj = JSONObject(raw)
        val result = mutableMapOf<String, TagColor>()
        val keys = obj.keys()
        while (keys.hasNext()) {
            val path = keys.next()
            runCatching { TagColor.valueOf(obj.getString(path)) }.getOrNull()?.let { result[path] = it }
        }
        result
    }.getOrDefault(emptyMap())
}
