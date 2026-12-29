package com.headsup.assistant

import android.content.Context
import android.util.Log
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** Keeps the user's changes to the commands, and the user's own commands. */
class CommandStore(private val load: () -> Map<String, String>, private val save: (Map<String, String>) -> Unit) {

    /** Own commands first, newest on top. */
    fun all(): List<Spoken> {
        val saved = load()
        val own = saved.keys.filter { it.startsWith(OWN) }.sortedDescending().mapNotNull { read(it, saved.getValue(it), null) }
        return own + BUILT_IN.map { standard -> saved[standard.id]?.let { read(standard.id, it, standard) } ?: standard }
    }

    fun put(spoken: Spoken) {
        val json = JSONObject().put("name", spoken.name).put("phrases", JSONArray(spoken.phrases))
        if (spoken.isOwn) json.put("steps", JSONArray((spoken.command as Command.Run).steps.map(::stepToText)))
        save(load() + (spoken.id to json.toString()))
    }

    /** Deletes an own command, or gives a built-in one its first words back. */
    fun remove(id: String) = save(load() - id)

    fun isChanged(id: String) = id in load()

    private fun read(id: String, text: String, standard: Spoken?): Spoken? = try {
        val json = JSONObject(text)
        val phrases = json.getJSONArray("phrases").strings()
        val name = json.getString("name")
        standard?.copy(name = name, phrases = phrases)
            ?: Spoken(id, name, phrases, Command.Run(json.getJSONArray("steps").strings().mapNotNull(::stepFromText)))
    } catch (e: JSONException) {
        Log.w("HeadsUp", "Command $id is damaged", e)
        null
    }

    private fun JSONArray.strings() = List(length()) { getString(it) }
}

fun commandStore(context: Context): CommandStore {
    val file = context.getSharedPreferences("commands", Context.MODE_PRIVATE)
    return CommandStore(
        load = { file.all.mapValues { it.value.toString() } },
        save = { all -> file.edit().clear().apply { all.forEach { (id, text) -> putString(id, text) } }.apply() },
    )
}
