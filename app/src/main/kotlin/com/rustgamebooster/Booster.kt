package com.rustgamebooster

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.os.Handler
import android.os.Looper

data class AppEntry(val label: String, val pkg: String, val isGame: Boolean)

data class BoostResult(val beforeKb: Long, val afterKb: Long, val killed: Int) {
    val freedKb: Long get() = afterKb - beforeKb
}

/**
 * Real, root-free actions. Honest limits: Android only lets a normal app stop the
 * *background* processes of other apps (killBackgroundProcesses); the system may restart them.
 */
object Booster {
    fun listLaunchable(ctx: Context): List<AppEntry> {
        val pm = ctx.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return pm.queryIntentActivities(intent, 0)
            .asSequence()
            .map { it.activityInfo.applicationInfo }
            .filter { it.packageName != ctx.packageName }
            .distinctBy { it.packageName }
            .map { ai ->
                AppEntry(pm.getApplicationLabel(ai).toString(), ai.packageName, ai.category == ApplicationInfo.CATEGORY_GAME)
            }
            .sortedWith(compareByDescending<AppEntry> { it.isGame }.thenBy { it.label.lowercase() })
            .toList()
    }

    fun launch(ctx: Context, pkg: String): Boolean {
        val i = ctx.packageManager.getLaunchIntentForPackage(pkg) ?: return false
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            ctx.startActivity(i)
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun availKb(am: ActivityManager): Long {
        val mi = ActivityManager.MemoryInfo()
        am.getMemoryInfo(mi)
        return mi.availMem / 1024
    }

    private fun isKillable(ai: ApplicationInfo): Boolean {
        val system = (ai.flags and ApplicationInfo.FLAG_SYSTEM) != 0
        val updated = (ai.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
        return !system || updated
    }

    /** Asks Android to stop cached background processes of user-installed apps, then measures the result. */
    fun freeRam(ctx: Context, keepPkg: String?, onDone: (BoostResult) -> Unit) {
        val app = ctx.applicationContext
        val main = Handler(Looper.getMainLooper())
        Thread {
            val am = app.getSystemService(ActivityManager::class.java)
            val pm = app.packageManager
            val home = pm.resolveActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0)?.activityInfo?.packageName
            val before = availKb(am)
            var killed = 0
            val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val pkgs = pm.queryIntentActivities(intent, 0)
                .map { it.activityInfo.applicationInfo }
                .distinctBy { it.packageName }
                .filter { it.packageName != app.packageName && it.packageName != keepPkg && it.packageName != home && isKillable(it) }
            for (ai in pkgs) {
                try {
                    am.killBackgroundProcesses(ai.packageName)
                    killed++
                } catch (_: SecurityException) {
                    break
                }
            }
            Thread.sleep(900) // kills are asynchronous; let the system reclaim before measuring
            val after = availKb(am)
            main.post { onDone(BoostResult(before, after, killed)) }
        }.start()
    }
}
