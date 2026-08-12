/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2026 Fcitx5 for Android Contributors
 */

package org.fcitx.fcitx5.android.ui.main

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.fcitx.fcitx5.android.R
import org.fcitx.fcitx5.android.data.vault.VaultManager

/**
 * Entry point for "secure copy": launched via ACTION_PROCESS_TEXT, which
 * appears in the system text-selection toolbar overflow menu. The selected
 * text arrives here directly — it never touches the system clipboard.
 */
class SecureCopyActivity : Activity() {

    private val scope: CoroutineScope = MainScope()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        processIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        processIntent(intent)
    }

    private fun processIntent(intent: Intent) {
        val text = intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)?.toString()
        if (text.isNullOrBlank()) {
            Toast.makeText(this, R.string.secure_copy_failed, Toast.LENGTH_SHORT).show()
            finish()
            return
        }
        val source = callingPackage ?: ""
        scope.launch {
            val entry = VaultManager.store(text, source)
            Toast.makeText(
                this@SecureCopyActivity,
                if (entry != null) R.string.secure_copy_saved else R.string.secure_copy_failed,
                Toast.LENGTH_SHORT
            ).show()
            finish()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        scope.cancel()
    }
}
