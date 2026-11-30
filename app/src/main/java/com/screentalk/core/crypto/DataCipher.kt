package com.screentalk.core.crypto

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Encrypts data stored on the phone. Throws [java.security.GeneralSecurityException] on failure. */
interface DataCipher {
    fun encrypt(plain: ByteArray): ByteArray

    fun decrypt(data: ByteArray): ByteArray
}

/** AES-GCM with a random 12-byte IV stored in front of the ciphertext. */
open class AesGcmCipher(private val key: () -> SecretKey) : DataCipher {
    override fun encrypt(plain: ByteArray): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORM)
        cipher.init(Cipher.ENCRYPT_MODE, key())
        return cipher.iv + cipher.doFinal(plain)
    }

    override fun decrypt(data: ByteArray): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORM)
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(TAG_BITS, data, 0, IV_BYTES))
        return cipher.doFinal(data, IV_BYTES, data.size - IV_BYTES)
    }

    private companion object {
        const val TRANSFORM = "AES/GCM/NoPadding"
        const val IV_BYTES = 12
        const val TAG_BITS = 128
    }
}

/**
 * AES-256-GCM with a key that never leaves the Android Keystore (hardware-backed on most phones).
 * Not tied to the screen being unlocked, so call screening and auto-replies work while locked.
 */
object KeystoreDataCipher : AesGcmCipher(::keystoreKey)

private const val ALIAS = "screentalk_data"
private const val KEYSTORE = "AndroidKeyStore"
private const val KEY_BITS = 256

@Volatile private var cachedKey: SecretKey? = null

@Synchronized
private fun keystoreKey(): SecretKey {
    cachedKey?.let { return it }
    val ks = KeyStore.getInstance(KEYSTORE).apply { load(null) }
    val key = ks.getKey(ALIAS, null) as? SecretKey ?: KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE).run {
        init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(KEY_BITS)
                .build()
        )
        generateKey()
    }
    cachedKey = key
    return key
}
