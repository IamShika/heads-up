package com.headsup.assistant

import android.accessibilityservice.AccessibilityService
import android.graphics.Rect
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.util.Log
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo

/**
 * Looks for buttons a few times a second while the head cursor is on, so the cursor can snap to them.
 * It uses only where they are, never what they say, and keeps nothing.
 */
class ButtonFinder(private val service: AccessibilityService, private val cursorTitle: String) {
    private val thread = HandlerThread("buttons").apply { start() }
    private val worker = Handler(thread.looper)
    private val size = service.resources.displayMetrics

    @Volatile var boxes = emptyList<Box>()
        private set

    fun start() { worker.post(::look) }

    fun stop() { thread.quitSafely(); worker.removeCallbacksAndMessages(null) }

    private fun look() {
        // An app can close while it is being read, and that must not end the cursor.
        runCatching { boxes = findAll() }.onFailure { Log.w("HeadsUp", "Could not look for buttons", it) }
        worker.postDelayed(::look, EVERY)
    }

    private fun findAll(): List<Box> {
        val until = SystemClock.uptimeMillis() + LONGEST
        val windows = service.windows.filter { it.title?.toString() != cursorTitle }.sortedByDescending { it.layer }
        return reachable(windows.map { window ->
            WindowButtons(Rect().also(window::getBoundsInScreen).toBox(), window.type == AccessibilityWindowInfo.TYPE_APPLICATION,
                window.root?.let { buttonsIn(it, until) }.orEmpty())
        })
    }

    private fun buttonsIn(top: AccessibilityNodeInfo, until: Long): List<Box> {
        val found = mutableListOf<Box>()
        val waiting = ArrayDeque(listOf(top))
        while (waiting.isNotEmpty() && SystemClock.uptimeMillis() < until) {
            val node = waiting.removeFirst()
            if (!node.isVisibleToUser) continue
            if (node.isClickable || node.isCheckable || node.isEditable)
                Rect().also(node::getBoundsInScreen).toBox().takeIf { it.isButtonSize(size.widthPixels, size.heightPixels) }?.let(found::add)
            for (i in 0 until node.childCount) node.getChild(i)?.let(waiting::addLast)
        }
        return found
    }

    private fun Rect.toBox() = Box(left, top, right, bottom)

    private companion object {
        const val EVERY = 350L
        const val LONGEST = 600L // Very full pages are read only in part, so the phone stays quick.
    }
}
