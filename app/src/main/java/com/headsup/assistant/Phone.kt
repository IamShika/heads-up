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
