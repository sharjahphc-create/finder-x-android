package com.finderx.app.data.tools

import android.content.Context
import android.util.Base64
import android.webkit.MimeTypeMap
import com.finderx.app.data.model.VaultEntry
import com.finderx.app.data.preferences.SecureCredentialStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.SecureRandom
import java.util.Locale
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.CipherInputStream
import javax.crypto.CipherOutputStream
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

class SecureVaultEngine(private val context: Context, private val credentialStore: SecureCredentialStore) {

    private val vaultDir: File get() = File(context.filesDir, "secure_vault").apply { mkdirs() }
    private val manifestFile: File get() = File(vaultDir, "vault_index.json")

    fun isPinConfigured(): Boolean = credentialStore.getVaultPinHash() != null

    fun setupPin(pin: String) {
        require(pin.length >= 4) { "PIN must be at least 4 digits" }
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        credentialStore.saveVaultPin(Base64.encodeToString(derivePinHash(pin, salt), Base64.NO_WRAP), Base64.encodeToString(salt, Base64.NO_WRAP))
        ensureMasterKey()
    }

    fun verifyPin(pin: String): Boolean {
        val hash = credentialStore.getVaultPinHash() ?: return false
        val salt = credentialStore.getVaultPinSalt() ?: return false
        return Base64.encodeToString(derivePinHash(pin, Base64.decode(salt, Base64.NO_WRAP)), Base64.NO_WRAP) == hash
    }

    suspend fun listEntries(): List<VaultEntry> = withContext(Dispatchers.IO) {
        loadManifest().filter { File(it.encryptedFilePath).exists() }.sortedByDescending { it.addedAtMs }
    }

    suspend fun importFile(sourceFile: File, deleteOriginal: Boolean = false): Result<VaultEntry> = withContext(Dispatchers.IO) {
        runCatching {
            require(sourceFile.exists() && sourceFile.isFile) { "Source file not found" }
            val id = UUID.randomUUID().toString()
            val enc = File(vaultDir, "$id.fxvault")
            encryptFile(sourceFile, enc, ensureMasterKey())
            val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(sourceFile.extension.lowercase(Locale.ROOT)) ?: "application/octet-stream"
            val entry = VaultEntry(id, sourceFile.name, sourceFile.length(), mime, System.currentTimeMillis(), enc.absolutePath)
            saveManifest(listOf(entry) + loadManifest())
            if (deleteOriginal) sourceFile.delete()
            entry
        }
    }

    suspend fun exportEntry(entry: VaultEntry, destinationDir: File): Result<File> = withContext(Dispatchers.IO) {
        runCatching { destinationDir.mkdirs(); File(destinationDir, entry.originalName).also { decryptFile(File(entry.encryptedFilePath), it, ensureMasterKey()) } }
    }

    suspend fun decryptToTempForPreview(entry: VaultEntry): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val dir = File(context.cacheDir, "vault_preview").apply { mkdirs() }
            File(dir, entry.originalName).also { decryptFile(File(entry.encryptedFilePath), it, ensureMasterKey()) }
        }
    }

    suspend fun deleteEntry(entry: VaultEntry) = withContext(Dispatchers.IO) {
        File(entry.encryptedFilePath).delete()
        saveManifest(loadManifest().filterNot { it.id == entry.id })
    }

    fun clearPreviewCache() { File(context.cacheDir, "vault_preview").deleteRecursively() }

    private fun ensureMasterKey(): SecretKey {
        credentialStore.getVaultMasterKeyBase64()?.let { return SecretKeySpec(Base64.decode(it, Base64.NO_WRAP), "AES") }
        val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        credentialStore.saveVaultMasterKeyBase64(Base64.encodeToString(key.encoded, Base64.NO_WRAP))
        return key
    }

    private fun encryptFile(inputFile: File, outputFile: File, key: SecretKey) {
        val iv = ByteArray(12).also { SecureRandom().nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, iv)) }
        FileOutputStream(outputFile).use { fos -> fos.write(iv); CipherOutputStream(fos, cipher).use { cos -> FileInputStream(inputFile).use { it.copyTo(cos, 64 * 1024) } } }
    }

    private fun decryptFile(encryptedFile: File, outputFile: File, key: SecretKey) {
        FileInputStream(encryptedFile).use { fis ->
            val iv = ByteArray(12); require(fis.read(iv) == 12) { "Corrupt vault header" }
            val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv)) }
            CipherInputStream(fis, cipher).use { cis -> FileOutputStream(outputFile).use { cis.copyTo(it, 64 * 1024) } }
        }
    }

    private fun derivePinHash(pin: String, salt: ByteArray): ByteArray =
        SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(PBEKeySpec(pin.toCharArray(), salt, 65_536, 256)).encoded

    private fun loadManifest(): List<VaultEntry> {
        if (!manifestFile.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(manifestFile.readText())
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                VaultEntry(o.getString("id"), o.getString("originalName"), o.getLong("originalSize"), o.getString("mimeType"), o.getLong("addedAtMs"), o.getString("encryptedFilePath"))
            }
        }.getOrDefault(emptyList())
    }

    private fun saveManifest(entries: List<VaultEntry>) {
        val arr = JSONArray()
        entries.forEach { e -> arr.put(JSONObject().apply { put("id", e.id); put("originalName", e.originalName); put("originalSize", e.originalSize); put("mimeType", e.mimeType); put("addedAtMs", e.addedAtMs); put("encryptedFilePath", e.encryptedFilePath) }) }
        manifestFile.writeText(arr.toString())
    }
}
