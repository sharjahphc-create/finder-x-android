package com.finderx.app.data.network

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.math.BigInteger
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.Signature
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext

/**
 * Generates, persists, and loads a local self-signed X.509 v3 certificate (RSA-2048 / SHA256withRSA)
 * in a PKCS#12 KeyStore for FinderX's Explicit FTPS (AUTH TLS) server.
 *
 * Uses pure standard JCA APIs + minimal ASN.1 DER encoding so it works identically on Android API 26+
 * and JDK 17 unit tests with zero external crypto dependencies and zero internal sun.* APIs.
 */
class FtpTlsCertificateManager(
    private val keystoreFile: File?,
    private val keystorePassword: String = "finderx-ftps-local"
) {

    data class TlsServerMaterial(
        val sslContext: SSLContext,
        val certificate: X509Certificate,
        val sha256Fingerprint: String,
        val validUntilMs: Long
    )

    @Volatile
    private var cachedMaterial: TlsServerMaterial? = null

    @Synchronized
    fun getOrCreateServerMaterial(localIpv4: String? = null, forceRegenerate: Boolean = false): TlsServerMaterial {
        if (!forceRegenerate) {
            cachedMaterial?.let { existing ->
                if (existing.validUntilMs > System.currentTimeMillis() + 7L * 24 * 3600_000L) {
                    return existing
                }
            }
            if (keystoreFile != null && keystoreFile.isFile) {
                loadFromKeystore(keystoreFile)?.let { loaded ->
                    if (loaded.validUntilMs > System.currentTimeMillis() + 7L * 24 * 3600_000L) {
                        cachedMaterial = loaded
                        return loaded
                    }
                }
            }
        }

        val generated = generateSelfSignedMaterial(localIpv4)
        keystoreFile?.let { file ->
            runCatching {
                file.parentFile?.mkdirs()
                val ks = KeyStore.getInstance("PKCS12").apply {
                    load(null, null)
                    setKeyEntry(KEY_ALIAS, generated.second.private, keystorePassword.toCharArray(), arrayOf(generated.first))
                }
                FileOutputStream(file).use { out ->
                    ks.store(out, keystorePassword.toCharArray())
                }
            }
        }

        val material = buildMaterialFromCertAndKey(generated.first, generated.second)
        cachedMaterial = material
        return material
    }

    @Synchronized
    fun currentFingerprintOrNull(): String? {
        cachedMaterial?.let { return it.sha256Fingerprint }
        if (keystoreFile != null && keystoreFile.isFile) {
            return loadFromKeystore(keystoreFile)?.also { cachedMaterial = it }?.sha256Fingerprint
        }
        return null
    }

    private fun loadFromKeystore(file: File): TlsServerMaterial? = runCatching {
        val ks = KeyStore.getInstance("PKCS12")
        FileInputStream(file).use { ks.load(it, keystorePassword.toCharArray()) }
        val cert = ks.getCertificate(KEY_ALIAS) as? X509Certificate ?: return null
        val kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm()).apply {
            init(ks, keystorePassword.toCharArray())
        }
        val sslContext = createTlsServerContext(kmf)
        TlsServerMaterial(
            sslContext = sslContext,
            certificate = cert,
            sha256Fingerprint = sha256Fingerprint(cert.encoded),
            validUntilMs = cert.notAfter.time
        )
    }.getOrNull()

    private fun buildMaterialFromCertAndKey(cert: X509Certificate, keyPair: KeyPair): TlsServerMaterial {
        val ks = KeyStore.getInstance("PKCS12").apply {
            load(null, null)
            setKeyEntry(KEY_ALIAS, keyPair.private, keystorePassword.toCharArray(), arrayOf(cert))
        }
        val kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm()).apply {
            init(ks, keystorePassword.toCharArray())
        }
        val sslContext = createTlsServerContext(kmf)
        return TlsServerMaterial(
            sslContext = sslContext,
            certificate = cert,
            sha256Fingerprint = sha256Fingerprint(cert.encoded),
            validUntilMs = cert.notAfter.time
        )
    }

    private fun createTlsServerContext(kmf: KeyManagerFactory): SSLContext {
        val ctx = runCatching { SSLContext.getInstance("TLSv1.3") }
            .recoverCatching { SSLContext.getInstance("TLSv1.2") }
            .getOrElse { SSLContext.getInstance("TLS") }
        ctx.init(kmf.keyManagers, null, SecureRandom())
        return ctx
    }

    private fun generateSelfSignedMaterial(localIpv4: String?): Pair<X509Certificate, KeyPair> {
        val keyGen = KeyPairGenerator.getInstance("RSA")
        keyGen.initialize(2048, SecureRandom())
        val keyPair = keyGen.generateKeyPair()

        val now = System.currentTimeMillis()
        val notBefore = Date(now - 24L * 3600_000L)
        val notAfter = Date(now + 3650L * 24L * 3600_000L) // 10 years
        val serialBytes = ByteArray(16).apply { SecureRandom().nextBytes(this) }
        val serial = BigInteger(1, serialBytes).max(BigInteger.ONE)

        val certDer = buildSelfSignedX509v3Der(
            keyPair = keyPair,
            commonName = "FinderX FTP Server",
            organization = "FinderX Local LAN",
            serialNumber = serial,
            notBefore = notBefore,
            notAfter = notAfter,
            sanIpv4 = localIpv4
        )
        val cf = CertificateFactory.getInstance("X.509")
        val cert = cf.generateCertificate(ByteArrayInputStream(certDer)) as X509Certificate
        return cert to keyPair
    }

    companion object {
        private const val KEY_ALIAS = "finderx_ftps"

        // Standard OIDs
        private val OID_SHA256_WITH_RSA = intArrayOf(1, 2, 840, 113549, 1, 1, 11)
        private val OID_COMMON_NAME = intArrayOf(2, 5, 4, 3)
        private val OID_ORGANIZATION = intArrayOf(2, 5, 4, 10)
        private val OID_BASIC_CONSTRAINTS = intArrayOf(2, 5, 29, 19)
        private val OID_KEY_USAGE = intArrayOf(2, 5, 29, 15)
        private val OID_EXT_KEY_USAGE = intArrayOf(2, 5, 29, 37)
        private val OID_SERVER_AUTH = intArrayOf(1, 3, 6, 1, 5, 5, 7, 3, 1)
        private val OID_SUBJECT_ALT_NAME = intArrayOf(2, 5, 29, 17)

        fun sha256Fingerprint(derBytes: ByteArray): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(derBytes)
            return digest.joinToString(":") { b -> "%02X".format(b.toInt() and 0xFF) }
        }

        fun preferredTlsProtocols(supported: Array<String>): Array<String> {
            val preferred = listOf("TLSv1.3", "TLSv1.2").filter { it in supported }
            return if (preferred.isNotEmpty()) preferred.toTypedArray() else supported
        }

        internal fun buildSelfSignedX509v3Der(
            keyPair: KeyPair,
            commonName: String,
            organization: String,
            serialNumber: BigInteger,
            notBefore: Date,
            notAfter: Date,
            sanIpv4: String?
        ): ByteArray {
            val sigAlgId = derSequence(derOid(OID_SHA256_WITH_RSA), derNull())
            val name = derSequence(
                derSet(derSequence(derOid(OID_COMMON_NAME), derUtf8String(commonName))),
                derSet(derSequence(derOid(OID_ORGANIZATION), derUtf8String(organization)))
            )
            val validity = derSequence(derTime(notBefore), derTime(notAfter))

            val extensions = mutableListOf<ByteArray>()
            // BasicConstraints (critical, cA=FALSE)
            extensions += derSequence(
                derOid(OID_BASIC_CONSTRAINTS),
                derBoolean(true),
                derOctetString(derSequence())
            )
            // KeyUsage (critical: digitalSignature (bit 0) + keyEncipherment (bit 2) -> 0xA0 with 5 unused bits)
            extensions += derSequence(
                derOid(OID_KEY_USAGE),
                derBoolean(true),
                derOctetString(derBitString(byteArrayOf(0xA0.toByte()), unusedBits = 5))
            )
            // ExtendedKeyUsage (serverAuth)
            extensions += derSequence(
                derOid(OID_EXT_KEY_USAGE),
                derOctetString(derSequence(derOid(OID_SERVER_AUTH)))
            )
            // SubjectAlternativeName (dNSName "finderx.local" + optional iPAddress)
            val sanEntries = mutableListOf<ByteArray>()
            sanEntries += derContextPrimitive(2, "finderx.local".toByteArray(Charsets.US_ASCII))
            sanEntries += derContextPrimitive(2, "localhost".toByteArray(Charsets.US_ASCII))
            sanEntries += derContextPrimitive(7, byteArrayOf(127, 0, 0, 1))
            sanIpv4?.let { ip ->
                FtpProtocol.ipv4BytesOrNull(ip)?.let { bytes ->
                    if (!bytes.contentEquals(byteArrayOf(127, 0, 0, 1))) {
                        sanEntries += derContextPrimitive(7, bytes)
                    }
                }
            }
            extensions += derSequence(
                derOid(OID_SUBJECT_ALT_NAME),
                derOctetString(derSequence(*sanEntries.toTypedArray()))
            )

            val tbsCertificate = derSequence(
                derExplicitTag(0, derInteger(BigInteger.valueOf(2))), // X.509 v3
                derInteger(serialNumber),
                sigAlgId,
                name, // issuer
                validity,
                name, // subject
                keyPair.public.encoded, // SubjectPublicKeyInfo is already DER-encoded
                derExplicitTag(3, derSequence(*extensions.toTypedArray()))
            )

            val sig = Signature.getInstance("SHA256withRSA").apply {
                initSign(keyPair.private)
                update(tbsCertificate)
            }.sign()

            return derSequence(
                tbsCertificate,
                sigAlgId,
                derBitString(sig, unusedBits = 0)
            )
        }

        private fun derTag(tag: Int, content: ByteArray): ByteArray {
            val out = ByteArrayOutputStream(content.size + 6)
            out.write(tag)
            writeDerLength(out, content.size)
            out.write(content)
            return out.toByteArray()
        }

        private fun writeDerLength(out: ByteArrayOutputStream, len: Int) {
            if (len < 0x80) {
                out.write(len)
            } else {
                val lenBytes = mutableListOf<Int>()
                var v = len
                while (v > 0) {
                    lenBytes.add(0, v and 0xFF)
                    v = v ushr 8
                }
                out.write(0x80 or lenBytes.size)
                for (b in lenBytes) out.write(b)
            }
        }

        private fun derSequence(vararg elements: ByteArray): ByteArray {
            val out = ByteArrayOutputStream()
            for (e in elements) out.write(e)
            return derTag(0x30, out.toByteArray())
        }

        private fun derSet(vararg elements: ByteArray): ByteArray {
            val out = ByteArrayOutputStream()
            for (e in elements) out.write(e)
            return derTag(0x31, out.toByteArray())
        }

        private fun derExplicitTag(tagNumber: Int, inner: ByteArray): ByteArray =
            derTag(0xA0 or (tagNumber and 0x1F), inner)

        private fun derContextPrimitive(tagNumber: Int, bytes: ByteArray): ByteArray =
            derTag(0x80 or (tagNumber and 0x1F), bytes)

        private fun derNull(): ByteArray = byteArrayOf(0x05, 0x00)

        private fun derBoolean(value: Boolean): ByteArray = derTag(0x01, byteArrayOf(if (value) 0xFF.toByte() else 0x00))

        private fun derInteger(value: BigInteger): ByteArray = derTag(0x02, value.toByteArray())

        private fun derOctetString(bytes: ByteArray): ByteArray = derTag(0x04, bytes)

        private fun derUtf8String(text: String): ByteArray = derTag(0x0C, text.toByteArray(Charsets.UTF_8))

        private fun derBitString(bytes: ByteArray, unusedBits: Int): ByteArray {
            val payload = ByteArray(bytes.size + 1)
            payload[0] = (unusedBits and 0xFF).toByte()
            System.arraycopy(bytes, 0, payload, 1, bytes.size)
            return derTag(0x03, payload)
        }

        private fun derOid(components: IntArray): ByteArray {
            val out = ByteArrayOutputStream()
            out.write(components[0] * 40 + components[1])
            for (i in 2 until components.size) {
                var v = components[i]
                val encoded = mutableListOf<Int>()
                encoded.add(v and 0x7F)
                v = v ushr 7
                while (v > 0) {
                    encoded.add(0, (v and 0x7F) or 0x80)
                    v = v ushr 7
                }
                for (b in encoded) out.write(b)
            }
            return derTag(0x06, out.toByteArray())
        }

        private fun derTime(date: Date): ByteArray {
            val calYear = SimpleDateFormat("yyyy", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }.format(date).toInt()
            return if (calYear in 1950..2049) {
                val fmt = SimpleDateFormat("yyMMddHHmmss'Z'", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
                derTag(0x17, fmt.format(date).toByteArray(Charsets.US_ASCII)) // UTCTime
            } else {
                val fmt = SimpleDateFormat("yyyyMMddHHmmss'Z'", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
                derTag(0x18, fmt.format(date).toByteArray(Charsets.US_ASCII)) // GeneralizedTime
            }
        }
    }
}
