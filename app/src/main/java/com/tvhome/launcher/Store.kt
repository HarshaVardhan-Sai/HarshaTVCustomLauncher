package com.tvhome.launcher

import android.content.Context
import android.content.Intent
import android.content.pm.ResolveInfo
import android.provider.Settings
import android.view.KeyEvent

data class AppInfo(val pkg: String, val label: String)

object Store {
    private fun prefs(c: Context) = c.getSharedPreferences("tvremap", Context.MODE_PRIVATE)

    fun bootApp(c: Context): String? = prefs(c).getString("boot_app", null)
    fun setBootApp(c: Context, pkg: String?) = prefs(c).edit().putString("boot_app", pkg).apply()

    fun interceptHome(c: Context) = prefs(c).getBoolean("intercept_home", true)
    fun setInterceptHome(c: Context, on: Boolean) = prefs(c).edit().putBoolean("intercept_home", on).apply()
    fun homeApp(c: Context): String? = prefs(c).getString("home_app", null)
    fun setHomeApp(c: Context, pkg: String?) = prefs(c).edit().putString("home_app", pkg).apply()

    fun mappings(c: Context): Map<Int, String> =
        prefs(c).getString("maps", "")!!.split(";").filter { it.contains("=") }
            .associate { it.substringBefore("=").toInt() to it.substringAfter("=") }

    fun setMapping(c: Context, keyCode: Int, pkg: String?) {
        val m = mappings(c).toMutableMap()
        if (pkg == null) m.remove(keyCode) else m[keyCode] = pkg
        prefs(c).edit().putString("maps", m.entries.joinToString(";") { "${it.key}=${it.value}" }).apply()
    }

    // Launch the boot app once per device boot, whichever trigger (receiver or service) fires first.
    fun launchBootAppOnce(c: Context) {
        val pkg = bootApp(c) ?: return
        val boot = Settings.Global.getInt(c.contentResolver, "boot_count", -1)
        if (boot != -1 && prefs(c).getInt("last_boot", -2) == boot) return
        prefs(c).edit().putInt("last_boot", boot).apply()
        Launcher.launch(c, pkg)
    }
}

object Launcher {
    @Volatile var lastLaunch = 0L

    fun launch(c: Context, pkg: String): Boolean {
        lastLaunch = android.os.SystemClock.elapsedRealtime()
        val pm = c.packageManager
        val i = pm.getLeanbackLaunchIntentForPackage(pkg) ?: pm.getLaunchIntentForPackage(pkg) ?: return false
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        c.startActivity(i)
        return true
    }

    fun installedApps(c: Context): List<AppInfo> {
        val pm = c.packageManager
        val leanback = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER)
        val normal = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val all: List<ResolveInfo> = pm.queryIntentActivities(leanback, 0) + pm.queryIntentActivities(normal, 0)
        return all.map { AppInfo(it.activityInfo.packageName, it.loadLabel(pm).toString()) }
            .filter { it.pkg != c.packageName }
            .distinctBy { it.pkg }
            .sortedBy { it.label.lowercase() }
    }

    fun label(c: Context, pkg: String): String = try {
        val pm = c.packageManager
        pm.getApplicationInfo(pkg, 0).loadLabel(pm).toString()
    } catch (e: Exception) { pkg }
}

// Keys that must never be remapped, otherwise the user could lock themselves out of navigation.
val protectedKeys = setOf(
    KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT,
    KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER,
    KeyEvent.KEYCODE_BACK
)
