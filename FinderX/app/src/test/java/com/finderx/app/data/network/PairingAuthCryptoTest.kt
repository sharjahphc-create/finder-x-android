package com.finderx.app.data.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PairingAuthCryptoTest {

    @Test
    fun ecdhDerivationProducesIdenticalSecretAndValidProof() {
        val phoneKp = PairingAuthCrypto.generateEphemeralEcKeyPair()
        val tvKp = PairingAuthCrypto.generateEphemeralEcKeyPair()
        val code = "482915"
        val tvId = "tv_living_room"
        val senderId = "phone_pixel_9"

        val phoneSecret = PairingAuthCrypto.deriveSharedSecretBase64(
            localKeyPair = phoneKp,
            remotePublicKeyBase64 = PairingAuthCrypto.encodePublicKeyBase64(tvKp),
            pairingCode = code,
            tvDeviceId = tvId,
            senderDeviceId = senderId
        )
        val tvSecret = PairingAuthCrypto.deriveSharedSecretBase64(
            localKeyPair = tvKp,
            remotePublicKeyBase64 = PairingAuthCrypto.encodePublicKeyBase64(phoneKp),
            pairingCode = code,
            tvDeviceId = tvId,
            senderDeviceId = senderId
        )

        assertEquals(phoneSecret, tvSecret)

        val proofFromTv = PairingAuthCrypto.computePairingProof(tvSecret, tvId, senderId, code)
        val expectedOnPhone = PairingAuthCrypto.computePairingProof(phoneSecret, tvId, senderId, code)
        assertTrue(PairingAuthCrypto.constantTimeEquals(proofFromTv, expectedOnPhone))
    }

    @Test
    fun wrongPairingCodeProducesDifferentSecret() {
        val phoneKp = PairingAuthCrypto.generateEphemeralEcKeyPair()
        val tvKp = PairingAuthCrypto.generateEphemeralEcKeyPair()
        val tvId = "tv_1"
        val senderId = "phone_1"

        val phoneSecret = PairingAuthCrypto.deriveSharedSecretBase64(
            localKeyPair = phoneKp,
            remotePublicKeyBase64 = PairingAuthCrypto.encodePublicKeyBase64(tvKp),
            pairingCode = "123456",
            tvDeviceId = tvId,
            senderDeviceId = senderId
        )
        val tvSecretWrong = PairingAuthCrypto.deriveSharedSecretBase64(
            localKeyPair = tvKp,
            remotePublicKeyBase64 = PairingAuthCrypto.encodePublicKeyBase64(phoneKp),
            pairingCode = "654321",
            tvDeviceId = tvId,
            senderDeviceId = senderId
        )

        assertFalse(phoneSecret == tvSecretWrong)
    }

    @Test
    fun replayProtectorAcceptsFreshRequestRejectsReplayTamperAndExpiredTimestamp() {
        val phoneKp = PairingAuthCrypto.generateEphemeralEcKeyPair()
        val tvKp = PairingAuthCrypto.generateEphemeralEcKeyPair()
        val secret = PairingAuthCrypto.deriveSharedSecretBase64(
            localKeyPair = phoneKp,
            remotePublicKeyBase64 = PairingAuthCrypto.encodePublicKeyBase64(tvKp),
            pairingCode = "901234",
            tvDeviceId = "tv_id",
            senderDeviceId = "sender_id"
        )

        var fakeNow = 1_750_000_000_000L
        val protector = PairingAuthCrypto.ReplayProtector(skewWindowMs = 60_000L, nowProvider = { fakeNow })

        val nonce = PairingAuthCrypto.generateNonce()
        val sig = PairingAuthCrypto.computeRequestSignature(
            sharedSecretBase64 = secret,
            method = "POST",
            path = "/api/upload",
            deviceId = "sender_id",
            timestampMs = fakeNow,
            nonce = nonce,
            extraContext = "tx1|batch1"
        )

        assertTrue(
            protector.validateAndVerify(
                deviceId = "sender_id",
                sharedSecretBase64 = secret,
                method = "POST",
                path = "/api/upload",
                timestampHeader = fakeNow.toString(),
                nonceHeader = nonce,
                signatureHeader = sig,
                extraContext = "tx1|batch1"
            )
        )

        // Exact replay must fail
        assertFalse(
            protector.validateAndVerify(
                deviceId = "sender_id",
                sharedSecretBase64 = secret,
                method = "POST",
                path = "/api/upload",
                timestampHeader = fakeNow.toString(),
                nonceHeader = nonce,
                signatureHeader = sig,
                extraContext = "tx1|batch1"
            )
        )

        // Tampered extraContext must fail
        val nonce2 = PairingAuthCrypto.generateNonce()
        val sig2 = PairingAuthCrypto.computeRequestSignature(
            sharedSecretBase64 = secret,
            method = "POST",
            path = "/api/upload",
            deviceId = "sender_id",
            timestampMs = fakeNow,
            nonce = nonce2,
            extraContext = "tx2|batch1"
        )
        assertFalse(
            protector.validateAndVerify(
                deviceId = "sender_id",
                sharedSecretBase64 = secret,
                method = "POST",
                path = "/api/upload",
                timestampHeader = fakeNow.toString(),
                nonceHeader = nonce2,
                signatureHeader = sig2,
                extraContext = "tx_tampered|batch1"
            )
        )

        // Outside clock skew window must fail
        val expiredTs = fakeNow - 90_000L
        val nonce3 = PairingAuthCrypto.generateNonce()
        val sig3 = PairingAuthCrypto.computeRequestSignature(
            sharedSecretBase64 = secret,
            method = "GET",
            path = "/api/pair/ping",
            deviceId = "sender_id",
            timestampMs = expiredTs,
            nonce = nonce3
        )
        assertFalse(
            protector.validateAndVerify(
                deviceId = "sender_id",
                sharedSecretBase64 = secret,
                method = "GET",
                path = "/api/pair/ping",
                timestampHeader = expiredTs.toString(),
                nonceHeader = nonce3,
                signatureHeader = sig3
            )
        )
    }

    @Test
    fun pairingQrUriRoundTripParsesCorrectlyAndRejectsInvalidCodes() {
        val uri = PairingAuthCrypto.buildPairingQrUri(
            deviceId = "tv_abc123",
            deviceName = "Living Room Sony TV",
            host = "192.168.1.42",
            port = 48920,
            pairingCode = "045812"
        )
        val parsed = PairingAuthCrypto.parsePairingQrUri(uri)
        assertNotNull(parsed)
        assertEquals("tv_abc123", parsed!!.deviceId)
        assertEquals("Living Room Sony TV", parsed.deviceName)
        assertEquals("192.168.1.42", parsed.host)
        assertEquals(48920, parsed.port)
        assertEquals("045812", parsed.pairingCode)

        assertNull(PairingAuthCrypto.parsePairingQrUri("https://example.com"))
        assertNull(PairingAuthCrypto.parsePairingQrUri("finderx://pair?host=192.168.1.42&code=123"))
    }
}
