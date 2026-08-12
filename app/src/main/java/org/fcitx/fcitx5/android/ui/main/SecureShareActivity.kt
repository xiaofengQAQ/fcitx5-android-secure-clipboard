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
 * ACTION_SEND entry: apps with a share button (DeepSeek replies, browsers,
 * etc.) can send text here via the system share sheet. The text arrives
 * through the Intent — it never touches the system clipboard.
 */
class SecureShareActivity : Activity() {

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
        val text = when (intent.action) {
            Intent.ACTION_SEND ->
                intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()
            else -> null
        }
        if (text.isNullOrBlank()) {
            Toast.makeText(this, R.string.secure_copy_failed, Toast.LENGTH_SHORT).show()
            finish()
            return
        }
        val source = callingPackage ?: ""
        scope.launch {
            val entry = VaultManager.store(text, source)
            Toast.makeText(
                this@SecureShareActivity,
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
