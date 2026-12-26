package com.future.setup

import android.content.Context
import android.util.Log
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/**
 * An app that was installed by hand runs from code that Android hasn't prepared yet, and its first screens
 * stutter until the phone charges at night. The ROM and the install script prepare it; here the app asks for
 * the same thing about itself, once for each version, when the person has left it. A refusal changes nothing.
 */
object SelfCompile {
    @Synchronized fun once(context: Context) {
        val prefs = context.getSharedPreferences("compile", Context.MODE_PRIVATE)
        val version = context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime
        if (prefs.getLong("for", 0) == version) return
        prefs.edit().putLong("for", version).apply()
        thread(name = "compile") {
            val said = runCatching {
                val p = ProcessBuilder("cmd", "package", "compile", "-m", "speed", "-f", context.packageName).redirectErrorStream(true).start()
                p.outputStream.close()
                val text = p.inputStream.bufferedReader().readText().trim().take(200)
                if (!p.waitFor(60, TimeUnit.SECONDS)) p.destroy()
                text
            }.getOrElse { it.javaClass.simpleName }
            Log.i("Setup", "prepare the code: $said")
        }
    }
}
