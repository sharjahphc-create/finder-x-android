package com.finderx.app.data.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

class ApkSafetyValidatorTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    // --- Signature & Version Comparison Tests ---

    @Test
    fun newInstallAssessesCorrectlyWithoutMismatch() {
        val cert = "AA:BB:CC:11:22:33"
        val assessment = ApkSafetyValidator.compareSignaturesAndVersion(
            installed = null,
            incomingVersionCode = 10L,
            incomingCertSha256 = setOf(cert)
        )
        assertEquals(SignatureComparisonStatus.NEW_INSTALL, assessment.signatureStatus)
        assertEquals(VersionChangeType.NEW_INSTALL, assessment.versionChange)
        assertFalse(assessment.requiresSignatureMismatchConfirmation)
    }

    @Test
    fun matchingSignatureUpgradeAllowsTrustedBypass() {
        val installed = InstalledPackageSnapshot(
            packageName = "com.example.player",
            versionName = "1.0",
            versionCode = 10L,
            signingCertSha256 = setOf("aa:bb:cc:dd")
        )
        val assessment = ApkSafetyValidator.compareSignaturesAndVersion(
            installed = installed,
            incomingVersionCode = 12L,
            incomingCertSha256 = setOf("  AA:BB:CC:DD ")
        )
        assertEquals(SignatureComparisonStatus.MATCH, assessment.signatureStatus)
        assertEquals(VersionChangeType.UPGRADE, assessment.versionChange)
        assertFalse(assessment.requiresSignatureMismatchConfirmation)

        val validBundle = BundleValidationResult.Valid(false, listOf("app.apk"), 1024L, null)
        assertFalse(
            ApkSafetyValidator.shouldRequireReviewScreen(
                isTrustedPairedSender = true,
                validation = validBundle,
                assessment = assessment,
                isMinSdkUnsupported = false
            )
        )
        assertTrue(
            ApkSafetyValidator.shouldRequireReviewScreen(
                isTrustedPairedSender = false,
                validation = validBundle,
                assessment = assessment,
                isMinSdkUnsupported = false
            )
        )
    }

    @Test
    fun signatureMismatchAlwaysRequiresConfirmationEvenForTrustedPhone() {
        val installed = InstalledPackageSnapshot(
            packageName = "com.example.player",
            versionName = "1.0",
            versionCode = 10L,
            signingCertSha256 = setOf("11:22:33:44")
        )
        val assessment = ApkSafetyValidator.compareSignaturesAndVersion(
            installed = installed,
            incomingVersionCode = 15L,
            incomingCertSha256 = setOf("99:88:77:66")
        )
        assertEquals(SignatureComparisonStatus.MISMATCH, assessment.signatureStatus)
        assertEquals(VersionChangeType.UPGRADE, assessment.versionChange)
        assertTrue(assessment.requiresSignatureMismatchConfirmation)

        val validBundle = BundleValidationResult.Valid(false, listOf("app.apk"), 1024L, null)
        assertTrue(
            ApkSafetyValidator.shouldRequireReviewScreen(
                isTrustedPairedSender = true,
                validation = validBundle,
                assessment = assessment,
                isMinSdkUnsupported = false
            )
        )
    }

    @Test
    fun keyRotationOverlapCountsAsSignatureMatch() {
        val installed = InstalledPackageSnapshot(
            packageName = "com.example.rotated",
            versionName = "2.0",
            versionCode = 20L,
            signingCertSha256 = setOf("AA:AA:AA:AA")
        )
        val assessment = ApkSafetyValidator.compareSignaturesAndVersion(
            installed = installed,
            incomingVersionCode = 21L,
            incomingCertSha256 = setOf("BB:BB:BB:BB", "AA:AA:AA:AA")
        )
        assertEquals(SignatureComparisonStatus.MATCH, assessment.signatureStatus)
        assertFalse(assessment.requiresSignatureMismatchConfirmation)
    }

    @Test
    fun downgradeAlwaysRequiresReviewEvenWhenSignatureMatchesAndSenderTrusted() {
        val installed = InstalledPackageSnapshot(
            packageName = "com.example.app",
            versionName = "3.0",
            versionCode = 30L,
            signingCertSha256 = setOf("AA:BB:CC")
        )
        val assessment = ApkSafetyValidator.compareSignaturesAndVersion(
            installed = installed,
            incomingVersionCode = 25L,
            incomingCertSha256 = setOf("AA:BB:CC")
        )
        assertEquals(SignatureComparisonStatus.MATCH, assessment.signatureStatus)
        assertEquals(VersionChangeType.DOWNGRADE, assessment.versionChange)

        val validBundle = BundleValidationResult.Valid(false, listOf("app.apk"), 1024L, null)
        assertTrue(
            ApkSafetyValidator.shouldRequireReviewScreen(
                isTrustedPairedSender = true,
                validation = validBundle,
                assessment = assessment,
                isMinSdkUnsupported = false
            )
        )
    }

    @Test
    fun unsupportedMinSdkAlwaysRequiresReview() {
        val assessment = ApkSafetyValidator.compareSignaturesAndVersion(
            installed = null,
            incomingVersionCode = 1L,
            incomingCertSha256 = setOf("AA:BB")
        )
        val validBundle = BundleValidationResult.Valid(false, listOf("app.apk"), 1024L, null)
        assertTrue(
            ApkSafetyValidator.shouldRequireReviewScreen(
                isTrustedPairedSender = true,
                validation = validBundle,
                assessment = assessment,
                isMinSdkUnsupported = true
            )
        )
    }

    // --- Bundle & ZIP Safety Validation Tests ---

    @Test
    fun validSingleApkPassesValidation() {
        val apk = createZipFile(
            "sample.apk",
            mapOf(
                "AndroidManifest.xml" to "binary-manifest-placeholder".toByteArray(),
                "classes.dex" to ByteArray(256) { 0x42 }
            )
        )
        val result = ApkSafetyValidator.validatePackageBundle(apk)
        assertTrue("Expected Valid, got $result", result is BundleValidationResult.Valid)
        val valid = result as BundleValidationResult.Valid
        assertFalse(valid.isSplitBundle)
        assertEquals(listOf("sample.apk"), valid.apkEntries)
    }

    @Test
    fun validSplitBundleSelectsBaseApk() {
        val apks = createZipFile(
            "player.apks",
            mapOf(
                "split_config.arm64_v8a.apk" to ByteArray(512) { 1 },
                "base.apk" to ByteArray(1024) { 2 },
                "split_config.en.apk" to ByteArray(128) { 3 }
            )
        )
        val result = ApkSafetyValidator.validatePackageBundle(apks)
        assertTrue("Expected Valid, got $result", result is BundleValidationResult.Valid)
        val valid = result as BundleValidationResult.Valid
        assertTrue(valid.isSplitBundle)
        assertEquals(3, valid.apkEntries.size)
        assertEquals("base.apk", valid.baseApkEntryName)
    }

    @Test
    fun corruptNonZipFileIsRejected() {
        val badFile = File(tempFolder.root, "not_an_apk.apk")
        badFile.writeText("This is definitely not a ZIP or APK archive.")
        val result = ApkSafetyValidator.validatePackageBundle(badFile)
        assertTrue(result is BundleValidationResult.Invalid)
    }

    @Test
    fun apkMissingManifestIsRejected() {
        val apk = createZipFile(
            "no_manifest.apk",
            mapOf("classes.dex" to ByteArray(64) { 1 })
        )
        val result = ApkSafetyValidator.validatePackageBundle(apk)
        assertTrue(result is BundleValidationResult.Invalid)
        assertTrue((result as BundleValidationResult.Invalid).reason.contains("AndroidManifest.xml"))
    }

    @Test
    fun splitBundleWithoutApksIsRejected() {
        val apks = createZipFile(
            "empty_bundle.apks",
            mapOf("manifest.json" to "{}".toByteArray())
        )
        val result = ApkSafetyValidator.validatePackageBundle(apks)
        assertTrue(result is BundleValidationResult.Invalid)
    }

    @Test
    fun zipSlipEntriesAreRejected() {
        assertFalse(ApkSafetyValidator.isSafeZipEntryPath("../evil.apk"))
        assertFalse(ApkSafetyValidator.isSafeZipEntryPath("splits/../../evil.apk"))
        assertFalse(ApkSafetyValidator.isSafeZipEntryPath("/etc/passwd.apk"))
        assertFalse(ApkSafetyValidator.isSafeZipEntryPath("..\\evil.apk"))
        assertFalse(ApkSafetyValidator.isSafeZipEntryPath("C:/evil.apk"))
        assertTrue(ApkSafetyValidator.isSafeZipEntryPath("splits/base.apk"))

        val evilBundle = createZipFile(
            "evil.apks",
            mapOf(
                "base.apk" to ByteArray(128) { 1 },
                "../escape.apk" to ByteArray(64) { 2 }
            )
        )
        val result = ApkSafetyValidator.validatePackageBundle(evilBundle)
        assertTrue("Zip-Slip must be rejected", result is BundleValidationResult.Invalid)
        assertTrue((result as BundleValidationResult.Invalid).reason.contains("Zip-Slip"))
    }

    @Test
    fun extractedSizeCapIsEnforcedInValidationAndStreamingExtraction() {
        val bundle = createZipFile(
            "oversized.apks",
            mapOf(
                "base.apk" to ByteArray(8 * 1024) { 7 },
                "split.apk" to ByteArray(8 * 1024) { 8 }
            )
        )
        val strictLimits = BundleValidationLimits(maxTotalExtractedBytes = 10 * 1024L)
        val result = ApkSafetyValidator.validatePackageBundle(bundle, strictLimits)
        assertTrue("Oversized archive must fail validation", result is BundleValidationResult.Invalid)

        val extractDir = tempFolder.newFolder("extract_cap_test")
        var threw = false
        ZipFile(bundle).use { zip ->
            val entry = zip.getEntry("base.apk")
            try {
                ApkSafetyValidator.safeExtractEntryToFile(
                    zip = zip,
                    entry = entry,
                    targetDir = extractDir,
                    outputFileName = "base.apk",
                    maxBytes = 4 * 1024L
                )
            } catch (_: IllegalArgumentException) {
                threw = true
            }
        }
        assertTrue("Streaming extraction must abort when byte cap is exceeded", threw)
        assertFalse("Partial file must be deleted on abort", File(extractDir, "base.apk").exists())
    }

    @Test
    fun maxEntryCountLimitIsEnforced() {
        val entries = (1..12).associate { "entry_$it.txt" to "hi".toByteArray() } +
            ("AndroidManifest.xml" to "m".toByteArray())
        val apk = createZipFile("many.apk", entries)
        val result = ApkSafetyValidator.validatePackageBundle(
            apk,
            BundleValidationLimits(maxEntryCount = 5)
        )
        assertTrue(result is BundleValidationResult.Invalid)
    }

    @Test
    fun permissionClassifierHighlightsDangerousPermissionsFirst() {
        val classified = ApkSafetyValidator.classifyPermissions(
            listOf(
                "android.permission.INTERNET",
                "android.permission.ACCESS_NETWORK_STATE",
                "android.permission.CAMERA",
                "android.permission.REQUEST_INSTALL_PACKAGES"
            )
        )
        assertEquals(4, classified.size)
        assertTrue(classified[0].isDangerous)
        assertTrue(classified[1].isDangerous)
        assertFalse(classified[2].isDangerous)
        assertFalse(classified[3].isDangerous)
    }

    @Test
    fun sha256HelpersProduceExpectedDigests() {
        val f = File(tempFolder.root, "hash_test.bin")
        f.writeBytes("finderx".toByteArray())
        val hex = ApkSafetyValidator.sha256Hex(f)
        assertEquals(64, hex.length)
        assertEquals(hex, hex.lowercase())

        val fp = ApkSafetyValidator.sha256Fingerprint("cert".toByteArray())
        assertEquals(32 * 3 - 1, fp.length) // 32 bytes formatted as XX:XX:...
        assertTrue(fp.contains(":"))
    }

    private fun createZipFile(name: String, entries: Map<String, ByteArray>): File {
        val file = File(tempFolder.root, name)
        ZipOutputStream(FileOutputStream(file)).use { zos ->
            entries.forEach { (entryName, bytes) ->
                zos.putNextEntry(ZipEntry(entryName))
                zos.write(bytes)
                zos.closeEntry()
            }
        }
        return file
    }
}
