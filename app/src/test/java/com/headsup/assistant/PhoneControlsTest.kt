package com.headsup.assistant

import android.accessibilityservice.AccessibilityService
import android.app.AppOpsManager
import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.media.AudioManager
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import java.util.concurrent.TimeUnit
import org.junit.After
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
import org.robolectric.shadows.ShadowLooper

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29], qualifiers = "w411dp-h891dp-xhdpi")
class PhoneControlsTest {
    private val service = Robolectric.setupService(ActionService::class.java)
    init { ActionService::class.java.getDeclaredField("instance").apply { isAccessible = true }.set(null, service) }
    @After fun cleanUp() = ActionService::class.java.getDeclaredField("instance").apply { isAccessible = true }.set(null, null)
    private val context = RuntimeEnvironment.getApplication()
    private val app = shadowOf(context)
    private val audio = context.getSystemService(AudioManager::class.java)
    private val streams = listOf(AudioManager.STREAM_RING, AudioManager.STREAM_NOTIFICATION, AudioManager.STREAM_MUSIC)
    private fun volumes() = streams.map(audio::getStreamVolume)
    private fun set(vararg volumes: Int) = streams.zip(volumes.toList()).forEach { (stream, volume) -> audio.setStreamVolume(stream, volume, 0) }
    private fun passes(ms: Long) = ShadowLooper.idleMainLooper(ms, TimeUnit.MILLISECONDS)
    private fun does(command: Command) = service.perform(command, emptyList())

    @Test fun `unmute brings back the volumes from before, also after muting twice`() {
        set(5, 0, 9)
        val alarm = audio.getStreamVolume(AudioManager.STREAM_ALARM)
        assertTrue(does(Command.Mute(true)))
        assertEquals(listOf(0, 0, 0), volumes())
        assertEquals("alarms still ring", alarm, audio.getStreamVolume(AudioManager.STREAM_ALARM))
        does(Command.Mute(true))
        does(Command.Mute(false))
        assertEquals(listOf(5, 0, 9), volumes())
    }

    @Test fun `music turned up while muted keeps its new volume`() {
        set(5, 4, 9)
        does(Command.Mute(true))
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, 2, 0)
        does(Command.Mute(false))
        assertEquals(listOf(5, 4, 2), volumes())
    }

    @Test fun `wifi that is already on needs no settings page`() {
        Settings.Global.putInt(context.contentResolver, Settings.Global.WIFI_ON, 1)
        assertTrue(does(Command.Switch(Switchable.WIFI, true)))
        assertNull(app.nextStartedActivity)
    }

    @Test fun `bluetooth opens its page, and goes back only when the phone says it changed`() {
        Settings.Global.putInt(context.contentResolver, Settings.Global.BLUETOOTH_ON, 0)
        does(Command.Switch(Switchable.BLUETOOTH, null))
        assertEquals(Settings.ACTION_BLUETOOTH_SETTINGS, app.nextStartedActivity.action)
        passes(1000)
        assertTrue(shadowOf(service).globalActionsPerformed.isEmpty())
        Settings.Global.putInt(context.contentResolver, Settings.Global.BLUETOOTH_ON, 1)
        passes(1000)
        assertEquals(listOf(AccessibilityService.GLOBAL_ACTION_BACK), shadowOf(service).globalActionsPerformed)
    }

    @Test fun `if the switch is never found, the page stays open for the user`() {
        does(Command.Switch(Switchable.WIFI, true))
        passes(20_000)
        assertTrue(shadowOf(service).globalActionsPerformed.isEmpty())
    }

    @Test fun `the first switch on the page counts, and only if it shows the right state`() {
        fun node(checkable: Boolean, checked: Boolean = false) = AccessibilityNodeInfo.obtain().apply { isCheckable = checkable; isChecked = checked; isVisibleToUser = true }
        val main = node(true, checked = true)
        val other = node(true, checked = false)
        val row = node(false).also { shadowOf(it).addChild(main) }
        val page = node(false).also { shadowOf(it).addChild(row); shadowOf(it).addChild(other) }
        assertEquals(main, findSwitch(page, on = true))
        assertNull("never another switch further down", findSwitch(page, on = false))
    }

    @Test fun `steps run one after another and wait for the screen`() {
        does(Command.Run(listOf(Command.Home, Command.Wait, Command.Back)))
        assertEquals(1, shadowOf(service).globalActionsPerformed.size)
        passes(700)
        assertEquals(1, shadowOf(service).globalActionsPerformed.size)
        passes(1100)
        assertEquals(listOf(AccessibilityService.GLOBAL_ACTION_HOME, AccessibilityService.GLOBAL_ACTION_BACK), shadowOf(service).globalActionsPerformed)
    }

    @Test fun `stop ends the steps, and a step that fails ends them too`() {
        does(Command.Run(listOf(Command.Home, Command.Back)))
        does(Command.Stop)
        passes(5000)
        assertEquals(1, shadowOf(service).globalActionsPerformed.size)
        assertFalse(does(Command.Run(listOf(Command.Click, Command.Back))))
        passes(5000)
        assertEquals(1, shadowOf(service).globalActionsPerformed.size)
    }

    @Test fun `an action without permission opens the right page and changes nothing`() {
        mayChangeSettings(false)
        assertFalse(does(Command.Switch(Switchable.AUTO_ROTATE, true)))
        assertEquals(Settings.ACTION_MANAGE_WRITE_SETTINGS, app.nextStartedActivity.action)
        mayChangeSettings(true)
        assertTrue(does(Command.Switch(Switchable.AUTO_ROTATE, true)))
        assertEquals(1, Settings.System.getInt(context.contentResolver, Settings.System.ACCELEROMETER_ROTATION))
        assertTrue(does(Command.Brightness(Change.MOST)))
        assertTrue(does(Command.Brightness(Change.DOWN)))
        assertTrue(Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS) in 100..200)
    }

    private fun mayChangeSettings(yes: Boolean) = shadowOf(context.getSystemService(AppOpsManager::class.java))
        .setMode(AppOpsManager.OPSTR_WRITE_SETTINGS, android.os.Process.myUid(), context.packageName, if (yes) AppOpsManager.MODE_ALLOWED else AppOpsManager.MODE_ERRORED)

    private fun install(id: String) {
        val main = ComponentName(id, "$id.Main")
        shadowOf(context.packageManager).run {
            installPackage(PackageInfo().apply { packageName = id; applicationInfo = ApplicationInfo().apply { packageName = id; nonLocalizedLabel = id } })
            addOrUpdateActivity(ActivityInfo().apply { packageName = id; name = main.className; applicationInfo = ApplicationInfo().apply { packageName = id } })
            addIntentFilterForActivity(main, IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER); addCategory(Intent.CATEGORY_DEFAULT) })
        }
    }

    private fun opens(id: String) = service.onAccessibilityEvent(AccessibilityEvent.obtain(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED).apply { packageName = id })

    @Test fun `previous app goes to the one before, and from the home screen to the last one`() {
        assertFalse(does(Command.PreviousApp))
        install("com.one"); install("com.two")
        opens("com.one"); opens("com.two")
        does(Command.PreviousApp)
        assertEquals("com.one", app.nextStartedActivityForResult.intent.component!!.packageName)
        opens("com.launcher")
        does(Command.PreviousApp)
        assertEquals("com.two", app.nextStartedActivityForResult.intent.component!!.packageName)
    }
}
