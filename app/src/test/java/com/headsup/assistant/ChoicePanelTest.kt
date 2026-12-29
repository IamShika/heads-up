package com.headsup.assistant

import android.view.View
import android.view.ViewGroup
import android.view.WindowManager.LayoutParams
import android.view.WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
import android.view.WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
import android.view.WindowManager.LayoutParams.WRAP_CONTENT
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

/** Checks the windows themselves: their size, and that they do nothing to the screen behind them. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29], qualifiers = "w411dp-h891dp-xhdpi")
class ChoicePanelTest {
    private val panel = ChoicePanel(Robolectric.setupService(ActionService::class.java))
    private val apps = List(3) { AppEntry("App $it", "com.example.app$it/x.Main") }

    private fun window(): LayoutParams {
        val view = ChoicePanel::class.java.getDeclaredField("shown").apply { isAccessible = true }.get(panel) as View
        // Android itself adds the hardware drawing flag to every window.
        return (view.layoutParams as LayoutParams).apply { flags = flags and LayoutParams.FLAG_HARDWARE_ACCELERATED.inv() }
    }

    @Test fun `scroll bubble is only as big as its words and lets touches through`() {
        panel.showMessage("Scroll mode")
        assertEquals(WRAP_CONTENT to WRAP_CONTENT, window().width to window().height)
        assertEquals(FLAG_NOT_FOCUSABLE or FLAG_NOT_TOUCHABLE, window().flags)
        assertEquals(LayoutParams.TYPE_ACCESSIBILITY_OVERLAY, window().type)
    }

    @Test fun `listening dot is tiny and lets touches through`() {
        panel.showDot()
        assertTrue("size ${window().width} x ${window().height}", window().width in 1..80 && window().height in 1..80) // 40 dp
        assertEquals(FLAG_NOT_FOCUSABLE or FLAG_NOT_TOUCHABLE, window().flags)
    }

    @Test fun `choices can be tapped and do not dim or cover the screen`() {
        panel.showChoices("you tube", apps, {}, {})
        assertEquals(WRAP_CONTENT, window().height)
        assertTrue("width ${window().width}", window().width in 1 until 822)
        assertEquals(FLAG_NOT_FOCUSABLE, window().flags)
    }

    @Test fun `all apps leaves part of the screen free`() {
        panel.showAllApps(apps) {}
        assertTrue("height ${window().height}", window().height in 1 until 1782)
        assertEquals(FLAG_NOT_FOCUSABLE, window().flags)
    }

    @Test fun `both sheets open fully`() {
        for (open in listOf<() -> Unit>({ panel.showChoices("you tube", apps, {}, {}) }, { panel.showAllApps(apps) {} })) {
            open()
            ShadowLooper.idleMainLooper(2, java.util.concurrent.TimeUnit.SECONDS)
            val sheet = ChoicePanel::class.java.getDeclaredField("shown").apply { isAccessible = true }.get(panel) as ViewGroup
            assertEquals(1f, sheet.javaClass.getDeclaredField("opened").apply { isAccessible = true }.get(sheet))
            for (i in 0 until sheet.childCount) assertEquals(1f, sheet.getChildAt(i).alpha)
        }
    }
}
