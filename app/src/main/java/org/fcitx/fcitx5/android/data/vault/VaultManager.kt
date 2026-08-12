/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2026 Fcitx5 for Android Contributors
 */

package org.fcitx.fcitx5.android.data.vault

import android.content.Context
import androidx.room.Room
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.fcitx.fcitx5.android.data.vault.db.VaultDao
import org.fcitx.fcitx5.android.data.vault.db.VaultDatabase
import org.fcitx.fcitx5.android.data.vault.db.VaultEntry
import timber.log.Timber

/**
 * Secure clipboard vault: stores encrypted text, never touching the
 * system clipboard. Init alongside [org.fcitx.fcitx5.android.data.clipboard.ClipboardManager].
 */
object VaultManager : CoroutineScope by CoroutineScope(SupervisorJob() + Dispatchers.Default) {

    /** hard cap on stored entries; oldest are evicted beyond this */
    private const val MAX_ENTRIES = 200

    private lateinit var vaultDb: VaultDatabase
    private lateinit var vaultDao: VaultDao

    /** Injectable for tests; defaults to Android Keystore. */
    var keyProvider: VaultKeyProvider = KeystoreVaultKeyProvider

    fun init(context: Context) {
        vaultDb = Room
            .databaseBuilder(context, VaultDatabase::class.java, "vaultdb")
            .fallbackToDestructiveMigration()
            .fallbackToDestructiveMigrationOnDowngrade(dropAllTables = true)
            .build()
        vaultDao = vaultDb.vaultDao()
    }

    /** Encrypt and store [text]; returns the new entry, or null for blank input. */
    suspend fun store(text: String, source: String = ""): VaultEntry? {
        if (text.isBlank()) return null
        return try {
            val blob = VaultCrypto.encrypt(keyProvider.getOrCreateKey(), text)
            val rowId = vaultDao.insert(VaultEntry(blob = blob, source = source))
            trimIfNeeded()
            vaultDao.getByRowId(rowId)
        } catch (e: Exception) {
            Timber.w("Failed to store vault entry: $e")
            null
        }
    }

    private suspend fun trimIfNeeded() {
        val overflow = vaultDao.count() - MAX_ENTRIES
        if (overflow > 0) vaultDao.deleteOldest(overflow)
    }

    /** Decrypt entry by id; null if missing or decryption fails. */
    suspend fun decrypt(id: Int): String? {
        val entry = vaultDao.get(id) ?: return null
        return try {
            VaultCrypto.decrypt(keyProvider.getOrCreateKey(), entry.blob)
        } catch (e: Exception) {
            Timber.w("Failed to decrypt vault entry #$id: $e")
            null
        }
    }

    suspend fun getAll(): List<VaultEntry> = vaultDao.getAll()

    suspend fun delete(id: Int) = vaultDao.delete(id)

    suspend fun clear() = vaultDao.clear()
}
