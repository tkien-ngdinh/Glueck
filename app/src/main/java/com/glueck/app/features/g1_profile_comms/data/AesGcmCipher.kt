package com.glueck.app.features.g1_profile_comms.data

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.inject.Inject
import javax.inject.Singleton

/**
 * AES-256-GCM for C16 notes and C19 packs. The default (FAKE) instance keeps its key only in memory;
 * real modes use [keystoreBacked].
 */
@Singleton
class AesGcmCipher internal constructor(private val key: SecretKey) {
    @Inject
    constructor() : this(KeyGenerator.getInstance("AES").apply { init(256) }.generateKey())

    /** [context] is authenticated but not encrypted: data sealed for one owner cannot be opened as another's. */
    fun encrypt(plain: ByteArray, context: String): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key)
        cipher.updateAAD(context.toByteArray())
        return cipher.iv + cipher.doFinal(plain)
    }

    fun decrypt(sealed: ByteArray, context: String): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, sealed, 0, IV_BYTES))
        cipher.updateAAD(context.toByteArray())
        return cipher.doFinal(sealed, IV_BYTES, sealed.size - IV_BYTES)
    }

    companion object {
        /**
         * Cipher whose key lives in Android Keystore (never exported), so data written to disk
         * survives the process but cannot be read off the device. The key is created on first use.
         */
        fun keystoreBacked(alias: String): AesGcmCipher {
            val store = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            val existing = (store.getEntry(alias, null) as? KeyStore.SecretKeyEntry)?.secretKey
            val key = existing ?: KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE).apply {
                init(
                    KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                        .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                        .setKeySize(256)
                        .build(),
                )
            }.generateKey()
            return AesGcmCipher(key)
        }

        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val IV_BYTES = 12
        private const val TAG_BITS = 128
    }
}
