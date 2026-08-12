/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2026 Fcitx5 for Android Contributors
 */

package org.fcitx.fcitx5.android.data.vault

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.Key
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * AES-256-GCM encryption for the secure clipboard vault.
 *
 * Blob format: [version: 1B][iv: 12B][ciphertext + gcm tag]
 * - version byte allows future format evolution
 * - fresh random IV on every encryption
 * - 128-bit GCM tag authenticates both ciphertext and version byte
 *   (version is included as AAD below)
 */
object VaultCrypto {

    private const val FORMAT_VERSION: Byte = 0x01

    /** GCM standard 96-bit IV */
    private const val IV_LENGTH = 12

    /** GCM authentication tag length in bits */
    private const val TAG_LENGTH_BITS = 128

    private const val TRANSFORMATION = "AES/GCM/NoPadding"

    /** Encrypt [plaintext] into a vault blob. */
    fun encrypt(key: Key, plaintext: String): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key)
        val iv = cipher.iv
        require(iv.size == IV_LENGTH) { "unexpected IV length: ${iv.size}" }
        cipher.updateAAD(byteArrayOf(FORMAT_VERSION))
        val ciphertext = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
        return byteArrayOf(FORMAT_VERSION) + iv + ciphertext
    }

    /** Decrypt a vault blob produced by [encrypt]. */
    fun decrypt(key: Key, blob: ByteArray): String {
        require(blob.size > 1 + IV_LENGTH) { "blob too short: ${blob.size} bytes" }
        val version = blob[0]
        require(version == FORMAT_VERSION) { "unsupported format version: $version" }
        val iv = blob.copyOfRange(1, 1 + IV_LENGTH)
        val ciphertext = blob.copyOfRange(1 + IV_LENGTH, blob.size)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_LENGTH_BITS, iv))
        cipher.updateAAD(byteArrayOf(FORMAT_VERSION))
        return String(cipher.doFinal(ciphertext), Charsets.UTF_8)
    }
}

/** Supplies the AES key used by [VaultCrypto]. Injectable for unit tests. */
interface VaultKeyProvider {
    fun getOrCreateKey(): Key
}

/**
 * Default provider backed by Android Keystore: the key never leaves
 * secure hardware (when available) and is non-exportable.
 */
object KeystoreVaultKeyProvider : VaultKeyProvider {

    private const val KEY_ALIAS = "fcitx5_vault_key"
    private const val ANDROID_KEYSTORE = "AndroidKeyStore"

    override fun getOrCreateKey(): Key {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val generator =
            KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .setRandomizedEncryptionRequired(true)
                .build()
        )
        return generator.generateKey()
    }
}
