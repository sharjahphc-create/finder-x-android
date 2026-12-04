package com.finderx.app.data.network

import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.spec.ECGenParameterSpec
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.KeyAgreement
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

data class PairingQrPayload(
    val deviceId: String,
    val deviceName: String,
    val host: String,
    val port: Int,
    val pairingCode: String
)

object PairingAuthCrypto {

    private const val PAIRING_KDF_DOMAIN = "FinderX-Pair-v1"
    private const val HMAC_ALGO = "HmacSHA256"
    private const val MAX_REPLAY_SKEW_MS = 120_000L
    private const val MAX_NONCE_CACHE = 4096

    private val random = SecureRandom()

    fun generateSixDigitCode(): String =
        random.nextInt(1_000_000).toString().padStart(6, '0')

    fun generateNonce(): String {
        val bytes = ByteArray(16)
        random.nextBytes(bytes)
        return bytes.joinToString("") { "%02x".format(it) }
    }

    fun generateEphemeralEcKeyPair(): KeyPair {
        val kpg = KeyPairGenerator.getInstance("EC")
        kpg.initialize(ECGenParameterSpec("secp256r1"), random)
        return kpg.generateKeyPair()
    }

    fun encodePublicKeyBase64(keyPair: KeyPair): String =
        Base64.getEncoder().encodeToString(keyPair.public.encoded)

    fun deriveSharedSecretBase64(
        localKeyPair: KeyPair,
        remotePublicKeyBase64: String,
        pairingCode: String,
        tvDeviceId: String,
        senderDeviceId: String
    ): String {
        val remoteKeyBytes = Base64.getDecoder().decode(remotePublicKeyBase64)
        val remotePubKey = KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(remoteKeyBytes))
        val ka = KeyAgreement.getInstance("ECDH")
        ka.init(localKeyPair.private)
        ka.doPhase(remotePubKey, true)
        val ecdhRaw = ka.generateSecret()

        val digest = MessageDigest.getInstance("SHA-256")
        digest.update(PAIRING_KDF_DOMAIN.toByteArray(Charsets.UTF_8))
        digest.update(0)
        digest.update(ecdhRaw)
        digest.update(0)
        digest.update(pairingCode.trim().toByteArray(Charsets.UTF_8))
        digest.update(0)
        digest.update(tvDeviceId.trim().toByteArray(Charsets.UTF_8))
        digest.update(0)
        digest.update(senderDeviceId.trim().toByteArray(Charsets.UTF_8))
        val secretBytes = digest.digest()
        return Base64.getEncoder().encodeToString(secretBytes)
    }

    fun computeRequestSignature(
        sharedSecretBase64: String,
        method: String,
        path: String,
        deviceId: String,
        timestampMs: Long,
        nonce: String,
        extraContext: String = ""
    ): String {
        val canonical = canonicalPayload(method, path, deviceId, timestampMs, nonce, extraContext)
        return computeHmacHex(sharedSecretBase64, canonical)
    }

    fun computePairingProof(
        sharedSecretBase64: String,
        tvDeviceId: String,
        senderDeviceId: String,
        pairingCode: String
    ): String = computeHmacHex(sharedSecretBase64, "PAIR|$tvDeviceId|$senderDeviceId|$pairingCode")

    fun verifyHmacConstantTime(
        sharedSecretBase64: String,
        canonicalPayload: String,
        providedHex: String
    ): Boolean {
        if (sharedSecretBase64.isBlank() || providedHex.isBlank()) return false
        val expected = computeHmacHex(sharedSecretBase64, canonicalPayload)
        return constantTimeEquals(expected, providedHex.trim().lowercase())
    }

    fun constantTimeEquals(a: String, b: String): Boolean {
        val left = a.toByteArray(Charsets.UTF_8)
        val right = b.toByteArray(Charsets.UTF_8)
        return MessageDigest.isEqual(left, right)
    }

    fun canonicalPayload(
        method: String,
        path: String,
        deviceId: String,
        timestampMs: Long,
        nonce: String,
        extraContext: String = ""
    ): String = "${method.uppercase()}\n$path\n$deviceId\n$timestampMs\n$nonce\n$extraContext"

    private fun computeHmacHex(sharedSecretBase64: String, data: String): String {
        val secret = Base64.getDecoder().decode(sharedSecretBase64)
        val mac = Mac.getInstance(HMAC_ALGO)
        mac.init(SecretKeySpec(secret, HMAC_ALGO))
        return mac.doFinal(data.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
    }

    fun buildPairingQrUri(
        deviceId: String,
        deviceName: String,
        host: String,
        port: Int,
        pairingCode: String
    ): String {
        val encName = java.net.URLEncoder.encode(deviceName, "UTF-8")
        val encId = java.net.URLEncoder.encode(deviceId, "UTF-8")
        val encHost = java.net.URLEncoder.encode(host, "UTF-8")
        val encCode = java.net.URLEncoder.encode(pairingCode, "UTF-8")
        return "finderx://pair?id=$encId&name=$encName&host=$encHost&port=$port&code=$encCode"
    }

    fun parsePairingQrUri(raw: String): PairingQrPayload? {
        val trimmed = raw.trim()
        if (!trimmed.startsWith("finderx://pair", ignoreCase = true)) return null
        val query = trimmed.substringAfter('?', "")
        if (query.isBlank()) return null
        val params = mutableMapOf<String, String>()
        query.split('&').forEach { pair ->
            val eq = pair.indexOf('=')
            if (eq > 0) {
                val k = java.net.URLDecoder.decode(pair.substring(0, eq), "UTF-8")
                val v = java.net.URLDecoder.decode(pair.substring(eq + 1), "UTF-8")
                params[k] = v
            }
        }
        val host = params["host"]?.takeIf { it.isNotBlank() } ?: return null
        val port = params["port"]?.toIntOrNull() ?: WifiShareState.DEFAULT_PORT
        val code = params["code"]?.filter { it.isDigit() } ?: return null
        if (code.length != 6) return null
        return PairingQrPayload(
            deviceId = params["id"].orEmpty(),
            deviceName = params["name"]?.takeIf { it.isNotBlank() } ?: "FinderX TV",
            host = host,
            port = port,
            pairingCode = code
        )
    }

    class ReplayProtector(
        private val skewWindowMs: Long = MAX_REPLAY_SKEW_MS,
        private val nowProvider: () -> Long = { System.currentTimeMillis() }
    ) {
        private val seenNonces = ConcurrentHashMap<String, Long>()

        fun validateAndVerify(
            deviceId: String,
            sharedSecretBase64: String,
            method: String,
            path: String,
            timestampHeader: String?,
            nonceHeader: String?,
            signatureHeader: String?,
            extraContext: String = ""
        ): Boolean {
            if (deviceId.isBlank()) return false
            val ts = timestampHeader?.trim()?.toLongOrNull() ?: return false
            val nonce = nonceHeader?.trim()?.takeIf { it.length in 8..128 } ?: return false
            val sig = signatureHeader?.trim()?.takeIf { it.length == 64 } ?: return false

            val now = nowProvider()
            if (kotlin.math.abs(now - ts) > skewWindowMs) return false

            val payload = canonicalPayload(method, path, deviceId, ts, nonce, extraContext)
            if (!verifyHmacConstantTime(sharedSecretBase64, payload, sig)) return false

            pruneExpired(now)
            val cacheKey = "$deviceId:$nonce"
            val existing = seenNonces.putIfAbsent(cacheKey, ts)
            return existing == null
        }

        private fun pruneExpired(now: Long) {
            if (seenNonces.size > MAX_NONCE_CACHE) {
                seenNonces.clear()
                return
            }
            val it = seenNonces.entries.iterator()
            while (it.hasNext()) {
                val entry = it.next()
                if (kotlin.math.abs(now - entry.value) > skewWindowMs) {
                    it.remove()
                }
            }
        }
    }
}
