package com.finderx.app.data.cloud

import com.finderx.app.data.model.CloudProviderType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.SecureRandom

class CloudOAuthHelperTest {

    @Test
    fun pkceS256MatchesRfc7636TestVector() {
        // RFC 7636 Appendix B test vector
        val verifier = "dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"
        val expectedChallenge = "E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM"
        assertEquals(expectedChallenge, CloudOAuthHelper.computeCodeChallengeS256(verifier))
    }

    @Test
    fun generatedVerifierAndStateHaveValidRfc7636LengthAndCharset() {
        val verifier = CloudOAuthHelper.generateCodeVerifier(SecureRandom())
        assertTrue(verifier.length in 43..128)
        assertTrue(verifier.matches(Regex("^[A-Za-z0-9_-]+$")))

        val state = CloudOAuthHelper.generateStateToken(SecureRandom())
        assertTrue(state.length >= 24)
        assertTrue(state.matches(Regex("^[A-Za-z0-9_-]+$")))
    }

    @Test
    fun constantTimeEqualVerifiesStateTokens() {
        assertTrue(CloudOAuthHelper.isConstantTimeEqual("abc123XYZ", "abc123XYZ"))
        assertFalse(CloudOAuthHelper.isConstantTimeEqual("abc123XYZ", "abc123xyz"))
        assertFalse(CloudOAuthHelper.isConstantTimeEqual("", ""))
        assertFalse(CloudOAuthHelper.isConstantTimeEqual("token", null))
    }

    @Test
    fun configuredProvidersHidesBlankAndPlaceholderClientIds() {
        val empty = CloudOAuthHelper.configuredProviders("", "   ", "YOUR_ONEDRIVE_CLIENT_ID")
        assertTrue(empty.isEmpty())

        val partial = CloudOAuthHelper.configuredProviders(
            googleDriveClientId = "123456-abc.apps.googleusercontent.com",
            dropboxClientId = "",
            oneDriveClientId = "11111111-2222-3333-4444-555555555555"
        )
        assertEquals(listOf(CloudProviderType.GOOGLE_DRIVE, CloudProviderType.ONEDRIVE), partial)
    }

    @Test
    fun buildAuthorizationUrlsIncludePkceAndOfflineRefreshParameters() {
        val gUrl = CloudOAuthHelper.buildAuthorizationUrl(
            provider = CloudProviderType.GOOGLE_DRIVE,
            clientId = "google-client-id",
            codeChallenge = "challenge123",
            state = "state456"
        )
        assertTrue(gUrl.startsWith("https://accounts.google.com/o/oauth2/v2/auth?"))
        assertTrue(gUrl.contains("code_challenge=challenge123"))
        assertTrue(gUrl.contains("code_challenge_method=S256"))
        assertTrue(gUrl.contains("access_type=offline"))
        assertTrue(gUrl.contains("prompt=consent"))
        assertTrue(gUrl.contains("state=state456"))

        val dbxUrl = CloudOAuthHelper.buildAuthorizationUrl(
            provider = CloudProviderType.DROPBOX,
            clientId = "dbx-app-key",
            codeChallenge = "challenge123",
            state = "state456"
        )
        assertTrue(dbxUrl.startsWith("https://www.dropbox.com/oauth2/authorize?"))
        assertTrue(dbxUrl.contains("token_access_type=offline"))
        assertTrue(dbxUrl.contains("code_challenge_method=S256"))

        val odUrl = CloudOAuthHelper.buildAuthorizationUrl(
            provider = CloudProviderType.ONEDRIVE,
            clientId = "ms-client-id",
            codeChallenge = "challenge123",
            state = "state456"
        )
        assertTrue(odUrl.startsWith("https://login.microsoftonline.com/common/oauth2/v2.0/authorize?"))
        assertTrue(odUrl.contains("offline_access"))
        assertTrue(odUrl.contains("Files.ReadWrite"))
    }

    @Test
    fun parseRedirectUriAcceptsSingleAndDoubleSlashCallbacksAndRejectsForeignSchemes() {
        val gCb = CloudOAuthHelper.parseRedirectUri("com.finderx.app:/oauth/google?code=4%2F0Af&state=st_1")
        assertNotNull(gCb)
        assertEquals(CloudProviderType.GOOGLE_DRIVE, gCb!!.provider)
        assertEquals("4/0Af", gCb.code)
        assertEquals("st_1", gCb.state)
        assertNull(gCb.error)

        val dbxCb = CloudOAuthHelper.parseRedirectUri("com.finderx.app://oauth/dropbox?code=dbxCode&state=st_2")
        assertNotNull(dbxCb)
        assertEquals(CloudProviderType.DROPBOX, dbxCb!!.provider)
        assertEquals("dbxCode", dbxCb.code)
        assertEquals("st_2", dbxCb.state)

        val odErr = CloudOAuthHelper.parseRedirectUri(
            "com.finderx.app://oauth/onedrive?error=access_denied&error_description=User%20cancelled&state=st_3"
        )
        assertNotNull(odErr)
        assertEquals(CloudProviderType.ONEDRIVE, odErr!!.provider)
        assertNull(odErr.code)
        assertEquals("access_denied", odErr.error)
        assertEquals("User cancelled", odErr.errorDescription)

        assertNull(CloudOAuthHelper.parseRedirectUri("https://evil.example/oauth/google?code=1"))
        assertNull(CloudOAuthHelper.parseRedirectUri("com.finderx.app://other/google?code=1"))
        assertNull(CloudOAuthHelper.parseRedirectUri("com.finderx.app://oauth/unknown?code=1"))
    }

    @Test
    fun virtualCloudUriRoundTripsUnicodeAndSpecialCharacters() {
        val uri = CloudOAuthHelper.buildCloudUri(
            accountId = "google:user@example.com",
            nodeId = "1A2b_folder-id",
            displayPath = "/Work Docs/2026 Report (Final)"
        )
        assertTrue(CloudOAuthHelper.isCloudUri(uri))
        val parsed = CloudOAuthHelper.parseCloudUri(uri)
        assertNotNull(parsed)
        assertEquals("google:user@example.com", parsed!!.accountId)
        assertEquals("1A2b_folder-id", parsed.nodeId)
        assertEquals("/Work Docs/2026 Report (Final)", parsed.displayPath)
    }

    @Test
    fun escapeDropboxHeaderJsonProducesAsciiOnlyOutput() {
        val raw = """{"path":"/Docs/café 日本語.txt"}"""
        val escaped = CloudOAuthHelper.escapeDropboxHeaderJson(raw)
        assertTrue(escaped.all { it.code in 0x20..0x7E })
        assertTrue(escaped.contains("\\u00e9"))
        assertTrue(escaped.contains("\\u65e5"))
    }

    @Test
    fun sanitizeLocalFileNameBlocksPathTraversal() {
        assertEquals("evil.apk", CloudOAuthHelper.sanitizeLocalFileName("../../evil.apk").substringAfterLast('_'))
        assertFalse(CloudOAuthHelper.sanitizeLocalFileName("../secret/file.txt").contains("/"))
        assertFalse(CloudOAuthHelper.sanitizeLocalFileName("..\\secret\\file.txt").contains("\\"))
        assertEquals("cloud_file", CloudOAuthHelper.sanitizeLocalFileName(".."))
        assertEquals("cloud_file", CloudOAuthHelper.sanitizeLocalFileName("   "))
    }

    @Test
    fun parseIso8601ToEpochMsParsesUtcTimestamps() {
        val ms = CloudOAuthHelper.parseIso8601ToEpochMs("2026-01-15T12:30:00Z")
        assertTrue(ms > 1_700_000_000_000L)
        assertEquals(0L, CloudOAuthHelper.parseIso8601ToEpochMs("invalid"))
    }
}
