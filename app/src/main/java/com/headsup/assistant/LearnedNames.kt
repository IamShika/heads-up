package com.headsup.assistant

/**
 * Remembers which app the user picked for the words that were heard.
 * Loads every time, because the setup screen and the service each have their own instance.
 */
class LearnedNames(private val load: () -> Map<String, String>, private val save: (Map<String, String>) -> Unit) {
    fun find(heard: String, apps: List<AppEntry>): AppEntry? {
        val component = load()[normalize(heard)] ?: return null
        return apps.find { it.component == component }
    }

    fun learn(heard: String, app: AppEntry) = save(load() + (normalize(heard) to app.component))

    fun forget(heard: String) = save(load() - normalize(heard))

    fun all(): Map<String, String> = load()
}
