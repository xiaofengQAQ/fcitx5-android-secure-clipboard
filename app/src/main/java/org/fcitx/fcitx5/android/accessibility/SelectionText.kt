/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2026 Fcitx5 for Android Contributors
 */

package org.fcitx.fcitx5.android.accessibility

/**
 * Pure helpers for extracting a precise selection from accessibility data.
 * Kept Android-free so the logic is unit-testable.
 */
object SelectionText {

    /**
     * Substring [start, end) of [text] if the range is valid, else null.
     * Accessibility nodes report selection as UTF-16 offsets into their text,
     * with -1/-1 meaning "no selection".
     */
    fun substring(text: String?, start: Int, end: Int): String? {
        if (text == null || start < 0 || end <= start || end > text.length) return null
        return text.substring(start, end)
    }
}

/**
 * Distinguishes a deliberate handle-drag from the automatic word selection
 * a long-press creates on its own. A selection only counts as deliberate
 * once it moves beyond the first reported range by more than [GROW_EPSILON]
 * characters or its start moves left.
 */
class SelectionTracker {

    private var firstStart = -1
    private var firstEnd = -1

    /** true once the user actively moved the selection handles */
    var extended = false
        private set

    /** Feed one selection-changed event; returns the updated [extended]. */
    fun update(start: Int, end: Int): Boolean {
        if (firstStart < 0) {
            firstStart = start
            firstEnd = end
        }
        if (start < firstStart || end - firstEnd > GROW_EPSILON) extended = true
        return extended
    }

    fun reset() {
        firstStart = -1
        firstEnd = -1
        extended = false
    }

    companion object {
        /** how far the end handle must move to count as a deliberate drag */
        const val GROW_EPSILON = 2
    }
}
