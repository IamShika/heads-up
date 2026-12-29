package com.headsup.assistant

import android.Manifest.permission.RECORD_AUDIO
import android.graphics.Insets
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.widget.TextView
import java.util.concurrent.TimeUnit
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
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
class MainActivityTest {
    private val app = RuntimeEnvironment.getApplication()
    private val controller by lazy { Robolectric.buildActivity(MainActivity::class.java).setup() }
    private val content get() = controller.get().findViewById<ViewGroup>(android.R.id.content)

    @After fun cleanUp() {
        set(ActionService::class.java, "instance", null)
        set(ListenService::class.java, "status", null)
        set(ListenService::class.java, "wakes", 0)
    }

    @Test fun `the first start walks through every step`() {
        assertNotNull(find("Let it hear you"))
        shadowOf(app).grantPermissions(RECORD_AUDIO)
        waitABit()
        assertNotNull(find("Let it use the phone for you"))
        allowActions()
        waitABit()
        assertNotNull(find("Wake your planet"))
        find("Start")!!.performClick()
        assertEquals(ListenService::class.java.name, shadowOf(app).nextStartedService.component!!.className)
        set(ListenService::class.java, "status", ListenService.READY)
        waitABit()
        assertNotNull(find("Say \"heads up\""))
        set(ListenService::class.java, "wakes", 1)
        waitABit()
        find("Finish")!!.performClick()
        assertNotNull(find("What you can say"))
    }

    @Test fun `skipped setup does not come back, but can be shown again`() {
        find("Skip the setup")!!.performClick()
        assertNotNull(find("Allow the microphone")) // What is missing still shows on the page.
        val again = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        assertNull(find("Let it hear you", again.findViewById(android.R.id.content)))
        find("Show the setup again")!!.performClick()
        assertNotNull(find("Let it hear you"))
    }

    @Test fun `setup is not stuck when listening could not start`() {
        shadowOf(app).grantPermissions(RECORD_AUDIO)
        allowActions()
        set(ListenService::class.java, "status", "Could not load the speech model. Free some space, then press Stop and Start.")
        waitABit()
        find("Stop")!!.performClick()
        assertEquals(ListenService::class.java.name, shadowOf(app).nextStoppedService.component!!.className)
    }

    @Test fun `help for the grey switch stays open after a trip to the settings`() {
        shadowOf(app).grantPermissions(RECORD_AUDIO)
        find("Is the switch grey?")!!.performClick()
        assertTrue(find("App settings")!!.isShown)
        controller.pause().resume()
        assertTrue(find("App settings")!!.isShown)
    }

    @Test fun `the simple look stands still`() {
        assertTrue(moves(app))
        find("Skip the setup")!!.performClick()
        (find("Simple look")!!.parent.parent as View).performClick()
        assertTrue(simpleLook(app))
        assertTrue(!moves(app))
        assertNotNull(Robolectric.buildActivity(MainActivity::class.java).setup().get())
    }

    @Test fun `the page scrolls below the bar, so a touch on the bar cannot press a hidden button`() {
        find("Skip the setup")!!.performClick()
        waitABit()
        val bar = find("Heads Up")!!.parent as View
        assertTrue(bar.height > 0 && scroll(content)!!.top >= bar.bottom)
    }

    @Test fun `the small planet lands in the middle of the bar, below the phone's status bar`() {
        find("Skip the setup")!!.performClick()
        waitABit()
        content.dispatchApplyWindowInsets(WindowInsets.Builder().setSystemWindowInsets(Insets.of(0, 112, 0, 60)).build())
        content.measure(View.MeasureSpec.makeMeasureSpec(content.width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(content.height, View.MeasureSpec.EXACTLY))
        content.layout(0, 0, content.width, content.height)
        scroll(content)!!.scrollTo(0, 3000)
        val bar = find("Heads Up")!!.parent as View
        val orb = (bar.parent as ViewGroup).let { all -> (0 until all.childCount).map(all::getChildAt).first { it is OrbView } }
        assertEquals("the bar starts below the status bar", 112, bar.top)
        assertEquals(bar.top + bar.height / 2f, orb.y + orb.height / 2f, 1f)
        assertTrue("inside the screen", orb.x + orb.width / 2f < content.width)
    }

    private fun allowActions() = set(ActionService::class.java, "instance", Robolectric.setupService(ActionService::class.java))
    private fun waitABit() = ShadowLooper.idleMainLooper(300, TimeUnit.MILLISECONDS)

    private fun find(words: String, from: View = content): TextView? = when {
        from is TextView && from.text.toString() == words -> from
        from is ViewGroup -> (0 until from.childCount).firstNotNullOfOrNull { find(words, from.getChildAt(it)) }
        else -> null
    }

    private fun scroll(from: View): View? = when (from) {
        is android.widget.ScrollView -> from
        is ViewGroup -> (0 until from.childCount).firstNotNullOfOrNull { scroll(from.getChildAt(it)) }
        else -> null
    }

    private fun set(owner: Class<*>, field: String, value: Any?) =
        owner.getDeclaredField(field).apply { isAccessible = true }.set(null, value)
}
