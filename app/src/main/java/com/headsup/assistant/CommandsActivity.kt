package com.headsup.assistant

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.widget.LinearLayout

/** The words of a command with a hint of what may follow them. */
fun example(spoken: Spoken): String {
    val words = spoken.phrases.firstOrNull() ?: return "(off)"
    return words + when (spoken.kind) {
        Kind.PLAIN -> ""
        Kind.SWITCH -> " [on, off]"
        Kind.APP -> " [app name]"
        Kind.TIMER -> " [five minutes]"
    }
}

/** Every command. A touch opens it to change its name and words. */
class CommandsActivity : Activity() {
    private val ui by lazy { Ui(this) }
    private lateinit var page: LinearLayout

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        page = spacePage()
    }

    override fun onResume() {
        super.onResume()
        page.removeAllViews()
        page.add(ui.headline("Commands"))
        page.add(ui.body("Touch one to change its name and what you say for it."), above = 4)
        page.add(ui.primaryButton("Add your own command") { edit(null) }, above = 20)
        val all = commandStore(this).all()
        section("Your commands", all.filter { it.isOwn })
        section("After \"heads up\"", all.filter { !it.isOwn && Mode.COMMAND in it.modes })
        section("While the head cursor is on", all.filter { Mode.COMMAND !in it.modes })
    }

    private fun section(title: String, commands: List<Spoken>) {
        if (commands.isEmpty()) return
        page.add(ui.glass(title) {
            for (spoken in commands) add(ui.openRow(example(spoken), spoken.name) { edit(spoken.id) }, above = 4)
        }, above = 32)
    }

    private fun edit(id: String?) = startActivity(Intent(this, EditActivity::class.java).putExtra(EditActivity.ID, id))
}
