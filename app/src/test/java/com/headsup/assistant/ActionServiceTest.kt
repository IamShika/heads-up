package com.headsup.assistant

import android.Manifest
import android.accessibilityservice.AccessibilityService
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.provider.AlarmClock
import android.view.View
import android.view.WindowManager.LayoutParams
import android.view.accessibility.AccessibilityEvent
import com.google.mediapipe.tasks.core.logging.TasksStatsLoggerFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowBuild
import org.robolectric.shadows.ShadowLooper
import org.robolectric.shadows.ShadowToast

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29])
class ActionServiceTest {
    private val service = Robolectric.setupService(ActionService::class.java)
    private val app = shadowOf(RuntimeEnvironment.getApplication())
    private val apps = listOf(AppEntry("CapCut", "com.capcut/.Main"), AppEntry("K PLUS", "com.bank/.Main"))

    @Test fun `open uses the whole screen and pop a floating window`() {
        assertTrue(service.perform(Command.Open("cap cut"), apps))
        assertNull(app.nextStartedActivityForResult.options)
        assertTrue(service.perform(Command.Open("cap cut", floating = true), apps))
        val started = app.nextStartedActivityForResult
        assertEquals("com.capcut", started.intent.component!!.packageName)
        assertEquals(5, started.options.getInt("android.activity.windowingMode"))
    }

    @Test fun `pop uses the own floating mode of OPPO phones`() {
        ShadowBuild.setManufacturer("OPPO")
        service.perform(Command.Open("cap cut", floating = true), apps)
        assertEquals(100, app.nextStartedActivityForResult.options.getInt("android.activity.windowingMode"))
    }

    @Test fun `timer stop opens the clock while a timer runs and silences it after`() {
        service.perform(Command.Timer(60), apps)
        assertEquals(AlarmClock.ACTION_SET_TIMER, app.nextStartedActivity.action)
        service.perform(Command.StopTimer, apps)
        assertEquals(AlarmClock.ACTION_SHOW_TIMERS, app.nextStartedActivity.action)
        ShadowLooper.idleMainLooper(61, java.util.concurrent.TimeUnit.SECONDS)
        service.perform(Command.StopTimer, apps)
        assertEquals(AlarmClock.ACTION_DISMISS_TIMER, app.nextStartedActivity.action)
    }

    @Test fun `lock asks Android to lock the screen`() {
        service.perform(Command.Lock, apps)
        assertEquals(listOf(AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN), shadowOf(service).globalActionsPerformed)
    }

    @Test fun `cursor without camera permission opens the app to ask for it`() {
        assertFalse(service.perform(Command.Cursor, apps))
        assertEquals(MainActivity::class.java.name, app.nextStartedActivity.component!!.className)
        assertFalse(service.cursorOn)
    }

    @Test fun `cursor commands do nothing while the cursor is off`() {
        for (command in listOf(Command.Click, Command.Reset, Command.Calibrate, Command.Exit)) assertFalse("$command", service.perform(command, apps))
    }

    @Test fun `cursor window covers the screen, never takes touches, and goes away on stop`() {
        app.grantPermissions(Manifest.permission.CAMERA)
        assertTrue(service.perform(Command.Cursor, apps))
        val cursor = ActionService::class.java.getDeclaredMethod("getCursor").apply { isAccessible = true }.invoke(service)
        val view = HeadCursor::class.java.getDeclaredField("view").apply { isAccessible = true }
        val window = (view.get(cursor) as View).layoutParams as LayoutParams
        assertEquals(LayoutParams.TYPE_ACCESSIBILITY_OVERLAY, window.type)
        assertEquals(LayoutParams.MATCH_PARENT to LayoutParams.MATCH_PARENT, window.width to window.height)
        for ((name, flag) in mapOf("dim" to LayoutParams.FLAG_DIM_BEHIND, "secure" to LayoutParams.FLAG_SECURE)) assertEquals(name, 0, window.flags and flag)
        assertTrue(window.flags and LayoutParams.FLAG_NOT_TOUCHABLE != 0 && window.flags and LayoutParams.FLAG_NOT_FOCUSABLE != 0)
        assertTrue("head movement does not keep the screen on by itself", window.flags and LayoutParams.FLAG_KEEP_SCREEN_ON != 0)
        assertFalse("no click during the first calibration", service.perform(Command.Click, apps))
        assertFalse("no double tap either", service.perform(Command.DoubleTap, apps))
        service.perform(Command.Stop, apps)
        assertFalse(service.cursorOn)
        assertNull(view.get(cursor))
    }

    private fun opens(id: String, label: String) {
        shadowOf(RuntimeEnvironment.getApplication().packageManager).installPackage(PackageInfo().apply {
            packageName = id
            applicationInfo = ApplicationInfo().apply { packageName = id; nonLocalizedLabel = label }
        })
        service.onAccessibilityEvent(AccessibilityEvent.obtain(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED).apply { packageName = id })
    }

    @Test fun `turns itself off when a bank opens, and only then`() {
        opens("com.video", "YouTube")
        assertFalse(ActionService.offForBank)
        opens("com.kasikorn.app", "K PLUS")
        assertTrue(ActionService.offForBank)
        assertTrue("tells the user how to get it back", ShadowToast.getTextOfLatestToast().contains("K PLUS"))
    }

    @Test fun `a bank the user unmarked changes nothing`() {
        BankChoices(service).set("com.kasikorn.app", false)
        opens("com.kasikorn.app", "K PLUS")
        assertFalse(ActionService.offForBank)
    }

    @Test fun `the face library starts and finishes without its usage reporting`() {
        val stats = TasksStatsLoggerFactory.create(RuntimeEnvironment.getApplication(), "FaceLandmarker", "VIDEO")
        stats.logSessionStart()
        stats.recordCpuInputArrival(1)
        stats.recordInvocationEnd(1)
        stats.logSessionEnd()
        ShadowLooper.idleMainLooper()
        Thread.sleep(500) // It works on its own thread, where an error would end the whole app.
    }
}
