package com.headsup.assistant

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.InputType
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.inputmethod.EditorInfo
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import java.io.IOException
import java.util.concurrent.FutureTask
import kotlin.concurrent.thread

/** Changes one command: its name, the words for it, and for own commands also what it does. */
class EditActivity : Activity() {
    private val ui by lazy { Ui(this) }
    private val store by lazy { commandStore(this) }
    private val main = Handler(Looper.getMainLooper())
    private lateinit var id: String
    private lateinit var name: EditText
    private lateinit var words: EditText
    private lateinit var message: TextView
    private lateinit var orb: OrbView
    private lateinit var phraseList: LinearLayout
    private lateinit var stepList: LinearLayout
    private val phrases = mutableListOf<String>()
    private val steps = mutableListOf<Command>()
    private var before: Any? = null
    /** Until when the editor waits for a spoken phrase. 0 means it does not. */
    private var listenUntil = 0L

    /** Reading the word list takes a moment, so it starts early. Null if this phone cannot read it: then every word is accepted. */
    private val vocabulary = FutureTask {
        try {
            Vocabulary.read(assets.open("model-en-us/graph/Gr.fst"))
        } catch (e: IOException) {
            Log.w("HeadsUp", "No word list", e)
            null
        }
    }

    private val standard get() = BUILT_IN.find { it.id == id }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        thread { vocabulary.run() }
        id = state?.getString(ID) ?: intent.getStringExtra(ID) ?: "$OWN${System.currentTimeMillis()}"
        val saved = store.all().find { it.id == id }
        before = saved?.let { listOf(it.name, it.phrases, (it.command as? Command.Run)?.steps.orEmpty()) } ?: listOf("", emptyList<String>(), emptyList<Command>())
        phrases += state?.getStringArrayList(PHRASES) ?: saved?.phrases.orEmpty()
        steps += state?.getStringArrayList(STEPS)?.mapNotNull(::stepFromText) ?: (saved?.command as? Command.Run)?.steps.orEmpty()
        build(state?.getString(NAME) ?: saved?.name.orEmpty())
        drawPhrases()
        if (standard == null) drawSteps()
    }

    override fun onSaveInstanceState(state: Bundle) {
        super.onSaveInstanceState(state)
        state.putString(ID, id)
        state.putString(NAME, name.text.toString())
        state.putStringArrayList(PHRASES, ArrayList(phrases))
        state.putStringArrayList(STEPS, ArrayList(steps.map(::stepToText)))
    }

    override fun onResume() {
        super.onResume()
        // The place was chosen in another app, and this page may have been rebuilt since.
        picked?.let { addStep(it) }
        picked = null
    }

    override fun onPause() {
        stopListening()
        super.onPause()
    }

    private fun build(title: String) {
        val page = spacePage()
        page.add(ui.headline(if (standard == null) "Your command" else "Change a command"))
        name = field("Name, for example \"Music time\"", title)
        page.add(ui.glass("Name") { add(name, above = 8) }, above = 20)

        phraseList = ui.column()
        words = field("New words", "").apply {
            imeOptions = EditorInfo.IME_ACTION_DONE
            setOnEditorActionListener { _, _, _ -> addWords(); true }
        }
        message = ui.small("").apply { accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE; visibility = View.GONE }
        orb = OrbView(this, tint = R.color.dot, night = R.color.sun_shade) { OrbLook(1f, ListenService.teach == null, ListenService.loudness) }.apply { startLit(); visibility = View.GONE }
        page.add(ui.glass("What you say") {
            when (standard?.kind) {
                Kind.SWITCH -> "Say it alone to change it, or add \"on\" or \"off\"."
                Kind.APP -> "The app name follows these words."
                Kind.TIMER -> "The time follows these words, like \"five minutes\"."
                else -> null
            }?.let { add(ui.small(it), above = 4) }
            add(phraseList, above = 4)
            add(words, above = 8)
            add(ui.row().apply {
                addView(orb, LinearLayout.LayoutParams(ui.dp(56), ui.dp(56)))
                addView(message, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            }, above = 4)
            add(ui.row().apply {
                addView(ui.quietButton("Say it") { sayIt() }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { marginEnd = ui.dp(8) })
                addView(ui.quietButton("Add") { addWords() }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            }, above = 8)
        }, above = 24)

        stepList = ui.column()
        if (standard == null) page.add(ui.glass("What it does") {
            add(stepList, above = 4)
            add(ui.quietButton("Add an action") { chooseAction() }, above = 8)
            add(ui.textButton("Try it now") { tryIt() }, above = 4)
        }, above = 24)

        page.add(ui.primaryButton("Save") { save() }, above = 28)
        if (store.isChanged(id)) page.add(ui.textButton(if (standard == null) "Delete this command" else "Back to the first words") {
            store.remove(id)
            finish()
        }, above = 4)
    }

    private fun field(hint: String, text: String) = EditText(this).apply {
        this.hint = hint
        setText(text)
        textSize = 16f
        inputType = InputType.TYPE_CLASS_TEXT
        setTextColor(getColor(R.color.on_surface))
        setHintTextColor(getColor(R.color.on_surface_soft))
        background = ui.shape(R.color.group, 14).apply { setStroke(ui.dp(1), getColor(R.color.outline)) }
        setPadding(ui.dp(16), 0, ui.dp(16), 0)
        minHeight = ui.dp(52)
    }

    private fun tell(text: String) {
        message.text = text
        message.visibility = if (text.isEmpty()) View.GONE else View.VISIBLE
    }

    // Words

    private fun drawPhrases() {
        phraseList.removeAllViews()
        if (phrases.isEmpty()) phraseList.add(ui.body(if (standard == null) "Nothing yet." else "Nothing. This command is off."), above = 4)
        for (phrase in phrases) phraseList.add(line("\"$phrase\"", "Remove \"$phrase\"") { phrases.remove(phrase); drawPhrases() })
    }

    private fun line(text: String, removeText: String, remove: () -> Unit) = ui.row().apply {
        addView(ui.strong(text), LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        addView(ui.iconButton(R.drawable.ic_delete, removeText, remove))
    }

    /** Returns false if there are words in the field that cannot be used. */
    private fun addWords(): Boolean {
        val said = normalize(words.text.toString())
        val known = vocabulary.get()
        val problem = Phrasebook(store.all()).problem(said, id) { known == null || it in known }
        if (problem != null) {
            tell(problem)
            return false
        }
        if (said !in phrases) phrases += said
        words.setText("")
        tell("")
        drawPhrases()
        return true
    }

    private fun sayIt() {
        if (listenUntil != 0L) return stopListening()
        if (ActionService.instance == null || checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED)
            return tell("Finish the setup on the first page. Then I can listen.")
        if (ListenService.status == null) ListenService.start(this)
        ListenService.teach = { heard ->
            val cancelled = listenUntil == 0L
            stopListening()
            if (cancelled) Unit
            else if (heard == null) tell("I heard nothing. Come closer and try again.")
            else {
                words.setText(heard)
                tell("I heard \"$heard\". Press Add if you like it, even if it is written strangely.")
            }
        }
        listenUntil = SystemClock.uptimeMillis() + LONGEST_WAIT
        orb.visibility = View.VISIBLE
        watchListening()
    }

    private fun watchListening() {
        if (listenUntil == 0L) return
        if (SystemClock.uptimeMillis() > listenUntil) {
            stopListening()
            return tell("The microphone is not free now. Try again later.")
        }
        tell(if (ListenService.teach == null) "Say it now" else ListenService.status?.takeIf { it != ListenService.READY } ?: "One moment")
        main.postDelayed(::watchListening, 150)
    }

    private fun stopListening() {
        if (listenUntil == 0L) return
        listenUntil = 0
        ListenService.teach = null
        orb.visibility = View.GONE
        tell("")
    }

    // Steps

    private fun drawSteps() {
        stepList.removeAllViews()
        if (steps.isEmpty()) stepList.add(ui.body("Nothing yet. Add one action, or several that run one after another."), above = 4)
        steps.forEachIndexed { i, step ->
            val title = titleOf(step)
            stepList.add(line("${i + 1}. $title", "Remove step ${i + 1}, $title") { steps.removeAt(i); drawSteps() })
        }
    }

    private fun titleOf(step: Command): String = when (step) {
        is Command.Launch -> (if (step.floating) "Pop " else "Open ") + appName(step.component)
        is Command.Touch -> "${if (step.hold) "Hold" else "Tap"} a place (${(step.x * 100).toInt()}%, ${(step.y * 100).toInt()}%)"
        else -> ACTIONS.find { it.command == step }?.title.orEmpty()
    }

    private fun appName(component: String): String = try {
        packageManager.getActivityInfo(android.content.ComponentName.unflattenFromString(component)!!, 0).loadLabel(packageManager).toString()
    } catch (e: android.content.pm.PackageManager.NameNotFoundException) {
        "an app that was removed"
    }

    private fun chooseAction() {
        val special = listOf("Open an app…" to { chooseApp(false) }, "Open an app in a floating window…" to { chooseApp(true) },
            "Tap a place on the screen…" to { choosePlace(false) }, "Hold a place on the screen…" to { choosePlace(true) })
        AlertDialog.Builder(this).setTitle("What should it do?")
            .setItems((special.map { it.first } + ACTIONS.map { it.title }).toTypedArray()) { _, i ->
                if (i < special.size) special[i].second() else addStep(ACTIONS[i - special.size].command)
            }.setNegativeButton("Cancel", null).show()
    }

    private fun addStep(step: Command) {
        steps += step
        drawSteps()
        val need = needOf(step) ?: return
        if (isAllowed(this, need)) return
        AlertDialog.Builder(this).setTitle("One permission is missing")
            .setMessage("Android wants you to allow \"${titleOf(step)}\" once. Find Heads Up on the next page and turn it on.")
            .setPositiveButton("Open the page") { _, _ -> startActivity(pageFor(this, need)) }.setNegativeButton("Later", null).show()
    }

    private fun chooseApp(floating: Boolean) {
        // Loading every app name can take a second, so not on the main thread.
        thread {
            val apps = installedApps(this).sortedBy { it.label.lowercase() }
            runOnUiThread { if (!isDestroyed) showApps(apps, floating) }
        }
    }

    private fun showApps(apps: List<AppEntry>, floating: Boolean) {
        val rows = object : ArrayAdapter<AppEntry>(this, 0, apps) {
            override fun getView(position: Int, old: View?, parent: ViewGroup): View =
                ui.appRow(apps[position].label, apps[position].packageName, ui.iconOf(apps[position].component)).apply { setPadding(ui.dp(24), 0, ui.dp(24), 0) }
        }
        AlertDialog.Builder(this).setTitle("Which app?").setAdapter(rows) { _, i -> addStep(Command.Launch(apps[i].component, floating)) }
            .setNegativeButton("Cancel", null).show()
    }

    private fun choosePlace(hold: Boolean) {
        val service = ActionService.instance ?: return say("Turn on Accessibility access on the first page first.")
        service.placePicker.show { place ->
            picked = place?.let { Command.Touch(it.x, it.y, hold) }
            service.startActivity(Intent(service, EditActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP))
        }
        moveTaskToBack(true)
    }

    private fun tryIt() {
        val service = ActionService.instance ?: return say("Turn on Accessibility access on the first page first.")
        if (steps.isEmpty()) say("Add an action first.") else service.perform(Command.Run(steps.toList()), emptyList())
    }

    // Saving

    private fun say(text: String) { AlertDialog.Builder(this).setMessage(text).setPositiveButton("OK", null).show() }

    private fun save() {
        if (words.text.isNotBlank() && !addWords()) return say(message.text.toString())
        if (standard == null && phrases.isEmpty()) return say("Add the words you want to say.")
        if (standard == null && steps.isEmpty()) return say("Add at least one action.")
        val title = name.text.toString().trim().ifEmpty { standard?.name ?: phrases.first().replaceFirstChar(Char::uppercase) }
        store.put(standard?.copy(name = title, phrases = phrases.toList()) ?: Spoken(id, title, phrases.toList(), Command.Run(steps.toList())))
        finish()
    }

    @Deprecated("Still called on every Android version this app targets")
    override fun onBackPressed() {
        val changed = words.text.isNotBlank() || before != listOf(name.text.toString(), phrases, steps)
        if (!changed) return finish()
        AlertDialog.Builder(this).setMessage("Save your changes?").setPositiveButton("Save") { _, _ -> save() }
            .setNegativeButton("Throw away") { _, _ -> finish() }.show()
    }

    companion object {
        const val ID = "id"
        private const val NAME = "name"
        private const val PHRASES = "phrases"
        private const val STEPS = "steps"
        private const val LONGEST_WAIT = 25_000L // The speech model needs a few seconds after a cold start.
        private var picked: Command.Touch? = null
    }
}
