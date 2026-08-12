/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2026 Fcitx5 for Android Contributors
 */

package org.fcitx.fcitx5.android.data.vault.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * A single secure clipboard entry. Only the encrypted blob is stored;
 * plaintext never touches disk or the system clipboard.
 */
@Entity(tableName = VaultEntry.TABLE_NAME)
data class VaultEntry(
    @PrimaryKey(autoGenerate = true)
    val id: Int = 0,
    /** [org.fcitx.fcitx5.android.data.vault.VaultCrypto] blob */
    val blob: ByteArray,
    @ColumnInfo(defaultValue = "0")
    val timestamp: Long = System.currentTimeMillis(),
    /** package name of the app the text was copied from, best-effort */
    @ColumnInfo(defaultValue = "\"\"")
    val source: String = ""
) {
    companion object {
        const val TABLE_NAME = "vault"
    }
}
