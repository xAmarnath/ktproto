package com.ktproto.crypto

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class RsaFingerprintTest {
    // Expected fingerprints from gogram v1.7.7 (verified with go run against internal/keys).
    private val expected = longArrayOf(
        -4344800451088585951L,
        847625836280919973L,
        1562291298945373506L,
        -5859577972006586033L,
        6491968696586960280L,
    )

    @Test fun keysDecodeAndProduceUniqueFingerprints() {
        val fps = TelegramRsa.keys.map { it.fingerprint }
        assertEquals(5, fps.size)
        assertEquals(5, fps.toSet().size)
    }

    @Test fun fingerprintsMatchGogram() {
        val fps = TelegramRsa.keys.map { it.fingerprint }
        for (i in expected.indices) {
            assertEquals("key ${i + 1} fingerprint", expected[i], fps[i])
        }
    }

    @Test fun findsAKnownFingerprint() {
        val anyFp = TelegramRsa.keys.first().fingerprint
        val found = TelegramRsa.findByFingerprint(longArrayOf(1L, 2L, anyFp))
        assertNotNull(found)
    }
}
