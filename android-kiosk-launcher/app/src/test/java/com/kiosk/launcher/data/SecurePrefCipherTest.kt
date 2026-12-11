package com.kiosk.launcher.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SecurePrefCipherTest {

    @Test
    fun legacyPlaintextPassesThroughUnchanged() {
        val legacy = "android-device-928471"
        assertEquals(legacy, SecurePrefCipher.decrypt(legacy))
        assertFalse(SecurePrefCipher.isEncrypted(legacy))
    }

    @Test
    fun isEncryptedIdentifiesVersionPrefix() {
        assertTrue(SecurePrefCipher.isEncrypted("enc:v1:YWJj:eHl6"))
        assertFalse(SecurePrefCipher.isEncrypted("device_12345"))
        assertFalse(SecurePrefCipher.isEncrypted(""))
    }

    @Test
    fun corruptEncryptedStringSafelyReturnsStoredValueWithoutCrashing() {
        val corrupt = "enc:v1:not_valid_payload"
        assertEquals(corrupt, SecurePrefCipher.decrypt(corrupt))
    }
}
