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

private fun looks(context: Context) = context.getSharedPreferences("looks", Context.MODE_PRIVATE)

/** The flat look without moving pictures, to save battery. */
fun simpleLook(context: Context) = looks(context).getBoolean("simple", false)
fun setSimpleLook(context: Context, simple: Boolean) = looks(context).edit().putBoolean("simple", simple).apply()

/** False with the simple look, or if animations are switched off for the whole phone. */
fun moves(context: Context) = !simpleLook(context) && android.animation.ValueAnimator.areAnimatorsEnabled()

/** The bank switches the user changed. Apps without a choice are judged by name. */
class BankChoices(context: Context) {
    private val file = context.getSharedPreferences("bank_apps", Context.MODE_PRIVATE)
    fun all(): Map<String, Boolean> = file.all.mapValues { it.value == true }
    fun set(packageName: String, bank: Boolean) = file.edit().putBoolean(packageName, bank).apply()
}

/** Android's Accessibility page, with this app marked on phones that support it. */
fun accessibilitySettings(context: Context): Intent {
    val me = android.content.ComponentName(context, ActionService::class.java).flattenToString()
    val mark = android.os.Bundle().apply { putString(":settings:fragment_args_key", me) }
    return Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS).putExtra(":settings:fragment_args_key", me)
        .putExtra(":settings:show_fragment_args", mark).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
}

/** False also if the phone does not tell. */
fun volumeShortcutIsSet(context: Context): Boolean = try {
    val chosen = android.provider.Settings.Secure.getString(context.contentResolver, "accessibility_shortcut_target_service")
    chosen != null && context.packageName in chosen
} catch (e: SecurityException) {
    false
}
