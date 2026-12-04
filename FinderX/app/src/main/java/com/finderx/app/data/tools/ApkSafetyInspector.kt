package com.finderx.app.data.tools

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.charset.StandardCharsets
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.util.Locale
import java.util.UUID
import java.util.zip.ZipFile

data class ApkSafetyReport(
    val file: File,
    val fileName: String,
    val fileSizeBytes: Long,
    val fileSha256: String,
    val isSplitBundle: Boolean,
    val splitApkCount: Int,
    val validationError: String? = null,
    val appName: String = fileName.substringBeforeLast('.'),
    val appIcon: Drawable? = null,
    val packageName: String = "",
    val versionName: String = "—",
    val versionCode: Long = 0L,
    val minSdk: Int = 0,
    val targetSdk: Int = 0,
    val deviceSdk: Int = Build.VERSION.SDK_INT,
    val isMinSdkUnsupported: Boolean = false,
    val permissions: List<ClassifiedPermission> = emptyList(),
    val dangerousPermissionCount: Int = 0,
    val signingCertSha256: List<String> = emptyList(),
    val signatureAssessment: SignatureAndVersionAssessment = SignatureAndVersionAssessment(
        signatureStatus = SignatureComparisonStatus.UNKNOWN,
        versionChange = VersionChangeType.NEW_INSTALL,
        installedVersionName = null,
        installedVersionCode = null,
        installedCertSha256 = emptySet(),
        incomingCertSha256 = emptySet(),
        requiresSignatureMismatchConfirmation = false
    ),
    val hasLeanbackSupport: Boolean = false,
    val leanbackNote: String = "",
    val usesPlayServices: Boolean = false,
    val deviceHasPlayServices: Boolean = false,
    val playServicesNote: String? = null
) {
    val isBlocked: Boolean get() = !validationError.isNullOrBlank()
}

class ApkSafetyInspector(private val context: Context) {

    suspend fun inspect(
        file: File,
        limits: BundleValidationLimits = BundleValidationLimits()
    ): ApkSafetyReport = withContext(Dispatchers.IO) {
        val fileSize = if (file.exists()) file.length() else 0L
        val fileSha256 = if (file.exists() && file.isFile) {
            runCatching { ApkSafetyValidator.sha256Hex(file) }.getOrDefault("")
        } else ""

        val validation = ApkSafetyValidator.validatePackageBundle(file, limits)
        if (validation is BundleValidationResult.Invalid) {
            return@withContext ApkSafetyReport(
                file = file,
                fileName = file.name,
                fileSizeBytes = fileSize,
                fileSha256 = fileSha256,
                isSplitBundle = file.extension.lowercase(Locale.ROOT) in setOf("apks", "xapk", "apkm"),
                splitApkCount = 0,
                validationError = validation.reason
            )
        }

        val valid = validation as BundleValidationResult.Valid
        var tempInspectDir: File? = null
        try {
            val apkToInspect: File = if (valid.isSplitBundle) {
                val baseEntryName = valid.baseApkEntryName
                    ?: return@withContext ApkSafetyReport(
                        file = file,
                        fileName = file.name,
                        fileSizeBytes = fileSize,
                        fileSha256 = fileSha256,
                        isSplitBundle = true,
                        splitApkCount = valid.apkEntries.size,
                        validationError = "Could not locate base APK inside split bundle"
                    )
                val stagingDir = File(context.cacheDir, "apk_inspect_${UUID.randomUUID()}").apply { mkdirs() }
                tempInspectDir = stagingDir
                val extractedBase = ZipFile(file).use { zip ->
                    val entry = zip.getEntry(baseEntryName)
                        ?: error("Missing base APK entry: $baseEntryName")
                    ApkSafetyValidator.safeExtractEntryToFile(
                        zip = zip,
                        entry = entry,
                        targetDir = stagingDir,
                        outputFileName = "base_inspect.apk",
                        maxBytes = limits.maxTotalExtractedBytes
                    )
                }
                val baseValidation = ApkSafetyValidator.validatePackageBundle(extractedBase, limits)
                if (baseValidation is BundleValidationResult.Invalid) {
                    return@withContext ApkSafetyReport(
                        file = file,
                        fileName = file.name,
                        fileSizeBytes = fileSize,
                        fileSha256 = fileSha256,
                        isSplitBundle = true,
                        splitApkCount = valid.apkEntries.size,
                        validationError = "Invalid base APK inside bundle: ${baseValidation.reason}"
                    )
                }
                extractedBase
            } else {
                file
            }

            inspectSingleApkFile(
                originalFile = file,
                apkFile = apkToInspect,
                fileSize = fileSize,
                fileSha256 = fileSha256,
                isSplitBundle = valid.isSplitBundle,
                splitApkCount = valid.apkEntries.size
            )
        } catch (e: Exception) {
            ApkSafetyReport(
                file = file,
                fileName = file.name,
                fileSizeBytes = fileSize,
                fileSha256 = fileSha256,
                isSplitBundle = valid.isSplitBundle,
                splitApkCount = valid.apkEntries.size,
                validationError = "Failed to inspect package: ${e.message ?: "corrupted APK"}"
            )
        } finally {
            runCatching { tempInspectDir?.deleteRecursively() }
        }
    }

    private fun inspectSingleApkFile(
        originalFile: File,
        apkFile: File,
        fileSize: Long,
        fileSha256: String,
        isSplitBundle: Boolean,
        splitApkCount: Int
    ): ApkSafetyReport {
        val pm = context.packageManager
        val baseFlags = PackageManager.GET_PERMISSIONS or
            PackageManager.GET_META_DATA or
            PackageManager.GET_CONFIGURATIONS or
            PackageManager.GET_ACTIVITIES

        val pkgInfo = getArchivePackageInfo(pm, apkFile.absolutePath, baseFlags)
            ?: return ApkSafetyReport(
                file = originalFile,
                fileName = originalFile.name,
                fileSizeBytes = fileSize,
                fileSha256 = fileSha256,
                isSplitBundle = isSplitBundle,
                splitApkCount = splitApkCount,
                validationError = "Android PackageManager could not parse this APK (corrupted or unsupported format)"
            )

        val appInfo = pkgInfo.applicationInfo
        if (appInfo != null) {
            appInfo.sourceDir = apkFile.absolutePath
            appInfo.publicSourceDir = apkFile.absolutePath
        }

        val appName = appInfo?.let { runCatching { pm.getApplicationLabel(it).toString() }.getOrNull() }
            ?.takeIf { it.isNotBlank() }
            ?: originalFile.nameWithoutExtension
        val appIcon = appInfo?.let { runCatching { pm.getApplicationIcon(it) }.getOrNull() }
        val packageName = pkgInfo.packageName.orEmpty()
        val versionName = pkgInfo.versionName?.takeIf { it.isNotBlank() } ?: "—"
        val versionCode = readVersionCode(pkgInfo)
        val minSdk = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) appInfo?.minSdkVersion ?: 0 else 0
        val targetSdk = appInfo?.targetSdkVersion ?: 0
        val deviceSdk = Build.VERSION.SDK_INT
        val isMinSdkUnsupported = minSdk > 0 && minSdk > deviceSdk

        val rawPermissions = pkgInfo.requestedPermissions?.toList().orEmpty()
        val classifiedPermissions = ApkSafetyValidator.classifyPermissions(rawPermissions)
        val dangerousCount = classifiedPermissions.count { it.isDangerous }

        val incomingCerts = extractSigningCertSha256(pkgInfo, apkFile)
        val installedSnapshot = queryInstalledSnapshot(pm, packageName)
        val signatureAssessment = ApkSafetyValidator.compareSignaturesAndVersion(
            installed = installedSnapshot,
            incomingVersionCode = versionCode,
            incomingCertSha256 = incomingCerts.toSet()
        )

        val manifestBytes = readManifestBytesBounded(apkFile, maxBytes = 2 * 1024 * 1024)
        val hasLeanbackFeature = pkgInfo.reqFeatures?.any {
            it.name == "android.software.leanback" || it.name == "android.hardware.type.television"
        } == true
        val hasTvBanner = (appInfo?.banner ?: 0) != 0 ||
            pkgInfo.activities?.any { it.banner != 0 } == true
        val hasLeanbackInManifest = manifestBytes != null && (
            containsBinaryXmlString(manifestBytes, "android.intent.category.LEANBACK_LAUNCHER") ||
                containsBinaryXmlString(manifestBytes, "android.software.leanback")
            )
        val hasLeanbackSupport = hasLeanbackFeature || hasTvBanner || hasLeanbackInManifest
        val leanbackNote = if (hasLeanbackSupport) {
            "Supports Android TV launcher (Leanback)"
        } else {
            "Phone/tablet app (no Android TV Leanback banner — may need sideload launcher or pointer)"
        }

        val hasGmsMetaData = appInfo?.metaData?.containsKey("com.google.android.gms.version") == true
        val hasGmsPermission = rawPermissions.any {
            it.startsWith("com.google.android.gms") || it.startsWith("com.google.android.c2dm")
        }
        val hasGmsManifestRef = manifestBytes != null && (
            containsBinaryXmlString(manifestBytes, "com.google.android.gms.version") ||
                containsBinaryXmlString(manifestBytes, "com.google.android.gms.common")
            )
        val usesPlayServices = hasGmsMetaData || hasGmsPermission || hasGmsManifestRef
        val deviceHasPlayServices = runCatching {
            pm.getPackageInfo("com.google.android.gms", 0)
            true
        }.getOrDefault(false)
        val playServicesNote = if (usesPlayServices) {
            if (deviceHasPlayServices) {
                "Uses Google Play Services (installed on this device)"
            } else {
                "Requires Google Play Services — not detected on this device; sign-in or push features may not work"
            }
        } else {
            null
        }

        return ApkSafetyReport(
            file = originalFile,
            fileName = originalFile.name,
            fileSizeBytes = fileSize,
            fileSha256 = fileSha256,
            isSplitBundle = isSplitBundle,
            splitApkCount = splitApkCount,
            validationError = null,
            appName = appName,
            appIcon = appIcon,
            packageName = packageName,
            versionName = versionName,
            versionCode = versionCode,
            minSdk = minSdk,
            targetSdk = targetSdk,
            deviceSdk = deviceSdk,
            isMinSdkUnsupported = isMinSdkUnsupported,
            permissions = classifiedPermissions,
            dangerousPermissionCount = dangerousCount,
            signingCertSha256 = incomingCerts,
            signatureAssessment = signatureAssessment,
            hasLeanbackSupport = hasLeanbackSupport,
            leanbackNote = leanbackNote,
            usesPlayServices = usesPlayServices,
            deviceHasPlayServices = deviceHasPlayServices,
            playServicesNote = playServicesNote
        )
    }

    @Suppress("DEPRECATION")
    private fun getArchivePackageInfo(pm: PackageManager, apkPath: String, baseFlags: Int): PackageInfo? {
        val sigFlag = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            PackageManager.GET_SIGNING_CERTIFICATES
        } else {
            PackageManager.GET_SIGNATURES
        }
        val primary = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageArchiveInfo(apkPath, PackageManager.PackageInfoFlags.of((baseFlags or sigFlag).toLong()))
            } else {
                pm.getPackageArchiveInfo(apkPath, baseFlags or sigFlag)
            }
        }.getOrNull()
        if (primary != null) return primary

        // Fallback without signature flag in case ROM rejects GET_SIGNING_CERTIFICATES on archive
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageArchiveInfo(apkPath, PackageManager.PackageInfoFlags.of(baseFlags.toLong()))
            } else {
                pm.getPackageArchiveInfo(apkPath, baseFlags)
            }
        }.getOrNull()
    }

    @Suppress("DEPRECATION")
    private fun queryInstalledSnapshot(pm: PackageManager, packageName: String): InstalledPackageSnapshot? {
        if (packageName.isBlank()) return null
        val sigFlag = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            PackageManager.GET_SIGNING_CERTIFICATES
        } else {
            PackageManager.GET_SIGNATURES
        }
        val info = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(sigFlag.toLong()))
            } else {
                pm.getPackageInfo(packageName, sigFlag)
            }
        }.getOrNull() ?: return null

        val sourceApk = info.applicationInfo?.sourceDir?.let { File(it) }?.takeIf { it.exists() }
        val certs = extractSigningCertSha256(info, sourceApk)
        return InstalledPackageSnapshot(
            packageName = info.packageName,
            versionName = info.versionName ?: "—",
            versionCode = readVersionCode(info),
            signingCertSha256 = certs.toSet()
        )
    }

    @Suppress("DEPRECATION")
    private fun readVersionCode(info: PackageInfo): Long {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info.longVersionCode
        } else {
            info.versionCode.toLong()
        }
    }

    @Suppress("DEPRECATION")
    private fun extractSigningCertSha256(pkgInfo: PackageInfo, apkFile: File?): List<String> {
        val fingerprints = linkedSetOf<String>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            pkgInfo.signingInfo?.let { si ->
                si.apkContentsSigners?.forEach { sig ->
                    fingerprints += ApkSafetyValidator.sha256Fingerprint(sig.toByteArray())
                }
                si.signingCertificateHistory?.forEach { sig ->
                    fingerprints += ApkSafetyValidator.sha256Fingerprint(sig.toByteArray())
                }
            }
        }
        if (fingerprints.isEmpty()) {
            pkgInfo.signatures?.forEach { sig ->
                fingerprints += ApkSafetyValidator.sha256Fingerprint(sig.toByteArray())
            }
        }
        // Fallback: query legacy GET_SIGNATURES on archive if GET_SIGNING_CERTIFICATES returned empty
        if (fingerprints.isEmpty() && apkFile != null && apkFile.exists()) {
            runCatching {
                val legacy = context.packageManager.getPackageArchiveInfo(
                    apkFile.absolutePath,
                    PackageManager.GET_SIGNATURES
                )
                legacy?.signatures?.forEach { sig ->
                    fingerprints += ApkSafetyValidator.sha256Fingerprint(sig.toByteArray())
                }
            }
        }
        // Final fallback: parse v1 META-INF/*.RSA / *.DSA / *.EC PKCS#7 certificate block
        if (fingerprints.isEmpty() && apkFile != null && apkFile.exists()) {
            runCatching {
                val cf = CertificateFactory.getInstance("X.509")
                ZipFile(apkFile).use { zip ->
                    val entries = zip.entries()
                    while (entries.hasMoreElements()) {
                        val entry = entries.nextElement()
                        val upper = entry.name.uppercase(Locale.ROOT)
                        if (!entry.isDirectory && upper.startsWith("META-INF/") &&
                            (upper.endsWith(".RSA") || upper.endsWith(".DSA") || upper.endsWith(".EC"))
                        ) {
                            zip.getInputStream(entry).use { inp ->
                                cf.generateCertificates(inp).forEach { cert ->
                                    if (cert is X509Certificate) {
                                        fingerprints += ApkSafetyValidator.sha256Fingerprint(cert.encoded)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        return fingerprints.toList()
    }

    private fun readManifestBytesBounded(apkFile: File, maxBytes: Int): ByteArray? {
        return runCatching {
            ZipFile(apkFile).use { zip ->
                val entry = zip.getEntry("AndroidManifest.xml") ?: return null
                zip.getInputStream(entry).use { inp ->
                    val out = ByteArrayOutputStream()
                    val buf = ByteArray(16 * 1024)
                    var total = 0
                    while (true) {
                        val read = inp.read(buf)
                        if (read <= 0) break
                        total += read
                        if (total > maxBytes) return null
                        out.write(buf, 0, read)
                    }
                    out.toByteArray()
                }
            }
        }.getOrNull()
    }

    private fun containsBinaryXmlString(haystack: ByteArray, needle: String): Boolean {
        val utf8 = needle.toByteArray(StandardCharsets.UTF_8)
        if (indexOfBytes(haystack, utf8) >= 0) return true
        val utf16Le = needle.toByteArray(StandardCharsets.UTF_16LE)
        return indexOfBytes(haystack, utf16Le) >= 0
    }

    private fun indexOfBytes(haystack: ByteArray, needle: ByteArray): Int {
        if (needle.isEmpty() || needle.size > haystack.size) return -1
        val limit = haystack.size - needle.size
        outer@ for (i in 0..limit) {
            for (j in needle.indices) {
                if (haystack[i + j] != needle[j]) continue@outer
            }
            return i
        }
        return -1
    }
}
