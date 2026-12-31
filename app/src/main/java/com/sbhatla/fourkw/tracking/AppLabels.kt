package com.sbhatla.fourkw.tracking

import android.content.Context
import android.content.pm.PackageManager
import java.util.concurrent.ConcurrentHashMap

/** Apps' names as the launcher shows them, looked up once per package; an app that's gone keeps its package name. */
class AppLabels(context: Context) {
    private val packages = context.packageManager
    private val cache = ConcurrentHashMap<String, String>()

    fun of(packageName: String): String = cache.getOrPut(packageName) {
        try {
            packages.getApplicationLabel(packages.getApplicationInfo(packageName, 0)).toString()
        } catch (_: PackageManager.NameNotFoundException) {
            packageName
        }
    }
}
