package com.future.setup

import android.Manifest.permission as P
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.provider.Settings
import com.future.setup.ui.Route
import com.future.sharednav.root.RootShell

/** Where the first setup stands. Kept, because choosing a language restarts the screen, and a battery can come out. */
object SetupState {
    /** Read by the launcher too (FutureLauncher FirstSetup.kt). */
    const val DONE = "futureos_setup_done"
    /** The name the person typed. Other FutureOS apps may greet with it. */
    const val OWNER = "futureos_owner_name"
    private const val PREFS = "setup"

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun step(context: Context): Int = prefs(context).getInt("step", 0)
    fun setStep(context: Context, step: Int) = prefs(context).edit().putInt("step", step).apply()

    /** The old phone brought its look along, so the setup starts that question from it. */
    fun lookMoved(context: Context): Boolean = prefs(context).getBoolean("look", false)
    fun setLookMoved(context: Context, moved: Boolean) = prefs(context).edit().putBoolean("look", moved).apply()

    fun name(context: Context): String = prefs(context).getString("name", null) ?: Settings.Global.getString(context.contentResolver, OWNER).orEmpty()

    fun setName(context: Context, name: String) {
        prefs(context).edit().putString("name", name).apply()
        if (name.isBlank()) return
        put(context, "global", OWNER, name)
        // What other devices see over Bluetooth and Wi-Fi.
        put(context, "global", Settings.Global.DEVICE_NAME, "Future Phone - $name")
    }

    /**
     * A phone that was in use before it had a setup: the app was installed on it, and nobody marked it as new.
     * The flash kit writes "0" on a new phone (aosp/rom-repack/kit-gsi/install_apps.ps1), and a phone that is
     * sold has the setup in its system. The launcher asks the same question (FutureLauncher FirstSetup.kt).
     */
    fun guest(context: Context): Boolean =
        context.applicationInfo.flags and ApplicationInfo.FLAG_SYSTEM == 0 && Settings.Global.getString(context.contentResolver, DONE) == null

    /** The name that a phone nearby sees over Bluetooth. */
    fun nameNearby(context: Context): String =
        if (guest(context)) Settings.Global.getString(context.contentResolver, Settings.Global.DEVICE_NAME)?.takeIf { it.isNotBlank() }?.take(24) ?: "Future Phone" else "Future Phone"

    fun isDone(context: Context): Boolean = Settings.Global.getInt(context.contentResolver, DONE, 0) == 1

    fun finish(context: Context) {
        put(context, "global", DONE, "1")
        // Android itself waits for these two: until then it ignores the HOME key and holds back notifications.
        put(context, "global", Settings.Global.DEVICE_PROVISIONED, "1")
        put(context, "secure", "user_setup_complete", "1")
        prefs(context).edit().remove("step").remove("look").apply()
    }

    fun put(context: Context, table: String, key: String, value: String): Boolean {
        val direct = runCatching {
            when (table) {
                "global" -> Settings.Global.putString(context.contentResolver, key, value)
                "secure" -> Settings.Secure.putString(context.contentResolver, key, value)
                else -> Settings.System.putString(context.contentResolver, key, value)
            }
        }.getOrDefault(false)
        return direct || RootShell.run("settings put ${RootShell.quote(table)} ${RootShell.quote(key)} ${RootShell.quote(value)}").success
    }

    fun setLanguage(tag: String): Boolean =
        RootShell.run("settings put system system_locales ${RootShell.quote(tag)}").success &&
            RootShell.run("am broadcast -a android.intent.action.LOCALE_CHANGED").success

    private val RUNTIME = listOf(
        P.READ_CONTACTS, P.WRITE_CONTACTS, P.READ_CALL_LOG, P.WRITE_CALL_LOG, P.READ_SMS, P.READ_CALENDAR, P.WRITE_CALENDAR,
        P.READ_EXTERNAL_STORAGE, P.ACCESS_FINE_LOCATION, P.ACCESS_COARSE_LOCATION, P.BLUETOOTH_CONNECT, P.BLUETOOTH_SCAN,
    )

    /** What one way of moving needs, for a phone whose owner is asked. */
    fun needed(kind: Route.Kind): List<String> {
        val contacts = listOf(P.READ_CONTACTS, P.WRITE_CONTACTS)
        val talk = listOf(P.READ_CALL_LOG, P.WRITE_CALL_LOG, P.READ_SMS)
        val nearby = listOf(P.ACCESS_FINE_LOCATION, P.ACCESS_COARSE_LOCATION)
        return when (kind) {
            // Location: Android opens a network of the phone's own only with it.
            Route.Kind.APP -> contacts + talk + listOf(P.READ_CALENDAR, P.WRITE_CALENDAR, P.READ_EXTERNAL_STORAGE) + nearby
            Route.Kind.APP_CABLE -> contacts + talk + listOf(P.READ_CALENDAR, P.WRITE_CALENDAR, P.READ_EXTERNAL_STORAGE)
            Route.Kind.FILES_CABLE, Route.Kind.CARDS -> contacts + P.READ_EXTERNAL_STORAGE
            Route.Kind.BLUETOOTH -> contacts + talk + nearby + listOf(P.BLUETOOTH_CONNECT, P.BLUETOOTH_SCAN)
            Route.Kind.SIM -> contacts
        }
    }

    private val RESTRICTED = setOf(P.READ_CALL_LOG, P.WRITE_CALL_LOG, P.READ_SMS)

    /**
     * On the phone the setup is part of the system and gives itself what it needs, so a new owner isn't met
     * by a row of questions. Returns what is still missing (a development phone), for the regular dialog.
     */
    fun ensurePermissions(context: Context): List<String> {
        fun missing() = RUNTIME.filter { context.checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        // Calls and messages are "hard restricted": Android refuses to grant them, also to a system app,
        // until they're exempted for it.
        missing().filter { it in RESTRICTED }.forEach {
            runCatching { context.packageManager.addWhitelistedRestrictedPermission(context.packageName, it, PackageManager.FLAG_PERMISSION_WHITELIST_SYSTEM) }
        }
        missing().forEach { RootShell.run("pm grant ${context.packageName} ${RootShell.quote(it)}") }
        if (!android.os.Environment.isExternalStorageManager()) RootShell.run("appops set ${context.packageName} MANAGE_EXTERNAL_STORAGE allow")
        return missing()
    }
}
