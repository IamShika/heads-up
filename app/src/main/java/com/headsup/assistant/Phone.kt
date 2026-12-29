package com.headsup.assistant

import android.content.Context
import android.content.Intent

/** Every app with an icon in the app drawer. Slow with many apps, so not for the main thread. */
fun installedApps(context: Context): List<AppEntry> {
    val packages = context.packageManager
    val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    return packages.queryIntentActivities(launcher, 0).map {
        val component = android.content.ComponentName(it.activityInfo.packageName, it.activityInfo.name)
        AppEntry(it.loadLabel(packages).toString(), component.flattenToString())
    }
}

fun learnedNames(context: Context): LearnedNames {
    val file = context.getSharedPreferences("learned_names", Context.MODE_PRIVATE)
    return LearnedNames(
        load = { file.all.mapValues { it.value.toString() } },
        save = { names ->
            file.edit().clear().apply { names.forEach { (words, component) -> putString(words, component) } }.apply()
        },
    )
}

/** The bank switches the user changed. Apps without a choice are judged by name. */
class BankChoices(context: Context) {
    val file: android.content.SharedPreferences = context.getSharedPreferences("bank_apps", Context.MODE_PRIVATE)
    fun all(): Map<String, Boolean> = file.all.mapValues { it.value == true }
    fun set(packageName: String, bank: Boolean) = file.edit().putBoolean(packageName, bank).apply()
}

/** Packages that are real places to be: apps with an icon and home screens, without keyboards. */
fun realApps(context: Context, apps: List<AppEntry>): Set<String> {
    val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
    val homes = context.packageManager.queryIntentActivities(home, 0).map { it.activityInfo.packageName }
    val keyboards = context.getSystemService(android.view.inputmethod.InputMethodManager::class.java).enabledInputMethodList.map { it.packageName }
    return (apps.map { it.packageName } + homes - keyboards.toSet()).toSet()
}
