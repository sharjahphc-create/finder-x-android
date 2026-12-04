package com.finderx.app.data.cloud

import com.finderx.app.data.model.CloudAuthCallback
import com.finderx.app.data.model.CloudProviderType
import com.finderx.app.data.model.CloudUriRef
import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.SecureRandom
import java.time.Instant
import java.util.Base64
import java.util.Locale

/**
 * Pure-JVM OAuth 2.0 PKCE (RFC 7636), redirect URI parsing, virtual cloud:// path encoding,
 * and header/filename safety utilities. Kept free of Android framework imports so it runs
 * directly under JUnit 4 on JDK 17 CI.
 */
object CloudOAuthHelper {

    const val OAUTH_CALLBACK_SCHEME = "com.finderx.app"
    const val CLOUD_URI_SCHEME = "cloud://"

    private val secureRandom = SecureRandom()

    fun generateCodeVerifier(random: SecureRandom = secureRandom): String {
        val bytes = ByteArray(48) // 48 bytes -> 64 Base64URL chars (RFC 7636 requires 43..128)
        random.nextBytes(bytes)
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    }

    fun computeCodeChallengeS256(codeVerifier: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(codeVerifier.toByteArray(StandardCharsets.US_ASCII))
        return Base64.getUrlEncoder().withoutPadding().encodeToString(digest)
    }

    fun generateStateToken(random: SecureRandom = secureRandom): String {
        val bytes = ByteArray(24)
        random.nextBytes(bytes)
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    }

    fun isConstantTimeEqual(expected: String?, actual: String?): Boolean {
        if (expected.isNullOrEmpty() || actual.isNullOrEmpty()) return false
        return MessageDigest.isEqual(
            expected.toByteArray(StandardCharsets.UTF_8),
            actual.toByteArray(StandardCharsets.UTF_8)
        )
    }

    fun configuredProviders(
        googleDriveClientId: String,
        dropboxClientId: String,
        oneDriveClientId: String
    ): List<CloudProviderType> = buildList {
        if (isValidClientId(googleDriveClientId)) add(CloudProviderType.GOOGLE_DRIVE)
        if (isValidClientId(dropboxClientId)) add(CloudProviderType.DROPBOX)
        if (isValidClientId(oneDriveClientId)) add(CloudProviderType.ONEDRIVE)
    }

    fun isValidClientId(clientId: String?): Boolean {
        val trimmed = clientId?.trim().orEmpty()
        if (trimmed.isEmpty()) return false
        val lower = trimmed.lowercase(Locale.ROOT)
        return !lower.startsWith("your_") && !lower.contains("placeholder") && !lower.contains("changeme")
    }

    fun buildAuthorizationUrl(
        provider: CloudProviderType,
        clientId: String,
        codeChallenge: String,
        state: String,
        redirectUri: String = provider.redirectUri
    ): String {
        val cleanClientId = clientId.trim()
        require(cleanClientId.isNotEmpty()) { "${provider.displayName} client ID is not configured" }

        val params = LinkedHashMap<String, String>()
        params["client_id"] = cleanClientId
        params["redirect_uri"] = redirectUri
        params["response_type"] = "code"
        params["code_challenge"] = codeChallenge
        params["code_challenge_method"] = "S256"
        params["state"] = state

        when (provider) {
            CloudProviderType.GOOGLE_DRIVE -> {
                params["scope"] = provider.scopes.joinToString(" ")
                params["access_type"] = "offline"
                params["prompt"] = "consent"
            }
            CloudProviderType.DROPBOX -> {
                params["token_access_type"] = "offline"
                params["scope"] = provider.scopes.joinToString(" ")
            }
            CloudProviderType.ONEDRIVE -> {
                params["scope"] = provider.scopes.joinToString(" ")
                params["response_mode"] = "query"
            }
        }

        val query = params.entries.joinToString("&") { (k, v) ->
            "${encodeUriComponent(k)}=${encodeUriComponent(v)}"
        }
        return "${provider.authEndpoint}?$query"
    }

    /**
     * Parses both single-slash (`com.finderx.app:/oauth/google`) and double-slash
     * (`com.finderx.app://oauth/dropbox`, `com.finderx.app://oauth/onedrive`) callback URIs.
     */
    fun parseRedirectUri(uriString: String?): CloudAuthCallback? {
        val raw = uriString?.trim().orEmpty()
        if (raw.isEmpty()) return null
        val uri = runCatching { URI(raw) }.getOrNull() ?: return null
        if (!OAUTH_CALLBACK_SCHEME.equals(uri.scheme, ignoreCase = true)) return null

        val host = uri.host.orEmpty()
        val pathSegments = uri.path.orEmpty()
            .split('/')
            .filter { it.isNotBlank() }

        val providerId = when {
            host.equals("oauth", ignoreCase = true) && pathSegments.size == 1 -> pathSegments[0]
            host.isEmpty() && pathSegments.size == 2 && pathSegments[0].equals("oauth", ignoreCase = true) -> pathSegments[1]
            else -> return null
        }

        val provider = CloudProviderType.fromId(providerId) ?: return null
        val queryParams = parseQueryParameters(uri.rawQuery)

        return CloudAuthCallback(
            provider = provider,
            code = queryParams["code"]?.takeIf { it.isNotBlank() },
            state = queryParams["state"]?.takeIf { it.isNotBlank() },
            error = queryParams["error"]?.takeIf { it.isNotBlank() },
            errorDescription = queryParams["error_description"]?.takeIf { it.isNotBlank() }
        )
    }

    fun isCloudUri(path: String?): Boolean =
        path != null && path.startsWith(CLOUD_URI_SCHEME)

    fun buildCloudUri(accountId: String, nodeId: String, displayPath: String = "/"): String {
        val encAccount = encodeUriComponent(accountId)
        val encNode = encodeUriComponent(nodeId)
        val normDisplay = normalizeDisplayPath(displayPath)
        val encDisplay = encodeUriComponent(normDisplay)
        return "$CLOUD_URI_SCHEME$encAccount/$encNode?p=$encDisplay"
    }

    fun parseCloudUri(uriString: String?): CloudUriRef? {
        if (!isCloudUri(uriString)) return null
        val body = uriString!!.removePrefix(CLOUD_URI_SCHEME)
        val queryIdx = body.indexOf('?')
        val pathPart = if (queryIdx >= 0) body.substring(0, queryIdx) else body
        val queryPart = if (queryIdx >= 0) body.substring(queryIdx + 1) else null

        val slashIdx = pathPart.indexOf('/')
        val rawAccount = if (slashIdx >= 0) pathPart.substring(0, slashIdx) else pathPart
        val rawNode = if (slashIdx >= 0) pathPart.substring(slashIdx + 1) else ""

        val accountId = decodeUriComponent(rawAccount)
        if (accountId.isBlank()) return null
        val nodeId = decodeUriComponent(rawNode)
        val queryParams = parseQueryParameters(queryPart)
        val displayPath = normalizeDisplayPath(queryParams["p"] ?: "/")

        return CloudUriRef(
            accountId = accountId,
            nodeId = nodeId,
            displayPath = displayPath
        )
    }

    fun normalizeDisplayPath(path: String): String {
        val trimmed = path.trim()
        if (trimmed.isEmpty() || trimmed == "/") return "/"
        val clean = trimmed.replace('\\', '/').replace(Regex("/+"), "/").trimEnd('/')
        return if (clean.startsWith("/")) clean else "/$clean"
    }

    fun joinDisplayPath(parentDisplayPath: String, childName: String): String {
        val parent = normalizeDisplayPath(parentDisplayPath)
        val cleanChild = childName.trim().replace('/', '_')
        return if (parent == "/") "/$cleanChild" else "$parent/$cleanChild"
    }

    fun sanitizeLocalFileName(raw: String): String {
        val cleaned = raw
            .replace('/', '_')
            .replace('\\', '_')
            .replace(Regex("[\\u0000-\\u001F:*?\"<>|]"), "_")
            .trim()
            .trimStart('.')
        return if (cleaned.isBlank() || cleaned == "." || cleaned == "..") "cloud_file" else cleaned.take(200)
    }

    /**
     * Dropbox sends JSON payloads in the HTTP `Dropbox-API-Arg` header.
     * OkHttp requires ASCII-only header values, so non-ASCII characters are escaped as `\uXXXX`.
     */
    fun escapeDropboxHeaderJson(json: String): String {
        val sb = StringBuilder(json.length + 16)
        for (ch in json) {
            val code = ch.code
            if (code in 0x20..0x7E) {
                sb.append(ch)
            } else {
                sb.append(String.format(Locale.US, "\\u%04x", code))
            }
        }
        return sb.toString()
    }

    fun parseIso8601ToEpochMs(isoTimestamp: String?): Long {
        if (isoTimestamp.isNullOrBlank()) return 0L
        return runCatching { Instant.parse(isoTimestamp.trim()).toEpochMilli() }.getOrDefault(0L)
    }

    fun encodeUriComponent(value: String): String =
        URLEncoder.encode(value, "UTF-8").replace("+", "%20")

    fun decodeUriComponent(value: String): String =
        runCatching { URLDecoder.decode(value, "UTF-8") }.getOrDefault(value)

    private fun parseQueryParameters(rawQuery: String?): Map<String, String> {
        if (rawQuery.isNullOrBlank()) return emptyMap()
        val result = LinkedHashMap<String, String>()
        rawQuery.split('&').forEach { pair ->
            if (pair.isBlank()) return@forEach
            val eqIdx = pair.indexOf('=')
            val key = if (eqIdx >= 0) decodeUriComponent(pair.substring(0, eqIdx)) else decodeUriComponent(pair)
            val value = if (eqIdx >= 0) decodeUriComponent(pair.substring(eqIdx + 1)) else ""
            if (key.isNotEmpty()) result[key] = value
        }
        return result
    }
}
