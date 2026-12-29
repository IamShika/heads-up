package com.headsup.assistant

import android.content.Intent
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.TextView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
import org.robolectric.shadows.ShadowAlertDialog
import org.robolectric.shadows.ShadowLooper

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29], qualifiers = "w411dp-h891dp-xhdpi")
class EditActivityTest {
    private val app = RuntimeEnvironment.getApplication()
    private val store = commandStore(app)

    private fun open(id: String?) = Robolectric.buildActivity(EditActivity::class.java, Intent().putExtra(EditActivity.ID, id)).setup()
    private fun views(from: View): List<View> = listOf(from) + ((from as? ViewGroup)?.let { g -> (0 until g.childCount).flatMap { views(g.getChildAt(it)) } }.orEmpty())
    private fun EditActivity.all() = views(findViewById(android.R.id.content))
    private fun EditActivity.press(text: String) { all().first { it is TextView && it.text.toString() == text && it.hasOnClickListeners() }.performClick(); ShadowLooper.idleMainLooper() }
    private fun EditActivity.type(field: Int, text: String) = all().filterIsInstance<EditText>()[field].setText(text)
    private fun EditActivity.shows(text: String) = all().any { it is TextView && text in it.text }
    private fun EditActivity.addAction(title: String) {
        press("Add an action")
        val dialog = shadowOf(ShadowAlertDialog.getLatestAlertDialog())
        dialog.clickOnItem(dialog.items.indexOf(title))
        ShadowLooper.idleMainLooper()
    }

    @Test fun `a new command is made from words and actions`() {
        val page = open(null).get()
        page.press("Save")
        assertFalse("empty commands are not saved", page.isFinishing)
        page.type(0, "Good night")
        page.type(1, "Good  Night")
        page.press("Add")
        page.addAction("Mute the phone")
        page.addAction("Lock the screen")
        page.press("Save")
        assertTrue(page.isFinishing)
        val made = store.all().first()
        assertEquals("Good night" to listOf("good night"), made.name to made.phrases)
        assertEquals(Command.Run(listOf(Command.Mute(true), Command.Lock)), Phrasebook(store.all()).parse("good night"))
    }

    @Test fun `unknown and taken words are refused with a reason`() {
        val page = open(null).get()
        page.type(1, "hello gojo")
        page.press("Add")
        assertTrue(page.shows("I can't hear the word \"gojo\""))
        page.type(1, "go home")
        page.press("Add")
        assertTrue(page.shows("already belongs to \"Go home\""))
    }

    @Test fun `a built in command is renamed and brought back`() {
        val page = open("lock").get()
        assertFalse("its action is fixed", page.shows("What it does"))
        page.type(1, "sleep now")
        page.press("Save") // Words still in the field are not lost.
        assertEquals(Command.Lock, Phrasebook(store.all()).parse("sleep now"))
        open("lock").get().press("Back to the first words")
        assertNull(Phrasebook(store.all()).parse("sleep now"))
    }

    @Test fun `turning the phone keeps what was not saved yet`() {
        val controller = open(null)
        controller.get().run { type(0, "Music"); type(1, "music time"); press("Add"); addAction("Play or pause") }
        val page = controller.recreate().get()
        assertTrue(page.shows("\"music time\"") && page.shows("1. Play or pause"))
        page.press("Save")
        assertEquals("Music", store.all().first().name)
    }

    @Test fun `the list shows own commands and opens the editor`() {
        store.put(Spoken("my1", "Good night", listOf("good night"), Command.Run(listOf(Command.Lock))))
        val list = Robolectric.buildActivity(CommandsActivity::class.java).setup().get()
        val row = views(list.findViewById(android.R.id.content)).first { it is TextView && it.text.toString() == "good night" }
        assertNotNull(row)
        (row.parent as View).performClick()
        assertEquals("my1", shadowOf(list).nextStartedActivity.getStringExtra(EditActivity.ID))
    }
}
