package com.finderx.app.data.network

import com.finderx.app.data.model.FtpServerConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.File
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.InetAddress
import java.net.Socket
import java.security.SecureRandom
import java.security.cert.X509Certificate
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import javax.net.ssl.X509TrustManager

class FtpProtocolTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    // --- Command & Endpoint Parsers ---

    @Test
    fun parseCommandHandlesArgsAndCase() {
        val parsed = FtpProtocol.parseCommand("  mfmt 20260401123045 /Movies/My Clip.mp4\r\n")
        assertNotNull(parsed)
        assertEquals("MFMT", parsed!!.command)
        assertEquals("20260401123045 /Movies/My Clip.mp4", parsed.argument)

        val noArg = FtpProtocol.parseCommand("EPSV")
        assertEquals("EPSV", noArg!!.command)
        assertEquals("", noArg.argument)

        assertNull(FtpProtocol.parseCommand("   \r\n"))
    }

    @Test
    fun parsePortAndFormatPasv() {
        val ep = FtpProtocol.parsePortArg("192,168,1,42,195,80")
        assertNotNull(ep)
        assertEquals("192.168.1.42", ep!!.host)
        assertEquals(195 * 256 + 80, ep.port)
        assertEquals(1, ep.protocolFamily)

        assertNull(FtpProtocol.parsePortArg("192,168,1,999,1,2"))
        assertNull(FtpProtocol.parsePortArg("192,168,1,1,0,0"))

        assertEquals(
            "Entering Passive Mode (192,168,1,10,195,80)",
            FtpProtocol.formatPasvReply("192.168.1.10", 50000)
        )
    }

    @Test
    fun parseEprtAndFormatEpsv() {
        val v4 = FtpProtocol.parseEprtArg("|1|192.168.1.55|51234|")
        assertNotNull(v4)
        assertEquals("192.168.1.55", v4!!.host)
        assertEquals(51234, v4.port)
        assertEquals(1, v4.protocolFamily)

        val v6 = FtpProtocol.parseEprtArg("#2#::1#52000#")
        assertNotNull(v6)
        assertEquals("::1", v6!!.host)
        assertEquals(52000, v6.port)
        assertEquals(2, v6.protocolFamily)

        assertNull(FtpProtocol.parseEprtArg("|3|192.168.1.1|21|"))
        assertNull(FtpProtocol.parseEprtArg("|1|not-an-ip|21|"))
        assertNull(FtpProtocol.parseEprtArg("|1|192.168.1.1|70000|"))

        assertEquals("Entering Extended Passive Mode (|||50012|)", FtpProtocol.formatEpsvReply(50012))
        assertTrue(FtpProtocol.isValidEpsvArg(""))
        assertTrue(FtpProtocol.isValidEpsvArg("ALL"))
        assertTrue(FtpProtocol.isValidEpsvArg("1"))
        assertTrue(FtpProtocol.isValidEpsvArg("2"))
        assertFalse(FtpProtocol.isValidEpsvArg("9"))
    }

    // --- MFMT, SITE CHMOD, LIST Flags, MLST/MLSD, FEAT ---

    @Test
    fun parseMfmtTimestampAndPath() {
        val req = FtpProtocol.parseMfmtArg("20250315143022 /Docs/Report Final.pdf")
        assertNotNull(req)
        assertEquals("20250315143022", req!!.formattedTimestamp)
        assertEquals("/Docs/Report Final.pdf", req.path)
        assertEquals("20250315143022", FtpProtocol.formatUtcTimestamp(req.timestampMillis))

        val fractional = FtpProtocol.parseMfmtArg("20250315143022.123 notes.txt")
        assertNotNull(fractional)
        assertEquals("20250315143022", fractional!!.formattedTimestamp)
        assertEquals("notes.txt", fractional.path)

        assertNull(FtpProtocol.parseMfmtArg("20259999999999 bad.txt"))
        assertNull(FtpProtocol.parseMfmtArg("20250315143022"))
    }

    @Test
    fun parseSiteChmod() {
        val req = FtpProtocol.parseSiteChmodArg("CHMOD 755 /scripts/deploy.sh")
        assertNotNull(req)
        assertEquals("755", req!!.mode)
        assertEquals("/scripts/deploy.sh", req.path)

        val fourDigit = FtpProtocol.parseSiteChmodArg("chmod 0644 readme.md")
        assertNotNull(fourDigit)
        assertEquals("0644", fourDigit!!.mode)

        assertNull(FtpProtocol.parseSiteChmodArg("CHMOD 999 bad.sh"))
        assertNull(FtpProtocol.parseSiteChmodArg("OTHER 755 file.txt"))
    }

    @Test
    fun extractListPathArgStripsUnixFlagsSafely() {
        assertEquals(".", FtpProtocol.extractListPathArg(""))
        assertEquals(".", FtpProtocol.extractListPathArg("-la"))
        assertEquals(".", FtpProtocol.extractListPathArg("-a -l"))
        assertEquals("/Movies/4K", FtpProtocol.extractListPathArg("-la /Movies/4K"))
        assertEquals("-dash-file.txt", FtpProtocol.extractListPathArg("-la -- -dash-file.txt"))
    }

    @Test
    fun formatMlsEntryAndOptsMlstFiltering() {
        val selected = FtpProtocol.parseOptsMlstFacts("type;size;modify;unknown;")
        assertEquals(setOf("type", "size", "modify"), selected)

        val line = FtpProtocol.formatMlsEntry(
            displayName = "video.mkv",
            isDirectory = false,
            sizeBytes = 4096L,
            lastModifiedMs = FtpProtocol.parseUtcTimestamp("20250102030405")!!,
            readOnly = false,
            enabledFacts = selected
        )
        assertEquals("type=file;size=4096;modify=20250102030405; video.mkv", line)
    }

    @Test
    fun buildFeatAdvertisesExpectedExtensions() {
        val plainFeat = FtpProtocol.buildFeatResponse(ftpsEnabled = false)
        assertTrue(plainFeat.contains(" EPSV\r\n"))
        assertTrue(plainFeat.contains(" EPRT\r\n"))
        assertTrue(plainFeat.contains(" MLST "))
        assertTrue(plainFeat.contains(" MFMT\r\n"))
        assertFalse(plainFeat.contains(" AUTH TLS\r\n"))

        val ftpsFeat = FtpProtocol.buildFeatResponse(ftpsEnabled = true)
        assertTrue(ftpsFeat.contains(" AUTH TLS\r\n"))
        assertTrue(ftpsFeat.contains(" PBSZ\r\n"))
        assertTrue(ftpsFeat.contains(" PROT\r\n"))
    }

    // --- Passive Port Range & IP Allow-List ---

    @Test
    fun normalizePassivePortRangeHandlesSwappedAndClampedBounds() {
        val swapped = FtpProtocol.normalizePassivePortRange(50200, 50100)
        assertEquals(50100, swapped.start)
        assertEquals(50200, swapped.end)
        assertEquals(101, swapped.count)

        val clamped = FtpProtocol.normalizePassivePortRange(80, 99999)
        assertEquals(1024, clamped.start)
        assertEquals(65535, clamped.end)
    }

    @Test
    fun ipAllowListSupportsExactWildcardCidrAndMappedIpv6() {
        assertTrue(FtpProtocol.isIpAllowed("192.168.1.99", ""))
        assertTrue(FtpProtocol.isIpAllowed("192.168.1.42", "192.168.1.42"))
        assertFalse(FtpProtocol.isIpAllowed("192.168.1.43", "192.168.1.42"))

        val rules = "192.168.1.0/24, 10.0.5.*, 127.0.0.1"
        assertTrue(FtpProtocol.isIpAllowed("192.168.1.250", rules))
        assertTrue(FtpProtocol.isIpAllowed("::ffff:192.168.1.15", rules))
        assertTrue(FtpProtocol.isIpAllowed("10.0.5.88", rules))
        assertTrue(FtpProtocol.isIpAllowed("127.0.0.1", rules))
        assertFalse(FtpProtocol.isIpAllowed("192.168.2.10", rules))
        assertFalse(FtpProtocol.isIpAllowed("10.0.6.1", rules))
    }

    // --- Self-Signed X.509 v3 Certificate Manager ---

    @Test
    fun tlsCertificateManagerGeneratesVerifiesPersistsAndRegenerates() {
        val ksFile = File(tempFolder.root, "ftps_test.p12")
        val mgr = FtpTlsCertificateManager(ksFile, "test-secret-pass")

        val mat1 = mgr.getOrCreateServerMaterial(localIpv4 = "192.168.1.50")
        assertTrue(ksFile.isFile)
        assertEquals(3, mat1.certificate.version)
        assertEquals(32 * 3 - 1, mat1.sha256Fingerprint.length)
        // Cryptographically verify self-signature
        mat1.certificate.verify(mat1.certificate.publicKey)
        mat1.certificate.checkValidity()

        // Reloading from disk returns the exact same certificate & fingerprint
        val mgr2 = FtpTlsCertificateManager(ksFile, "test-secret-pass")
        val mat2 = mgr2.getOrCreateServerMaterial(localIpv4 = "192.168.1.50")
        assertEquals(mat1.sha256Fingerprint, mat2.sha256Fingerprint)

        // Force regeneration creates a brand-new keypair and fingerprint
        val mat3 = mgr2.getOrCreateServerMaterial(localIpv4 = "192.168.1.50", forceRegenerate = true)
        assertNotEquals(mat1.sha256Fingerprint, mat3.sha256Fingerprint)
        mat3.certificate.verify(mat3.certificate.publicKey)
    }

    // --- Live Loopback Protocol & Explicit FTPS Integration Test ---

    @Test
    fun loopbackExplicitFtpsAndExtensionsSession() {
        val rootDir = tempFolder.newFolder("ftp_root")
        val sampleFile = File(rootDir, "hello.txt").apply { writeText("FinderX FTPS payload") }
        val ksFile = File(tempFolder.root, "loopback_ftps.p12")
        val engine = FtpServerEngine(FtpTlsCertificateManager(ksFile, "loopback-pass"))
        val loopback = InetAddress.getByName("127.0.0.1")

        try {
            engine.start(
                FtpServerConfig(
                    port = 0,
                    username = "tester",
                    password = "secret",
                    allowAnonymous = false,
                    readOnly = false,
                    rootPath = rootDir.absolutePath,
                    enableExplicitFtps = true,
                    requireTls = true,
                    passivePortStart = 51000,
                    passivePortEnd = 51100,
                    maxConnections = 3,
                    idleTimeoutSeconds = 30,
                    ipAllowList = "127.0.0.1"
                ),
                bindAddress = loopback
            )
            val port = engine.actualListeningPort()
            assertTrue("Server should bind an ephemeral port", port > 0)

            val raw = Socket("127.0.0.1", port).apply { soTimeout = 10_000 }
            var reader = BufferedReader(InputStreamReader(raw.getInputStream(), Charsets.UTF_8))
            var writer = BufferedWriter(OutputStreamWriter(raw.getOutputStream(), Charsets.UTF_8))

            fun send(cmd: String): String {
                writer.write("$cmd\r\n")
                writer.flush()
                return reader.readLine()
            }

            // 220 banner
            assertTrue(reader.readLine().startsWith("220 "))

            // Plaintext USER blocked because requireTls = true
            assertTrue(send("USER tester").startsWith("530 "))

            // AUTH TLS upgrade
            assertTrue(send("AUTH TLS").startsWith("234 "))
            val trustAllCtx = createTrustAllClientContext()
            val sslControl = trustAllCtx.socketFactory.createSocket(raw, "127.0.0.1", port, true) as SSLSocket
            sslControl.useClientMode = true
            sslControl.startHandshake()
            reader = BufferedReader(InputStreamReader(sslControl.inputStream, Charsets.UTF_8))
            writer = BufferedWriter(OutputStreamWriter(sslControl.outputStream, Charsets.UTF_8))

            assertTrue(send("PBSZ 0").startsWith("200 "))
            assertTrue(send("PROT P").startsWith("200 "))
            assertTrue(send("USER tester").startsWith("331 "))
            assertTrue(send("PASS secret").startsWith("230 "))

            // SITE CHMOD no-op
            assertTrue(send("SITE CHMOD 644 /hello.txt").startsWith("200 "))

            // MFMT timestamp update
            val mfmtReply = send("MFMT 20250601120000 /hello.txt")
            assertTrue("Expected 213 Modify=..., got: $mfmtReply", mfmtReply.startsWith("213 Modify=20250601120000;"))

            // MLST single-entry check
            writer.write("MLST /hello.txt\r\n")
            writer.flush()
            assertTrue(reader.readLine().startsWith("250-"))
            val mlstFactLine = reader.readLine()
            assertTrue("MLST fact line missing size: $mlstFactLine", mlstFactLine.contains("type=file;") && mlstFactLine.contains("size=${sampleFile.length()};"))
            assertTrue(reader.readLine().startsWith("250 "))

            // EPSV + TLS-protected MLSD data channel
            val epsvReply = send("EPSV")
            assertTrue("Expected 229 EPSV reply, got $epsvReply", epsvReply.startsWith("229 "))
            val dataPort = epsvReply.substringAfter("(|||").substringBefore("|)").toInt()
            assertTrue(dataPort in 51000..51100)

            val sslData = trustAllCtx.socketFactory.createSocket("127.0.0.1", dataPort) as SSLSocket
            sslData.useClientMode = true
            writer.write("MLSD\r\n")
            writer.flush()
            assertTrue(reader.readLine().startsWith("150 "))
            sslData.startHandshake()
            val listing = sslData.inputStream.bufferedReader(Charsets.UTF_8).readText()
            sslData.close()
            assertTrue("Expected hello.txt in MLSD listing: $listing", listing.contains("hello.txt"))
            assertTrue(reader.readLine().startsWith("226 "))

            assertTrue(send("QUIT").startsWith("221 "))
            sslControl.close()
        } finally {
            engine.stop()
        }
    }

    private fun createTrustAllClientContext(): SSLContext {
        val tm = object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
            override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
        }
        return SSLContext.getInstance("TLS").apply {
            init(null, arrayOf(tm), SecureRandom())
        }
    }
}
