package com.finderx.app.data.preferences

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.finderx.app.data.model.NetworkProtocol
import com.finderx.app.data.model.SavedServer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

class SecureCredentialStore(context: Context) {

    private val prefs: SharedPreferences = createEncryptedPrefs(context)
    private val _servers = MutableStateFlow(loadServers())
    val servers: StateFlow<List<SavedServer>> = _servers.asStateFlow()

    private fun createEncryptedPrefs(context: Context): SharedPreferences = try {
        val masterKey = MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build()
        EncryptedSharedPreferences.create(
            context, PREFS_NAME, masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    } catch (_: Exception) {
        context.getSharedPreferences(PREFS_NAME + "_fallback", Context.MODE_PRIVATE)
    }

    fun saveServer(server: SavedServer) {
        val updated = _servers.value.filterNot { it.id == server.id } + server
        persistServers(updated)
        _servers.value = updated
    }

    fun deleteServer(serverId: String) {
        val updated = _servers.value.filterNot { it.id == serverId }
        persistServers(updated)
        _servers.value = updated
    }

    fun getVaultPinHash(): String? = prefs.getString(KEY_VAULT_PIN_HASH, null)
    fun getVaultPinSalt(): String? = prefs.getString(KEY_VAULT_PIN_SALT, null)
    fun saveVaultPin(hashBase64: String, saltBase64: String) {
        prefs.edit().putString(KEY_VAULT_PIN_HASH, hashBase64).putString(KEY_VAULT_PIN_SALT, saltBase64).apply()
    }

    fun getVaultMasterKeyBase64(): String? = prefs.getString(KEY_VAULT_MASTER_KEY, null)
    fun saveVaultMasterKeyBase64(keyBase64: String) {
        prefs.edit().putString(KEY_VAULT_MASTER_KEY, keyBase64).apply()
    }

    private fun persistServers(servers: List<SavedServer>) {
        val arr = JSONArray()
        servers.forEach { s ->
            arr.put(JSONObject().apply {
                put("id", s.id); put("displayName", s.displayName); put("protocol", s.protocol.name)
                put("host", s.host); put("port", s.port); put("username", s.username)
                put("password", s.password); put("basePath", s.basePath)
                put("smbDomain", s.smbDomain); put("useHttps", s.useHttps)
            })
        }
        prefs.edit().putString(KEY_SERVERS, arr.toString()).apply()
    }

    private fun loadServers(): List<SavedServer> {
        val raw = prefs.getString(KEY_SERVERS, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                SavedServer(
                    id = o.getString("id"), displayName = o.getString("displayName"),
                    protocol = NetworkProtocol.valueOf(o.getString("protocol")),
                    host = o.getString("host"), port = o.getInt("port"),
                    username = o.optString("username", ""), password = o.optString("password", ""),
                    basePath = o.optString("basePath", "/"), smbDomain = o.optString("smbDomain", ""),
                    useHttps = o.optBoolean("useHttps", false)
                )
            }
        }.getOrDefault(emptyList())
    }

    companion object {
        private const val PREFS_NAME = "finderx_secure_credentials"
        private const val KEY_SERVERS = "saved_network_servers"
        private const val KEY_VAULT_PIN_HASH = "vault_pin_hash"
        private const val KEY_VAULT_PIN_SALT = "vault_pin_salt"
        private const val KEY_VAULT_MASTER_KEY = "vault_master_key_b64"
    }
}
