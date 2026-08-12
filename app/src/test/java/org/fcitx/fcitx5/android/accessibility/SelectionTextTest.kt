/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2026 Fcitx5 for Android Contributors
 */

package org.fcitx.fcitx5.android.accessibility

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SelectionTextTest {

    @Test
    fun `extracts a mid-range substring`() {
        assertEquals(
            "测试文",
            SelectionText.substring("这是测试文本内容", 2, 5)
        )
    }

    @Test
    fun `extracts from the start`() {
        assertEquals(
            "这是",
            SelectionText.substring("这是测试文本内容", 0, 2)
        )
    }

    @Test
    fun `extracts to the end`() {
        assertEquals(
            "这是测试文本内容",
            SelectionText.substring("这是测试文本内容", 0, 8)
        )
    }

    @Test
    fun `rejects no-selection sentinel -1-1`() {
        assertNull(SelectionText.substring("这是测试文本内容", -1, -1))
    }

    @Test
    fun `rejects negative start`() {
        assertNull(SelectionText.substring("这是测试文本内容", -1, 3))
    }

    @Test
    fun `rejects inverted range`() {
        assertNull(SelectionText.substring("这是测试文本内容", 5, 2))
    }

    @Test
    fun `rejects empty range`() {
        assertNull(SelectionText.substring("这是测试文本内容", 3, 3))
    }

    @Test
    fun `rejects end beyond text length`() {
        assertNull(SelectionText.substring("这是测试文本内容", 3, 99))
    }

    @Test
    fun `rejects null text`() {
        assertNull(SelectionText.substring(null, 0, 1))
    }

    @Test
    fun `keeps a surrogate pair intact`() {
        // 😀 is 2 UTF-16 chars; selecting [1, 3) must return the emoji,
        // not a broken half-surrogate
        assertEquals("😀", SelectionText.substring("a😀b", 1, 3))
    }

    @Test
    fun `tracker accepts an extended selection`() {
        val tracker = SelectionTracker()
        tracker.update(63, 64)   // automatic char selection at long-press
        tracker.update(63, 65)   // word expansion
        assertEquals(false, tracker.extended)
        tracker.update(63, 74)   // user drags the end handle
        assertEquals(true, tracker.extended)
    }

    @Test
    fun `tracker rejects an un-extended word selection`() {
        val tracker = SelectionTracker()
        tracker.update(38, 39)   // automatic char selection at long-press
        tracker.update(38, 40)   // word expansion (+1, within epsilon)
        assertEquals(false, tracker.extended)
    }

    @Test
    fun `tracker accepts a start-handle drag`() {
        val tracker = SelectionTracker()
        tracker.update(10, 12)
        tracker.update(8, 12)    // start moved left
        assertEquals(true, tracker.extended)
    }

    @Test
    fun `tracker reset clears the baseline`() {
        val tracker = SelectionTracker()
        tracker.update(10, 12)
        tracker.update(10, 30)   // user drags the end handle
        assertEquals(true, tracker.extended)
        tracker.reset()
        tracker.update(50, 51)   // new long-press: baseline only, not extended
        assertEquals(false, tracker.extended)
    }
}
