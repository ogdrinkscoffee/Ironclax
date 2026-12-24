package com.kiosk.launcher.data

import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.kiosk.launcher.diagnostics.AppFailure
import com.kiosk.launcher.diagnostics.AppResult
import com.kiosk.launcher.diagnostics.DiagnosticRingBuffer
import com.kiosk.launcher.diagnostics.ErrorCode
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Android Keystore AES-256-GCM cipher helper for encrypting sensitive local preferences
 * and the diagnostic ring buffer. Reports explicit [ErrorCode.CRYPTO_FAILURE] outcomes
 * through [DiagnosticRingBuffer] rather than swallowing keystore/cipher errors.
 */
object SecurePrefCipher {

    private const val ANDROID_KEYSTORE = "AndroidKeyStore"
    private const val KEY_ALIAS = "ironclax_pref_master_key"
    private const val CIPHER_TRANSFORMATION = "AES/GCM/NoPadding"
    private const val GCM_TAG_LENGTH_BITS = 128
    private const val PREFIX = "enc:v1:"

    @Synchronized
    private fun getOrCreateKey(): AppResult<SecretKey> {
        return try {
            val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE)
            keyStore.load(null)
            if (keyStore.containsAlias(KEY_ALIAS)) {
                val entry = keyStore.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry
                val key = entry?.secretKey
                if (key != null) {
                    return AppResult.Ok(key)
                }
                return AppResult.Err(
                    AppFailure(
                        code = ErrorCode.CRYPTO_FAILURE,
                        tag = DiagnosticRingBuffer.TAG_CRYPTO,
                        message = "Keystore alias present without secret key"
                    )
                )
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                val keyGenerator = KeyGenerator.getInstance(
                    KeyProperties.KEY_ALGORITHM_AES,
                    ANDROID_KEYSTORE
                )
                val spec = KeyGenParameterSpec.Builder(
                    KEY_ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
                )
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build()
                keyGenerator.init(spec)
                AppResult.Ok(keyGenerator.generateKey())
            } else {
                AppResult.Err(
                    AppFailure(
                        code = ErrorCode.CRYPTO_FAILURE,
                        tag = DiagnosticRingBuffer.TAG_CRYPTO,
                        message = "Android Keystore AES-GCM requires API 23+"
                    )
                )
            }
        } catch (e: Exception) {
            AppResult.Err(
                AppFailure(
                    code = ErrorCode.CRYPTO_FAILURE,
                    tag = DiagnosticRingBuffer.TAG_CRYPTO,
                    message = "Keystore key acquisition failed",
                    causeName = e.javaClass.simpleName
                )
            )
        }
    }

    /**
     * Strict AES-256-GCM encryption returning an explicit [AppResult].
     * Never silently returns plaintext on error.
     */
    fun encryptStrict(plaintext: String): AppResult<String> {
        if (plaintext.isEmpty()) return AppResult.Ok("")
        val keyResult = getOrCreateKey()
        if (keyResult is AppResult.Err) return keyResult
        val key = (keyResult as AppResult.Ok).value
        return try {
            val cipher = Cipher.getInstance(CIPHER_TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, key)
            val iv = cipher.iv
            val encryptedBytes = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
            val ivBase64 = Base64.encodeToString(iv, Base64.NO_WRAP)
            val cipherBase64 = Base64.encodeToString(encryptedBytes, Base64.NO_WRAP)
            AppResult.Ok("$PREFIX$ivBase64:$cipherBase64")
        } catch (e: Exception) {
            AppResult.Err(
                AppFailure(
                    code = ErrorCode.CRYPTO_FAILURE,
                    tag = DiagnosticRingBuffer.TAG_CRYPTO,
                    message = "AES-GCM encrypt failed",
                    causeName = e.javaClass.simpleName
                )
            )
        }
    }

    /**
     * Strict AES-256-GCM decryption returning an explicit [AppResult].
     * Distinguishes malformed ciphertext from keystore/GCM tag verification failures.
     */
    fun decryptStrict(storedValue: String): AppResult<String> {
        if (!storedValue.startsWith(PREFIX)) return AppResult.Ok(storedValue)
        val keyResult = getOrCreateKey()
        if (keyResult is AppResult.Err) return keyResult
        val key = (keyResult as AppResult.Ok).value
        return try {
            val payload = storedValue.substring(PREFIX.length)
            val parts = payload.split(':')
            if (parts.size != 2) {
                return AppResult.Err(
                    AppFailure(
                        code = ErrorCode.SCHEMA_MISMATCH,
                        tag = DiagnosticRingBuffer.TAG_CRYPTO,
                        message = "Malformed encrypted preference envelope"
                    )
                )
            }
            val iv = Base64.decode(parts[0], Base64.NO_WRAP)
            val encryptedBytes = Base64.decode(parts[1], Base64.NO_WRAP)
            val cipher = Cipher.getInstance(CIPHER_TRANSFORMATION)
            val spec = GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv)
            cipher.init(Cipher.DECRYPT_MODE, key, spec)
            val decryptedBytes = cipher.doFinal(encryptedBytes)
            AppResult.Ok(String(decryptedBytes, Charsets.UTF_8))
        } catch (e: Exception) {
            AppResult.Err(
                AppFailure(
                    code = ErrorCode.CRYPTO_FAILURE,
                    tag = DiagnosticRingBuffer.TAG_CRYPTO,
                    message = "AES-GCM decrypt failed",
                    causeName = e.javaClass.simpleName
                )
            )
        }
    }

    /**
     * Backward-compatible preference helper preserving legacy contract while explicitly logging failures.
     */
    fun encrypt(plaintext: String): String {
        return when (val res = encryptStrict(plaintext)) {
            is AppResult.Ok -> res.value
            is AppResult.Err -> {
                android.util.Log.w(DiagnosticRingBuffer.TAG_CRYPTO, "${res.failure.code.name} :: ${res.failure.message}")
                plaintext
            }
        }
    }

    /**
     * Backward-compatible preference helper preserving legacy plaintext reads while logging decrypt failures.
     */
    fun decrypt(storedValue: String): String {
        return when (val res = decryptStrict(storedValue)) {
            is AppResult.Ok -> res.value
            is AppResult.Err -> {
                android.util.Log.w(DiagnosticRingBuffer.TAG_CRYPTO, "${res.failure.code.name} :: ${res.failure.message}")
                storedValue
            }
        }
    }

    fun isEncrypted(value: String): Boolean = value.startsWith(PREFIX)
}
