package com.finderx.app.data.tools

import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipException
import java.util.zip.ZipFile

data class BundleValidationLimits(
    val maxTotalExtractedBytes: Long = 1_536L * 1024L * 1024L, // 1.5 GiB
    val maxEntryCount: Int = 16_384,
    val maxApkEntryCount: Int = 128,
    val maxCompressionRatio: Double = 120.0
)

sealed class BundleValidationResult {
    data class Valid(
        val isSplitBundle: Boolean,
        val apkEntries: List<String>,
        val totalUncompressedBytes: Long,
        val baseApkEntryName: String?
    ) : BundleValidationResult()

    data class Invalid(val reason: String) : BundleValidationResult()
}

enum class SignatureComparisonStatus(val label: String) {
    NEW_INSTALL("New install"),
    MATCH("Matches installed app"),
    MISMATCH("Signature mismatch"),
    UNKNOWN("Unverified signature")
}

enum class VersionChangeType(val label: String) {
    NEW_INSTALL("New install"),
    UPGRADE("Update"),
    SAME_VERSION("Reinstall (same version)"),
    DOWNGRADE("Downgrade")
}

data class InstalledPackageSnapshot(
    val packageName: String,
    val versionName: String,
    val versionCode: Long,
    val signingCertSha256: Set<String>
)

data class SignatureAndVersionAssessment(
    val signatureStatus: SignatureComparisonStatus,
    val versionChange: VersionChangeType,
    val installedVersionName: String?,
    val installedVersionCode: Long?,
    val installedCertSha256: Set<String>,
    val incomingCertSha256: Set<String>,
    val requiresSignatureMismatchConfirmation: Boolean
)

data class ClassifiedPermission(
    val permissionName: String,
    val shortLabel: String,
    val isDangerous: Boolean,
    val riskSummary: String
)

object ApkSafetyValidator {

    private val DANGEROUS_PERMISSIONS: Map<String, Pair<String, String>> = mapOf(
        "android.permission.CAMERA" to ("Camera" to "Can take photos and record video"),
        "android.permission.RECORD_AUDIO" to ("Microphone" to "Can record audio"),
        "android.permission.ACCESS_FINE_LOCATION" to ("Precise Location" to "Can read exact GPS location"),
        "android.permission.ACCESS_COARSE_LOCATION" to ("Approximate Location" to "Can read rough network location"),
        "android.permission.ACCESS_BACKGROUND_LOCATION" to ("Background Location" to "Can track location while closed"),
        "android.permission.READ_EXTERNAL_STORAGE" to ("Read Storage" to "Can read files on shared storage"),
        "android.permission.WRITE_EXTERNAL_STORAGE" to ("Write Storage" to "Can modify or delete shared files"),
        "android.permission.MANAGE_EXTERNAL_STORAGE" to ("All Files Access" to "Full read/write access to device storage"),
        "android.permission.READ_MEDIA_IMAGES" to ("Photos & Images" to "Can read your photos"),
        "android.permission.READ_MEDIA_VIDEO" to ("Videos" to "Can read your videos"),
        "android.permission.READ_MEDIA_AUDIO" to ("Audio & Music" to "Can read your audio files"),
        "android.permission.READ_CONTACTS" to ("Read Contacts" to "Can access your address book"),
        "android.permission.WRITE_CONTACTS" to ("Modify Contacts" to "Can edit or delete contacts"),
        "android.permission.GET_ACCOUNTS" to ("Device Accounts" to "Can see accounts registered on this device"),
        "android.permission.READ_SMS" to ("Read SMS" to "Can read text messages"),
        "android.permission.SEND_SMS" to ("Send SMS" to "Can send text messages that may cost money"),
        "android.permission.RECEIVE_SMS" to ("Receive SMS" to "Can intercept incoming text messages"),
        "android.permission.READ_CALL_LOG" to ("Read Call Log" to "Can inspect call history"),
        "android.permission.WRITE_CALL_LOG" to ("Modify Call Log" to "Can alter call history"),
        "android.permission.CALL_PHONE" to ("Make Calls" to "Can dial phone numbers directly"),
        "android.permission.READ_PHONE_STATE" to ("Phone Identity" to "Can read device/SIM state"),
        "android.permission.READ_PHONE_NUMBERS" to ("Phone Numbers" to "Can read device phone numbers"),
        "android.permission.READ_CALENDAR" to ("Read Calendar" to "Can read calendar events"),
        "android.permission.WRITE_CALENDAR" to ("Modify Calendar" to "Can edit calendar events"),
        "android.permission.BODY_SENSORS" to ("Body Sensors" to "Can read heart-rate or biometric sensors"),
        "android.permission.ACTIVITY_RECOGNITION" to ("Physical Activity" to "Can detect walking, driving, or workouts"),
        "android.permission.BLUETOOTH_CONNECT" to ("Bluetooth Devices" to "Can connect to paired Bluetooth devices"),
        "android.permission.BLUETOOTH_SCAN" to ("Bluetooth Scan" to "Can discover nearby Bluetooth devices"),
        "android.permission.NEARBY_WIFI_DEVICES" to ("Nearby Wi-Fi Devices" to "Can discover nearby local devices"),
        "android.permission.POST_NOTIFICATIONS" to ("Notifications" to "Can post notifications"),
        "android.permission.REQUEST_INSTALL_PACKAGES" to ("Install Apps" to "Can request installation of other APKs"),
        "android.permission.REQUEST_DELETE_PACKAGES" to ("Uninstall Apps" to "Can request removal of installed apps"),
        "android.permission.SYSTEM_ALERT_WINDOW" to ("Draw Over Other Apps" to "Can display overlays on top of other screens"),
        "android.permission.WRITE_SETTINGS" to ("Modify System Settings" to "Can change device settings"),
        "android.permission.PACKAGE_USAGE_STATS" to ("Usage Access" to "Can monitor which apps you use"),
        "android.permission.QUERY_ALL_PACKAGES" to ("List Installed Apps" to "Can inspect all apps installed on device"),
        "android.permission.BIND_ACCESSIBILITY_SERVICE" to ("Accessibility Service" to "Can inspect screen content and perform actions"),
        "android.permission.BIND_DEVICE_ADMIN" to ("Device Admin" to "Requests elevated device administration privileges")
    )

    fun sha256Hex(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buf)
                if (read <= 0) break
                digest.update(buf, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    fun sha256Fingerprint(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString(":") { "%02X".format(it) }
    }

    fun normalizeFingerprint(fingerprint: String): String {
        return fingerprint.trim().uppercase(Locale.ROOT).replace(" ", "")
    }

    fun isSafeZipEntryPath(entryName: String): Boolean {
        if (entryName.isBlank()) return false
        if (entryName.contains('\u0000')) return false
        if (entryName.startsWith("/") || entryName.startsWith("\\")) return false
        if (entryName.contains('\\')) return false
        val segments = entryName.split('/')
        if (segments.any { it == ".." }) return false
        val firstSeg = segments.firstOrNull().orEmpty()
        if (firstSeg.contains(':')) return false
        return true
    }

    fun validatePackageBundle(
        file: File,
        limits: BundleValidationLimits = BundleValidationLimits()
    ): BundleValidationResult {
        if (!file.exists() || !file.isFile) {
            return BundleValidationResult.Invalid("Package file does not exist")
        }
        if (file.length() < 22L) {
            return BundleValidationResult.Invalid("File is too small to be a valid APK or bundle")
        }
        val header = ByteArray(4)
        val readHeader = runCatching {
            FileInputStream(file).use { it.read(header) }
        }.getOrDefault(-1)
        if (readHeader != 4 ||
            header[0] != 0x50.toByte() ||
            header[1] != 0x4B.toByte() ||
            header[2] != 0x03.toByte() ||
            header[3] != 0x04.toByte()
        ) {
            return BundleValidationResult.Invalid("Invalid ZIP header — file is corrupted or not an APK/bundle")
        }

        val ext = file.extension.lowercase(Locale.ROOT)
        val isSplitContainerExt = ext in setOf("apks", "xapk", "apkm")

        return try {
            ZipFile(file).use { zip ->
                val entries = zip.entries()
                var entryCount = 0
                var totalUncompressed = 0L
                var hasAndroidManifest = false
                val apkEntries = mutableListOf<Pair<String, Long>>()

                while (entries.hasMoreElements()) {
                    val entry = entries.nextElement()
                    entryCount++
                    if (entryCount > limits.maxEntryCount) {
                        return BundleValidationResult.Invalid(
                            "Archive contains too many entries (limit: ${limits.maxEntryCount})"
                        )
                    }
                    if (!isSafeZipEntryPath(entry.name)) {
                        return BundleValidationResult.Invalid(
                            "Blocked unsafe archive path (Zip-Slip detected): ${entry.name}"
                        )
                    }
                    val size = entry.size
                    if (size < 0L) {
                        return BundleValidationResult.Invalid(
                            "Archive entry has invalid negative length: ${entry.name}"
                        )
                    }
                    if (size > limits.maxTotalExtractedBytes ||
                        totalUncompressed > limits.maxTotalExtractedBytes - size
                    ) {
                        return BundleValidationResult.Invalid(
                            "Archive extracted size exceeds safety limit (${limits.maxTotalExtractedBytes / (1024L * 1024L)} MB)"
                        )
                    }
                    totalUncompressed += size

                    val compressed = entry.compressedSize
                    if (size > 10L * 1024L * 1024L && compressed > 0L) {
                        val ratio = size.toDouble() / compressed.toDouble()
                        if (ratio > limits.maxCompressionRatio) {
                            return BundleValidationResult.Invalid(
                                "Suspicious compression ratio (${ratio.toInt()}x) in ${entry.name}"
                            )
                        }
                    }

                    if (!entry.isDirectory) {
                        if (entry.name == "AndroidManifest.xml") {
                            hasAndroidManifest = true
                        }
                        if (entry.name.lowercase(Locale.ROOT).endsWith(".apk")) {
                            apkEntries += entry.name to size
                        }
                    }
                }

                if (entryCount == 0) {
                    return BundleValidationResult.Invalid("Archive is empty")
                }

                if (isSplitContainerExt) {
                    if (apkEntries.isEmpty()) {
                        return BundleValidationResult.Invalid("Split bundle contains no .apk entries")
                    }
                    if (apkEntries.size > limits.maxApkEntryCount) {
                        return BundleValidationResult.Invalid(
                            "Split bundle contains too many APK files (${apkEntries.size} > ${limits.maxApkEntryCount})"
                        )
                    }
                    val baseEntry = selectBaseApkEntry(apkEntries)
                    BundleValidationResult.Valid(
                        isSplitBundle = true,
                        apkEntries = apkEntries.map { it.first },
                        totalUncompressedBytes = totalUncompressed,
                        baseApkEntryName = baseEntry
                    )
                } else {
                    if (!hasAndroidManifest) {
                        return BundleValidationResult.Invalid("Invalid APK: missing AndroidManifest.xml")
                    }
                    BundleValidationResult.Valid(
                        isSplitBundle = false,
                        apkEntries = listOf(file.name),
                        totalUncompressedBytes = totalUncompressed,
                        baseApkEntryName = null
                    )
                }
            }
        } catch (e: ZipException) {
            BundleValidationResult.Invalid("Invalid ZIP structure: ${e.message ?: "corrupted archive"}")
        } catch (e: IOException) {
            BundleValidationResult.Invalid("Unable to read package archive: ${e.message ?: "I/O error"}")
        } catch (e: IllegalArgumentException) {
            BundleValidationResult.Invalid("Malformed archive entry: ${e.message ?: "invalid encoding"}")
        }
    }

    fun selectBaseApkEntry(apkEntries: List<Pair<String, Long>>): String? {
        if (apkEntries.isEmpty()) return null
        val byLowerLeaf = apkEntries.map { (name, size) ->
            Triple(name, name.substringAfterLast('/').lowercase(Locale.ROOT), size)
        }
        byLowerLeaf.firstOrNull { it.second == "base.apk" }?.let { return it.first }
        byLowerLeaf.firstOrNull { it.second == "base-master.apk" }?.let { return it.first }
        byLowerLeaf.firstOrNull { it.second == "universal.apk" }?.let { return it.first }
        byLowerLeaf.firstOrNull { (_, leaf, _) ->
            !leaf.startsWith("split_config") && !leaf.startsWith("config.") && !leaf.startsWith("config-")
        }?.let { return it.first }
        return apkEntries.maxByOrNull { it.second }?.first ?: apkEntries.first().first
    }

    fun safeExtractEntryToFile(
        zip: ZipFile,
        entry: ZipEntry,
        targetDir: File,
        outputFileName: String? = null,
        maxBytes: Long
    ): File {
        require(isSafeZipEntryPath(entry.name)) { "Blocked unsafe archive path: ${entry.name}" }
        if (!targetDir.exists()) targetDir.mkdirs()
        val targetDirCanonical = targetDir.canonicalFile
        val leafName = (outputFileName ?: entry.name.substringAfterLast('/'))
            .replace('/', '_')
            .replace('\\', '_')
            .ifBlank { "extracted_entry.apk" }
        val outFile = File(targetDirCanonical, leafName)
        val prefix = if (targetDirCanonical.canonicalPath.endsWith(File.separator)) {
            targetDirCanonical.canonicalPath
        } else {
            targetDirCanonical.canonicalPath + File.separator
        }
        require(outFile.canonicalPath.startsWith(prefix)) {
            "Blocked path traversal outside target directory: ${entry.name}"
        }

        var copiedBytes = 0L
        try {
            zip.getInputStream(entry).use { input ->
                FileOutputStream(outFile).use { output ->
                    val buffer = ByteArray(32 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        copiedBytes += read
                        if (copiedBytes > maxBytes) {
                            throw IllegalArgumentException(
                                "Extracted size exceeded safety cap (${maxBytes / (1024L * 1024L)} MB)"
                            )
                        }
                        output.write(buffer, 0, read)
                    }
                }
            }
            return outFile
        } catch (e: Exception) {
            runCatching { outFile.delete() }
            throw e
        }
    }

    fun compareSignaturesAndVersion(
        installed: InstalledPackageSnapshot?,
        incomingVersionCode: Long,
        incomingCertSha256: Set<String>
    ): SignatureAndVersionAssessment {
        val normIncoming = incomingCertSha256.map(::normalizeFingerprint).filter { it.isNotBlank() }.toSet()
        if (installed == null) {
            return SignatureAndVersionAssessment(
                signatureStatus = if (normIncoming.isEmpty()) SignatureComparisonStatus.UNKNOWN else SignatureComparisonStatus.NEW_INSTALL,
                versionChange = VersionChangeType.NEW_INSTALL,
                installedVersionName = null,
                installedVersionCode = null,
                installedCertSha256 = emptySet(),
                incomingCertSha256 = normIncoming,
                requiresSignatureMismatchConfirmation = false
            )
        }

        val normInstalled = installed.signingCertSha256.map(::normalizeFingerprint).filter { it.isNotBlank() }.toSet()
        val versionChange = when {
            incomingVersionCode > installed.versionCode -> VersionChangeType.UPGRADE
            incomingVersionCode == installed.versionCode -> VersionChangeType.SAME_VERSION
            else -> VersionChangeType.DOWNGRADE
        }
        val sigStatus = when {
            normInstalled.isEmpty() || normIncoming.isEmpty() -> SignatureComparisonStatus.UNKNOWN
            normInstalled.intersect(normIncoming).isNotEmpty() -> SignatureComparisonStatus.MATCH
            else -> SignatureComparisonStatus.MISMATCH
        }
        val requiresConfirm = sigStatus == SignatureComparisonStatus.MISMATCH ||
            sigStatus == SignatureComparisonStatus.UNKNOWN

        return SignatureAndVersionAssessment(
            signatureStatus = sigStatus,
            versionChange = versionChange,
            installedVersionName = installed.versionName,
            installedVersionCode = installed.versionCode,
            installedCertSha256 = normInstalled,
            incomingCertSha256 = normIncoming,
            requiresSignatureMismatchConfirmation = requiresConfirm
        )
    }

    fun classifyPermission(permissionName: String): ClassifiedPermission {
        val match = DANGEROUS_PERMISSIONS[permissionName]
        if (match != null) {
            return ClassifiedPermission(
                permissionName = permissionName,
                shortLabel = match.first,
                isDangerous = true,
                riskSummary = match.second
            )
        }
        val shortName = permissionName
            .substringAfterLast('.')
            .replace('_', ' ')
            .lowercase(Locale.ROOT)
            .replaceFirstChar { it.uppercase(Locale.ROOT) }
        return ClassifiedPermission(
            permissionName = permissionName,
            shortLabel = shortName,
            isDangerous = false,
            riskSummary = ""
        )
    }

    fun classifyPermissions(permissions: Collection<String>): List<ClassifiedPermission> {
        return permissions
            .distinct()
            .map(::classifyPermission)
            .sortedWith(compareByDescending<ClassifiedPermission> { it.isDangerous }.thenBy { it.shortLabel })
    }

    fun shouldRequireReviewScreen(
        isTrustedPairedSender: Boolean,
        validation: BundleValidationResult,
        assessment: SignatureAndVersionAssessment,
        isMinSdkUnsupported: Boolean
    ): Boolean {
        if (validation is BundleValidationResult.Invalid) return true
        // Never bypass confirmation when the signing certificate differs or cannot be verified on an update
        if (assessment.requiresSignatureMismatchConfirmation) return true
        // Always show review on downgrade or incompatible minSdk
        if (assessment.versionChange == VersionChangeType.DOWNGRADE) return true
        if (isMinSdkUnsupported) return true
        return !isTrustedPairedSender
    }
}
