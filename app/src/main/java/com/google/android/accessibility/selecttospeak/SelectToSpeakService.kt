/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2026 Fcitx5 for Android Contributors
 */

package com.google.android.accessibility.selecttospeak

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.ImageButton
import android.widget.Toast
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.fcitx.fcitx5.android.R
import org.fcitx.fcitx5.android.accessibility.SelectionText
import org.fcitx.fcitx5.android.accessibility.SelectionTracker
import org.fcitx.fcitx5.android.data.vault.VaultManager
import splitties.dimensions.dp
import timber.log.Timber

/**
 * Secure copy helper: when the user long-presses a chat message (DeepSeek,
 * QQ, Bilibili, WeChat, ...), the app exposes the message text to the
 * accessibility layer and this service captures it — the precise selection
 * when the user drags the selection handles, otherwise the whole message
 * under the finger — and stores it encrypted in the vault. The plaintext
 * never touches the system clipboard.
 *
 * Capture pipeline (one chain covering all apps), committed only when the
 * user confirms by tapping the floating button:
 *   long-press → ① event text (message under the finger, QQ/Bilibili hit
 *   here) → ② selection events (precise substring, updated while the handles
 *   are dragged, DeepSeek hits here) → ③ longest-node tree poll (fallback).
 *   On commit: deliberately dragged selection > ① > tree longest > ③, every
 *   candidate freshness-checked against the last long-press timestamp to
 *   reject stale tree content. A selection only counts as deliberate once it
 *   leaves the automatic word selection created by the long-press itself.
 *
 * Class name note: WeChat (8.0.52+) obfuscates accessibility content for all
 * services except a whitelist it matches against the service id's CLASS NAME
 * only (not the package). Registering the service under the class name of a
 * whitelisted system service — SelectToSpeakService, which unlike
 * TalkBackService triggers no OEM "talkback mode" banner — makes WeChat
 * expose its tree. Personal-use workaround; will break if WeChat ever
 * validates the package name too.
 */
class SelectToSpeakService : AccessibilityService() {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** min text length to consider a node a captured message */
    private val minTextLength = 8

    // ------------------------------------------------------------------
    // Pending capture candidates, all keyed to the current long-press
    // ------------------------------------------------------------------

    /** text carried by the long-press event itself (message under the finger) */
    @Volatile
    private var pendingEventText: String? = null
    @Volatile
    private var pendingEventTextAt: Long = 0

    /** precise selection, re-captured on every selection-changed event */
    @Volatile
    private var pendingSelection: String? = null
    @Volatile
    private var pendingSelectionAt: Long = 0

    /** drag detection: rejects the automatic word selection of a long-press */
    private val selectionTracker = SelectionTracker()

    /** longest text node found by the background poll */
    @Volatile
    private var pendingText: String? = null
    @Volatile
    private var pendingCapturedAt: Long = 0

    private var lastLongPressAt: Long = 0
    private var lastLongPressPackage: String = ""

    private var captureJob: Job? = null

    private var overlayView: ImageButton? = null

    private val windowManager by lazy {
        getSystemService(Context.WINDOW_SERVICE) as WindowManager
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        showOverlay()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        logEvent(event)
        when (event.eventType) {
            AccessibilityEvent.TYPE_VIEW_LONG_CLICKED -> {
                Timber.d("Long-click event from %s", event.packageName)
                // reset any stale candidates from a previous long-press
                lastLongPressAt = System.currentTimeMillis()
                lastLongPressPackage = event.packageName?.toString() ?: ""
                pendingEventText = null
                pendingEventTextAt = 0
                pendingSelection = null
                pendingSelectionAt = 0
                selectionTracker.reset()
                pendingText = null
                pendingCapturedAt = 0
                // the message under the finger is usually right in the event
                // text; WeChat puts it on the source node instead
                val source = event.source
                val sourceText = source?.text?.toString()
                source?.recycle()
                val evtText = event.text?.joinToString("\n") { it.toString() }?.trim()
                val candidate = if (!evtText.isNullOrBlank() && evtText.length >= 4) {
                    evtText
                } else {
                    sourceText?.trim()?.takeIf { it.length >= 4 }
                }
                if (candidate != null) {
                    pendingEventText = candidate
                    pendingEventTextAt = lastLongPressAt
                    Timber.d("Long-press event text: %d chars", candidate.length)
                }
                showOverlay()
                logTreeCensus()
                startSilentCapture()
            }
            // event-driven supplement: while waiting for the capture, grab the
            // message text the moment a content-change event fires (the menu
            // popping up is exactly when the app exposes the text)
            AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED,
            AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED,
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> {
                maybeLogTreeCensus()
                if (pendingText == null && captureJob?.isActive == true) {
                    scope.launch {
                        findLongestTextNode()?.let {
                            pendingText = it
                            pendingCapturedAt = System.currentTimeMillis()
                            Timber.d("Event-driven capture: %d chars", it.length)
                        }
                    }
                }
            }
            // precise selection: while the user drags the selection handles,
            // the system broadcasts the new selection on the source node —
            // latest drag position always wins
            AccessibilityEvent.TYPE_VIEW_TEXT_SELECTION_CHANGED,
            AccessibilityEvent.TYPE_VIEW_TEXT_TRAVERSED_AT_MOVEMENT_GRANULARITY -> {
                val source = event.source
                val nodeText = source?.text?.toString()
                val start = source?.textSelectionStart ?: -1
                val end = source?.textSelectionEnd ?: -1
                source?.recycle()
                val sel = SelectionText.substring(nodeText, start, end)
                if (sel != null) {
                    // only a deliberately dragged selection outranks the
                    // whole message on commit
                    selectionTracker.update(start, end)
                    pendingSelection = sel
                    pendingSelectionAt = System.currentTimeMillis()
                    Timber.d("Selection event: extracted %d chars", sel.length)
                }
            }
        }
    }

    override fun onInterrupt() {
        // nothing to do
    }

    override fun onDestroy() {
        captureJob?.cancel()
        hideOverlay()
        super.onDestroy()
    }

    /**
     * Silently capture the longest non-editable text node (the message under
     * the user's finger) into [pendingText]. Polling starts immediately —
     * the app exposes the text only briefly, so every millisecond counts.
     */
    private fun startSilentCapture() {
        captureJob?.cancel()
        captureJob = scope.launch {
            var text: String? = null
            for (attempt in 1..60) {
                text = findLongestTextNode()
                if (text != null) break
                delay(100)
            }
            if (text != null) {
                pendingText = text
                pendingCapturedAt = System.currentTimeMillis()
                Timber.d("Silently captured %d chars (pending confirmation)", text.length)
            } else {
                pendingText = null
                pendingCapturedAt = 0
                Timber.d("Nothing exposed during capture window")
            }
        }
    }

    /** Commit the best fresh candidate to the vault (user confirmed). */
    private fun commitPending() {
        scope.launch {
            // Poll for up to 8s: most apps expose the text immediately, but a
            // few expose it late. Every candidate is freshness-checked against
            // the last long-press so stale tree content is rejected.
            var text: String? = null
            val deadline = System.currentTimeMillis() + 8000
            while (System.currentTimeMillis() < deadline) {
                text = freshSelection()       // ① deliberately dragged selection
                    ?: freshEventText()       // ② message under the finger
                    ?: findLongestTextNode()  // ③ longest node right now
                    ?: freshSilentText()      // ④ background poll cache
                if (text != null) break
                delay(200)
            }
            if (text == null) {
                Timber.d("Commit: nothing found in 8s window, dumping tree:")
                dumpTreeTexts()
                // chat content fully hidden from accessibility is the known
                // case here — the button stays up for a retry
                withContext(Dispatchers.Main) {
                    Toast.makeText(
                        this@SelectToSpeakService,
                        R.string.secure_copy_no_selection,
                        Toast.LENGTH_SHORT
                    ).show()
                }
                return@launch
            }
            Timber.d("Commit: found %d chars (source=%s)", text.length, lastLongPressPackage)
            pendingText = null
            pendingCapturedAt = 0
            val saved = VaultManager.store(text, lastLongPressPackage)
            withContext(Dispatchers.Main) {
                Toast.makeText(
                    this@SelectToSpeakService,
                    if (saved != null) R.string.secure_copy_saved else R.string.secure_copy_failed,
                    Toast.LENGTH_SHORT
                ).show()
            }
            hideOverlay()
        }
    }

    private fun freshSelection(): String? =
        if (selectionTracker.extended && pendingSelectionAt >= lastLongPressAt)
            pendingSelection else null

    private fun freshEventText(): String? =
        if (pendingEventTextAt >= lastLongPressAt) pendingEventText else null

    private fun freshSilentText(): String? =
        if (pendingCapturedAt >= lastLongPressAt) pendingText else null

    /** Longest text of a non-editable node (chat message), or null. */
    private fun findLongestTextNode(): String? {
        val root = try {
            rootInActiveWindow
        } catch (e: Exception) {
            return null
        } ?: return null
        var best: String? = null
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.addLast(root)
        while (queue.isNotEmpty()) {
            val node = queue.removeFirst()
            val nodeText = node.text?.toString()
            // skip editable fields (input boxes) and too-short texts
            if (nodeText != null && !node.isEditable && nodeText.length > minTextLength) {
                if (best == null || nodeText.length > best.length) {
                    best = nodeText
                }
            }
            for (i in 0 until node.childCount) {
                node.getChild(i)?.let { queue.addLast(it) }
            }
            node.recycle()
        }
        return best
    }

    // ------------------------------------------------------------------
    // Diagnostics (tree-exposure / precise-selection probes)
    // ------------------------------------------------------------------

    private var lastEventLogAt = 0L
    private var lastCensusAt = 0L

    /** Compact log of every noteworthy event (throttled for noisy types). */
    private fun logEvent(event: AccessibilityEvent) {
        val type = event.eventType
        val important = type == AccessibilityEvent.TYPE_VIEW_TEXT_SELECTION_CHANGED
                || type == AccessibilityEvent.TYPE_VIEW_LONG_CLICKED
                || type == AccessibilityEvent.TYPE_VIEW_TEXT_TRAVERSED_AT_MOVEMENT_GRANULARITY
        val now = System.currentTimeMillis()
        if (!important && now - lastEventLogAt < 300) return
        lastEventLogAt = now
        val source = event.source
        val srcText = source?.text?.toString()
        val sel = if (source != null)
            "${source.textSelectionStart}/${source.textSelectionEnd}" else "?"
        Timber.d(
            "EVT %s pkg=%s cls=%s sel=%s srcText=%s evtText=%s",
            AccessibilityEvent.eventTypeToString(type),
            event.packageName,
            event.className,
            sel,
            srcText?.let { "\"${it.take(60)}\"" } ?: "null",
            event.text?.joinToString("|") { it.toString().take(60) } ?: "null"
        )
    }

    /** Count nodes/text-nodes of the active window (throttled). */
    private fun maybeLogTreeCensus() {
        val now = System.currentTimeMillis()
        if (now - lastCensusAt < 2000) return
        lastCensusAt = now
        logTreeCensus()
    }

    private fun logTreeCensus() {
        val root = try {
            rootInActiveWindow
        } catch (e: Exception) {
            Timber.d("CENSUS root=error(%s)", e.message)
            return
        }
        if (root == null) {
            Timber.d("CENSUS root=null")
            return
        }
        var total = 0
        var textNodes = 0
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.addLast(root)
        while (queue.isNotEmpty() && total < 5000) {
            val node = queue.removeFirst()
            total++
            if (!node.text.isNullOrBlank()) textNodes++
            for (i in 0 until node.childCount) {
                node.getChild(i)?.let { queue.addLast(it) }
            }
            node.recycle()
        }
        Timber.d("CENSUS nodes=%d textNodes=%d", total, textNodes)
    }

    /** Log the visible texts of the current tree (for diagnosing capture). */
    private fun dumpTreeTexts(limit: Int = 30) {
        val root = try {
            rootInActiveWindow
        } catch (e: Exception) {
            return
        } ?: return
        var count = 0
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.addLast(root)
        while (queue.isNotEmpty() && count < limit) {
            val node = queue.removeFirst()
            val nodeText = node.text?.toString()
            if (!nodeText.isNullOrBlank()) {
                Timber.d("  tree[%d]: \"%s\" editable=%b", count, nodeText.take(50), node.isEditable)
                count++
            }
            for (i in 0 until node.childCount) {
                node.getChild(i)?.let { queue.addLast(it) }
            }
            node.recycle()
        }
        Timber.d("  (tree dump: $count nodes with text)")
    }

    // ------------------------------------------------------------------
    // Floating fallback button
    // ------------------------------------------------------------------

    private fun showOverlay() {
        if (overlayView != null) return
        val button = ImageButton(this).apply {
            setImageResource(R.drawable.ic_baseline_lock_24)
            setPadding(dp(10), dp(10), dp(10), dp(10))
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.argb(230, 30, 30, 30))
                // light outline so the button stands out on any background
                setStroke(dp(2), Color.argb(255, 200, 200, 200))
            }
            contentDescription = getString(R.string.secure_copy)
            setOnClickListener { onOverlayClicked() }
        }
        val size = dp(44)
        val params = WindowManager.LayoutParams(
            size,
            size,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                    or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.RIGHT or Gravity.CENTER_VERTICAL
            x = dp(6)
        }
        try {
            windowManager.addView(button, params)
            overlayView = button
        } catch (e: Exception) {
            // some OEM ROMs restrict overlay windows
        }
    }

    private fun hideOverlay() {
        mainHandler.post {
            overlayView?.let {
                try {
                    windowManager.removeView(it)
                } catch (e: Exception) {
                    // already removed
                }
            }
            overlayView = null
        }
    }

    private fun onOverlayClicked() {
        // commit the captured text (user confirmed)
        commitPending()
    }
}
