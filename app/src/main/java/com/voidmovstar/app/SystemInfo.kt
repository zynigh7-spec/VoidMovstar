package com.voidmovstar.app

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.provider.Settings
import java.io.File

object SystemInfo {

    /** True hanya kalau su tersedia dan memberi uid 0. */
    fun hasRoot(): Boolean = try {
        val p = ProcessBuilder("su", "-c", "id -u").redirectErrorStream(true).start()
        val out = p.inputStream.bufferedReader().readText().trim()
        p.waitFor() == 0 && out == "0"
    } catch (e: Exception) {
        false
    }

    fun runScript(file: File): Pair<Boolean, String> = try {
        val p = ProcessBuilder("su", "-c", "sh '${file.absolutePath}'")
            .redirectErrorStream(true)
            .start()
        val out = p.inputStream.bufferedReader().readText()
        Pair(p.waitFor() == 0, out)
    } catch (e: Exception) {
        Pair(false, e.message ?: "error")
    }

    /** Level akses yang bisa dideteksi dari dalam aplikasi. */
    fun accessLevel(ctx: Context): String = when {
        hasRoot() -> "Root"
        Settings.Global.getInt(ctx.contentResolver, Settings.Global.ADB_ENABLED, 0) == 1 ->
            "ADB (debugging aktif)"
        else -> "User"
    }

    fun cpuName(): String {
        val fromProc = try {
            File("/proc/cpuinfo").readLines()
                .firstOrNull { it.startsWith("Hardware") || it.startsWith("model name") }
                ?.substringAfter(':')
                ?.trim()
        } catch (e: Exception) {
            null
        }
        return fromProc?.takeIf { it.isNotEmpty() }
            ?: Build.HARDWARE.takeIf { it.isNotEmpty() }
            ?: "tidak diketahui"
    }

    fun ramText(ctx: Context): String {
        val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val mi = ActivityManager.MemoryInfo()
        am.getMemoryInfo(mi)
        return String.format("%.1f GB", mi.totalMem / 1024.0 / 1024.0 / 1024.0)
    }
}
