/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2026 Fcitx5 for Android Contributors
 */

package org.fcitx.fcitx5.android.input.clipboard

import android.os.Build
import android.view.ViewGroup
import android.widget.PopupMenu
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import org.fcitx.fcitx5.android.R
import org.fcitx.fcitx5.android.data.theme.Theme
import org.fcitx.fcitx5.android.utils.item
import splitties.resources.styledColor
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * A decrypted vault entry, prepared in bulk when the secure list is shown.
 */
data class SecureEntry(
    val id: Int,
    val text: String,
    val timestamp: Long,
    val source: String
)

/**
 * Adapter for the secure clipboard list. Entries are decrypted once when the
 * list is loaded; plaintext lives only in memory, never on disk or clipboard.
 */
class SecureClipboardAdapter(
    private val theme: Theme,
    private val entryRadius: Float
) : ListAdapter<SecureEntry, SecureClipboardAdapter.ViewHolder>(diffCallback) {

    companion object {
        private val diffCallback = object : DiffUtil.ItemCallback<SecureEntry>() {
            override fun areItemsTheSame(oldItem: SecureEntry, newItem: SecureEntry): Boolean {
                return oldItem.id == newItem.id
            }

            override fun areContentsTheSame(oldItem: SecureEntry, newItem: SecureEntry): Boolean {
                return oldItem == newItem
            }
        }

        /** bound on the main thread only, so a shared formatter is safe */
        private val timeFormat = SimpleDateFormat("MM-dd HH:mm", Locale.getDefault())
    }

    var onPaste: ((SecureEntry) -> Unit)? = null
    var onDelete: ((SecureEntry) -> Unit)? = null

    class ViewHolder(val entryUi: ClipboardEntryUi) : RecyclerView.ViewHolder(entryUi.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder =
        ViewHolder(ClipboardEntryUi(parent.context, theme, entryRadius))

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val entry = getItem(position) ?: return
        with(holder.entryUi) {
            val meta = buildString {
                append(timeFormat.format(Date(entry.timestamp)))
                if (entry.source.isNotBlank()) append(" · ").append(entry.source)
            }
            setEntry(
                ClipboardAdapter.excerptText(entry.text),
                pinned = false,
                meta = meta
            )
            root.setOnClickListener {
                onPaste?.invoke(entry)
            }
            root.setOnLongClickListener {
                val popup = PopupMenu(ctx, root)
                val iconTint = ctx.styledColor(android.R.attr.colorControlNormal)
                popup.menu.item(R.string.delete, R.drawable.ic_baseline_delete_24, iconTint) {
                    onDelete?.invoke(entry)
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    popup.setForceShowIcon(true)
                }
                popup.show()
                true
            }
        }
    }
}
