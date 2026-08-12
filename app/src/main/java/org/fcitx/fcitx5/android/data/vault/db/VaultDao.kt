/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2026 Fcitx5 for Android Contributors
 */

package org.fcitx.fcitx5.android.data.vault.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query

@Dao
interface VaultDao {
    @Insert
    suspend fun insert(entry: VaultEntry): Long

    @Query("SELECT * FROM ${VaultEntry.TABLE_NAME} WHERE rowId=:rowId LIMIT 1")
    suspend fun getByRowId(rowId: Long): VaultEntry?

    @Query("SELECT * FROM ${VaultEntry.TABLE_NAME} WHERE id=:id LIMIT 1")
    suspend fun get(id: Int): VaultEntry?

    @Query("SELECT * FROM ${VaultEntry.TABLE_NAME} ORDER BY timestamp DESC")
    suspend fun getAll(): List<VaultEntry>

    @Query("SELECT COUNT(*) FROM ${VaultEntry.TABLE_NAME}")
    suspend fun count(): Int

    @Query("DELETE FROM ${VaultEntry.TABLE_NAME} WHERE id IN (SELECT id FROM ${VaultEntry.TABLE_NAME} ORDER BY timestamp ASC LIMIT :n)")
    suspend fun deleteOldest(n: Int)

    @Query("DELETE FROM ${VaultEntry.TABLE_NAME} WHERE id=:id")
    suspend fun delete(id: Int)

    @Query("DELETE FROM ${VaultEntry.TABLE_NAME}")
    suspend fun clear()
}
