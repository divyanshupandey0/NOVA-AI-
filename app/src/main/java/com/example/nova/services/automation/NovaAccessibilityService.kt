package com.example.nova.services.automation

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

data class AccessibleUiElement(
    val label: String,
    val className: String,
    val isClickable: Boolean,
    val isEditable: Boolean,
    val bounds: Rect
)

enum class ScrollDirection {
    DOWN, UP, LEFT, RIGHT
}

/**
 * Opt-in AccessibilityService strictly disabled until explicitly enabled by the user
 * in Android Accessibility Settings AND consented inside NOVA Settings.
 * Executes explicit user-triggered navigation, UI inspection, tapping, scrolling, and text entry.
 */
class NovaAccessibilityService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // On-demand inspection only; no background scraping.
    }

    override fun onInterrupt() {}

    override fun onDestroy() {
        if (instance === this) {
            instance = null
        }
        super.onDestroy()
    }

    fun performBack(): Boolean = performGlobalAction(GLOBAL_ACTION_BACK)
    fun performHome(): Boolean = performGlobalAction(GLOBAL_ACTION_HOME)
    fun performRecents(): Boolean = performGlobalAction(GLOBAL_ACTION_RECENTS)
    fun openNotificationsShade(): Boolean = performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS)
    fun openQuickSettingsShade(): Boolean = performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS)

    fun inspectVisibleText(maxItems: Int = 35): List<String> {
        val root = rootInActiveWindow ?: return emptyList()
        val collected = LinkedHashSet<String>()
        traverseNodes(root) { node ->
            val label = node.extractDisplayLabel()
            if (label.isNotBlank()) {
                collected.add(label)
            }
            collected.size < maxItems
        }
        return collected.toList()
    }

    fun inspectClickableElements(maxItems: Int = 25): List<AccessibleUiElement> {
        val root = rootInActiveWindow ?: return emptyList()
        val elements = mutableListOf<AccessibleUiElement>()
        traverseNodes(root) { node ->
            val label = node.extractDisplayLabel()
            if ((node.isClickable || node.isEditable) && label.isNotBlank()) {
                val rect = Rect()
                node.getBoundsInScreen(rect)
                elements.add(
                    AccessibleUiElement(
                        label = label,
                        className = node.className?.toString().orEmpty(),
                        isClickable = node.isClickable,
                        isEditable = node.isEditable,
                        bounds = rect
                    )
                )
            }
            elements.size < maxItems
        }
        return elements
    }

    fun findMatchingClickableNode(query: String): AccessibilityNodeInfo? {
        val root = rootInActiveWindow ?: return null
        val target = query.trim()
        if (target.isBlank()) return null

        var exactMatch: AccessibilityNodeInfo? = null
        var partialMatch: AccessibilityNodeInfo? = null
        traverseNodes(root) { node ->
            val label = node.extractDisplayLabel()
            if (label.isNotBlank()) {
                if (label.equals(target, ignoreCase = true)) {
                    exactMatch = node
                    return@traverseNodes false
                } else if (partialMatch == null && label.contains(target, ignoreCase = true)) {
                    partialMatch = node
                }
            }
            true
        }
        return exactMatch ?: partialMatch
    }

    fun tapNodeOrBounds(node: AccessibilityNodeInfo): Boolean {
        var current: AccessibilityNodeInfo? = node
        while (current != null) {
            if (current.isClickable) {
                if (current.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                    return true
                }
            }
            current = current.parent
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            val rect = Rect()
            node.getBoundsInScreen(rect)
            if (!rect.isEmpty) {
                return performGestureTap(rect.centerX().toFloat(), rect.centerY().toFloat())
            }
        }
        return false
    }

    fun scroll(direction: ScrollDirection): Boolean {
        val root = rootInActiveWindow ?: return false
        val scrollable = findFirstNode(root) { it.isScrollable }
        if (scrollable != null) {
            val action = when (direction) {
                ScrollDirection.DOWN, ScrollDirection.RIGHT -> AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
                ScrollDirection.UP, ScrollDirection.LEFT -> AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
            }
            if (scrollable.performAction(action)) return true
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            val metrics = resources.displayMetrics
            val cx = metrics.widthPixels * 0.5f
            val cy = metrics.heightPixels * 0.5f
            val (sx, sy, ex, ey) = when (direction) {
                ScrollDirection.DOWN -> listOf(cx, metrics.heightPixels * 0.72f, cx, metrics.heightPixels * 0.28f)
                ScrollDirection.UP -> listOf(cx, metrics.heightPixels * 0.28f, cx, metrics.heightPixels * 0.72f)
                ScrollDirection.RIGHT -> listOf(metrics.widthPixels * 0.8f, cy, metrics.widthPixels * 0.2f, cy)
                ScrollDirection.LEFT -> listOf(metrics.widthPixels * 0.2f, cy, metrics.widthPixels * 0.8f, cy)
            }
            val path = Path().apply {
                moveTo(sx, sy)
                lineTo(ex, ey)
            }
            val stroke = GestureDescription.StrokeDescription(path, 0L, 280L)
            return dispatchGesture(
                GestureDescription.Builder().addStroke(stroke).build(),
                null,
                null
            )
        }
        return false
    }

    fun typeText(text: String): Boolean {
        val root = rootInActiveWindow ?: return false
        val focused = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
        val editable = if (focused != null && focused.isEditable) {
            focused
        } else {
            findFirstNode(root) { it.isEditable }
        } ?: return false

        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        return editable.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
    }

    private fun performGestureTap(x: Float, y: Float): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return false
        val path = Path().apply { moveTo(x, y) }
        val stroke = GestureDescription.StrokeDescription(path, 0L, 60L)
        return dispatchGesture(
            GestureDescription.Builder().addStroke(stroke).build(),
            null,
            null
        )
    }

    private fun findFirstNode(
        node: AccessibilityNodeInfo,
        predicate: (AccessibilityNodeInfo) -> Boolean
    ): AccessibilityNodeInfo? {
        if (predicate(node)) return node
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val hit = findFirstNode(child, predicate)
            if (hit != null) return hit
        }
        return null
    }

    private fun traverseNodes(
        node: AccessibilityNodeInfo,
        visitor: (AccessibilityNodeInfo) -> Boolean
    ): Boolean {
        if (!visitor(node)) return false
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            if (!traverseNodes(child, visitor)) return false
        }
        return true
    }

    private fun AccessibilityNodeInfo.extractDisplayLabel(): String {
        val textStr = text?.toString()?.trim().orEmpty()
        if (textStr.isNotBlank()) return textStr
        return contentDescription?.toString()?.trim().orEmpty()
    }

    companion object {
        @Volatile
        var instance: NovaAccessibilityService? = null
            private set
    }
}
