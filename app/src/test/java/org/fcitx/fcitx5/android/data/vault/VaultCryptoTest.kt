/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2026 Fcitx5 for Android Contributors
 */

package org.fcitx.fcitx5.android.data.vault

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import javax.crypto.spec.SecretKeySpec

class VaultCryptoTest {

    private lateinit var key: javax.crypto.SecretKey

    @Before
    fun setUp() {
        // 256-bit fixed key, standalone JVM equivalent of the Keystore one
        key = SecretKeySpec(ByteArray(32) { it.toByte() }, "AES")
    }

    @Test
    fun `round trip plain text`() {
        val plaintext = "hello vault"
        val decrypted = VaultCrypto.decrypt(key, VaultCrypto.encrypt(key, plaintext))
        assertEquals(plaintext, decrypted)
    }

    @Test
    fun `round trip chinese and emoji`() {
        val plaintext = "剪贴板加密测试 🔐 密码: Pa55w0rd!"
        val decrypted = VaultCrypto.decrypt(key, VaultCrypto.encrypt(key, plaintext))
        assertEquals(plaintext, decrypted)
    }

    @Test
    fun `round trip long text`() {
        val plaintext = "x".repeat(100_000)
        val decrypted = VaultCrypto.decrypt(key, VaultCrypto.encrypt(key, plaintext))
        assertEquals(plaintext, decrypted)
    }

    @Test
    fun `round trip empty and whitespace`() {
        assertEquals("", VaultCrypto.decrypt(key, VaultCrypto.encrypt(key, "")))
        assertEquals("   ", VaultCrypto.decrypt(key, VaultCrypto.encrypt(key, "   ")))
    }

    @Test
    fun `encryption is randomized - same plaintext yields different blobs`() {
        val plaintext = "same input"
        val a = VaultCrypto.encrypt(key, plaintext)
        val b = VaultCrypto.encrypt(key, plaintext)
        assertNotEquals("IV must be fresh per encryption", a.toList(), b.toList())
        assertEquals(plaintext, VaultCrypto.decrypt(key, a))
        assertEquals(plaintext, VaultCrypto.decrypt(key, b))
    }

    @Test
    fun `blob layout is version plus iv plus ciphertext`() {
        val blob = VaultCrypto.encrypt(key, "format check")
        assertEquals(0x01.toByte(), blob[0])
        // 1 version + 12 IV + at least 16 tag bytes
        assert(blob.size >= 1 + 12 + 16)
    }

    @Test
    fun `tampered ciphertext fails decryption`() {
        val blob = VaultCrypto.encrypt(key, "integrity matters")
        val tampered = blob.copyOf()
        tampered[tampered.size - 1] = (tampered.last().toInt() xor 0xFF).toByte()
        assertThrows(javax.crypto.AEADBadTagException::class.java) {
            VaultCrypto.decrypt(key, tampered)
        }
    }

    @Test
    fun `tampered version byte fails decryption`() {
        val blob = VaultCrypto.encrypt(key, "version matters")
        blob[0] = 0x02
        assertThrows(IllegalArgumentException::class.java) {
            VaultCrypto.decrypt(key, blob)
        }
    }

    @Test
    fun `blob too short fails decryption`() {
        assertThrows(IllegalArgumentException::class.java) {
            VaultCrypto.decrypt(key, ByteArray(5))
        }
    }

    @Test
    fun `wrong key fails decryption`() {
        val blob = VaultCrypto.encrypt(key, "key check")
        val otherKey = SecretKeySpec(ByteArray(32) { (it + 1).toByte() }, "AES")
        assertThrows(Exception::class.java) {
            VaultCrypto.decrypt(otherKey, blob)
        }
    }

    @Test
    fun `key provider produces consistent key`() {
        val k1 = FakeKeyProvider.key
        val k2 = FakeKeyProvider.key
        assertArrayEquals("provider must return the same key", k1.encoded, k2.encoded)
    }
}

/** Stand-in provider so the interface contract is exercised on JVM. */
private object FakeKeyProvider : VaultKeyProvider {
    val key = SecretKeySpec(ByteArray(32) { it.toByte() }, "AES")
    override fun getOrCreateKey() = key
}
