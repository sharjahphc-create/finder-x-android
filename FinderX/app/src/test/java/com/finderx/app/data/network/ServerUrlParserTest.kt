package com.finderx.app.data.network

import com.finderx.app.data.model.NetworkProtocol
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ServerUrlParserTest {

    @Test
    fun `parseServerUrl parses ftp with explicit port`() {
        val result = parseServerUrl("ftp://192.168.1.5:2121")
        assertTrue(result.isSuccess)
        val server = result.getOrThrow()
        assertEquals(NetworkProtocol.FTP, server.protocol)
        assertEquals("192.168.1.5", server.host)
        assertEquals(2121, server.port)
        assertEquals("/", server.basePath)
        assertFalse(server.useHttps)
        assertEquals("192.168.1.5", server.displayName)
    }

    @Test
    fun `parseServerUrl parses ftp with no port using default port 21`() {
        val result = parseServerUrl("ftp://192.168.1.5")
        assertTrue(result.isSuccess)
        val server = result.getOrThrow()
        assertEquals(NetworkProtocol.FTP, server.protocol)
        assertEquals("192.168.1.5", server.host)
        assertEquals(21, server.port)
    }

    @Test
    fun `parseServerUrl parses ftpes with explicit port`() {
        val result = parseServerUrl("ftpes://192.168.1.5:2121")
        assertTrue(result.isSuccess)
        val server = result.getOrThrow()
        assertEquals(NetworkProtocol.FTPS, server.protocol)
        assertEquals("192.168.1.5", server.host)
        assertEquals(2121, server.port)
    }

    @Test
    fun `parseServerUrl parses sftp with user pass port and home path`() {
        val result = parseServerUrl("sftp://user:pass@host:2222/home")
        assertTrue(result.isSuccess)
        val server = result.getOrThrow()
        assertEquals(NetworkProtocol.SFTP, server.protocol)
        assertEquals("host", server.host)
        assertEquals(2222, server.port)
        assertEquals("user", server.username)
        assertEquals("pass", server.password)
        assertEquals("/home", server.basePath)
    }

    @Test
    fun `parseServerUrl decodes URL-encoded credentials`() {
        val result = parseServerUrl("sftp://admin:p%40ss@example.com:2222/storage")
        assertTrue(result.isSuccess)
        val server = result.getOrThrow()
        assertEquals("admin", server.username)
        assertEquals("p@ss", server.password)
        assertEquals("example.com", server.host)
    }

    @Test
    fun `parseServerUrl parses smb with share path`() {
        val result = parseServerUrl("smb://host/share")
        assertTrue(result.isSuccess)
        val server = result.getOrThrow()
        assertEquals(NetworkProtocol.SMB, server.protocol)
        assertEquals("host", server.host)
        assertEquals(445, server.port)
        assertEquals("/share", server.basePath)

        val subResult = parseServerUrl("smb://nas.local/public/documents")
        assertTrue(subResult.isSuccess)
        assertEquals("/public", subResult.getOrThrow().basePath)
    }

    @Test
    fun `parseServerUrl parses http as WebDAV with default dav basePath and no https`() {
        val result = parseServerUrl("http://192.168.1.5:8080")
        assertTrue(result.isSuccess)
        val server = result.getOrThrow()
        assertEquals(NetworkProtocol.WEBDAV, server.protocol)
        assertEquals("192.168.1.5", server.host)
        assertEquals(8080, server.port)
        assertEquals("/dav/", server.basePath)
        assertFalse(server.useHttps)
    }

    @Test
    fun `parseServerUrl parses https as WebDAV with useHttps true and preserves custom path`() {
        val result = parseServerUrl("https://host/dav")
        assertTrue(result.isSuccess)
        val server = result.getOrThrow()
        assertEquals(NetworkProtocol.WEBDAV, server.protocol)
        assertEquals("host", server.host)
        assertEquals(8080, server.port)
        assertEquals("/dav", server.basePath)
        assertTrue(server.useHttps)
    }

    @Test
    fun `parseServerUrl rejects plain text hello`() {
        val result = parseServerUrl("hello")
        assertTrue(result.isFailure)
    }

    @Test
    fun `parseServerUrl rejects unsupported scheme`() {
        val result = parseServerUrl("javascript:alert(1)")
        assertTrue(result.isFailure)
    }

    @Test
    fun `parseServerUrl rejects empty host`() {
        val result1 = parseServerUrl("ftp:///path")
        assertTrue(result1.isFailure)

        val result2 = parseServerUrl("ftp://:21")
        assertTrue(result2.isFailure)

        val result3 = parseServerUrl("ftp://")
        assertTrue(result3.isFailure)
    }

    @Test
    fun `parseServerUrl rejects port 70000 outside 1 to 65535`() {
        val result = parseServerUrl("ftp://192.168.1.5:70000")
        assertTrue(result.isFailure)
    }

    @Test
    fun `parseServerUrl trims leading and trailing spaces`() {
        val result = parseServerUrl("   ftp://192.168.1.5:2121   ")
        assertTrue(result.isSuccess)
        val server = result.getOrThrow()
        assertEquals("192.168.1.5", server.host)
        assertEquals(2121, server.port)
    }

    @Test
    fun `isLocalOrPrivateAddress correctly identifies private and external hosts`() {
        assertTrue(isLocalOrPrivateAddress("localhost"))
        assertTrue(isLocalOrPrivateAddress("127.0.0.1"))
        assertTrue(isLocalOrPrivateAddress("10.0.0.12"))
        assertTrue(isLocalOrPrivateAddress("192.168.1.100"))
        assertTrue(isLocalOrPrivateAddress("169.254.1.1"))
        assertTrue(isLocalOrPrivateAddress("172.16.0.1"))
        assertTrue(isLocalOrPrivateAddress("172.31.255.254"))
        assertTrue(isLocalOrPrivateAddress("finderx.local"))

        // External / public addresses
        assertFalse(isLocalOrPrivateAddress("172.15.0.1"))
        assertFalse(isLocalOrPrivateAddress("172.32.0.1"))
        assertFalse(isLocalOrPrivateAddress("8.8.8.8"))
        assertFalse(isLocalOrPrivateAddress("example.com"))
    }
}
