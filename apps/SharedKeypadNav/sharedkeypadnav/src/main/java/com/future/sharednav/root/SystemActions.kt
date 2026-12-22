package com.future.sharednav.root

import android.annotation.SuppressLint
import android.app.ActivityManager
import android.app.AlarmManager
import android.app.AppOpsManager
import android.app.NotificationManager
import android.app.UiModeManager
import android.bluetooth.BluetoothManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.LocationManager
import android.net.ConnectivityManager
import android.net.wifi.WifiManager
import android.nfc.NfcAdapter
import android.os.LocaleList
import android.os.PersistableBundle
import android.os.PowerManager
import android.os.Process
import android.os.SystemClock
import android.os.UserHandle
import android.provider.Settings
import android.telephony.TelephonyManager
import android.util.Log
import android.view.InputEvent
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.hardware.input.InputManager

/**
 * Runs the root commands that FutureOS apps send through Android's own system
 * APIs instead of su. FutureUI, FutureSystemUI and Settings are platform-signed
 * priv-apps in the ROM, so they hold these permissions (manifest + the
 * generated privapp allowlist), and the sale build has no su at all.
 *
 * [tryRun] returns null when a command isn't one we know, or Android refused
 * it (wrong signature, missing permission, method not there). RootShell then
 * sends that command to su unchanged, so a developer phone with su keeps
 * working exactly as before.
 */
@SuppressLint("MissingPermission", "PrivateApi", "DiscouragedPrivateApi", "WrongConstant")
object SystemActions {

    private const val TAG = "SystemActions"

    @Volatile private var appContext: Context? = null

    /** Called from TrInstaller, which runs before the app's own code. */
    fun init(context: Context) {
        appContext = context.applicationContext ?: context
    }

    fun tryRun(command: String): RootShell.Result? {
        val ctx = appContext ?: return null
        val steps = ShellWords.parse(command.trim()) ?: return null
        if (steps.any { !known(it.argv) }) return null
        val out = StringBuilder()
        var last = ok()
        for (step in steps) {
            if (step.onlyIfOk && !last.success) continue
            val argv = normalize(step.argv)
            val r: RootShell.Result? = try {
                handle(ctx, argv)
            } catch (t: Throwable) {
                // Wrong signature / missing permission / hidden method absent: su gets the command.
                Log.w(TAG, "${argv.first()} via system API failed: ${t.javaClass.simpleName}")
                null
            }
            last = r ?: return null
            out.append(last.output)
        }
        return RootShell.Result(out.toString(), last.error, last.exitCode)
    }

    /** `cmd appops …` is the same as `appops …`. */
    private fun normalize(a: List<String>): List<String> =
        if (a.getOrNull(0) == "cmd" && a.getOrNull(1) == "appops") a.drop(1) else a

    /** Shape check only, so a sequence is never half-run through the API before su gets it. */
    private fun known(raw: List<String>): Boolean = normalize(raw).let { a -> when (a.getOrNull(0)) {
        "echo", "reboot", "getprop" -> true
        "settings" -> a.getOrNull(1) in setOf("get", "put", "delete")
        "svc" -> a.getOrNull(1) in setOf("wifi", "bluetooth", "data", "nfc")
        "pm" -> a.getOrNull(1) in setOf("suspend", "unsuspend", "grant", "revoke", "clear", "trim-caches")
        "appops" -> a.getOrNull(1) in setOf("set", "get")
        "am" -> a.getOrNull(1) in setOf("force-stop", "kill") || (a.getOrNull(1) == "broadcast" && a.getOrNull(3) in BROADCASTS)
        "cmd" -> "${a.getOrNull(1)} ${a.getOrNull(2)}" in CMDS
        "input" -> a.getOrNull(1) == "keyevent"
        "wm" -> a.getOrNull(1) == "density"
        "setprop" -> a.getOrNull(1) == "persist.sys.timezone"
        "dumpsys" -> a.size == 4 && a[1] == "deviceidle" && a[2] == "whitelist" && a[3].startsWith("+")
        else -> false
    } }

    private val BROADCASTS = setOf(
        "android.intent.action.AIRPLANE_MODE",
        "android.intent.action.CLOSE_SYSTEM_DIALOGS",
        "android.intent.action.LOCALE_CHANGED",
        "android.intent.action.TIMEZONE_CHANGED",
    )

    private val CMDS = setOf(
        "location set-location-enabled",
        "notification allow_dnd", "notification set_dnd",
        "notification allow_listener", "notification disallow_listener",
        "uimode night",
        "netpolicy set", "netpolicy get",
    )

    private fun handle(ctx: Context, a: List<String>): RootShell.Result? = when (a[0]) {
        "echo" -> ok(a.drop(1).joinToString(" ") + "\n")
        "getprop" -> RootShell.runWithoutRoot(a.joinToString(" ") { RootShell.quote(it) })
        "settings" -> settings(ctx, a)
        "svc" -> svc(ctx, a)
        "pm" -> pm(ctx, a)
        "appops" -> appops(ctx, a)
        "am" -> am(ctx, a)
        "cmd" -> cmd(ctx, a)
        "input" -> keyevent(ctx, a)
        "wm" -> density(a)
        "dumpsys" -> {
            // dumpsys deviceidle whitelist +<pkg>: keep the app running in Doze (dialer, messages, clock)
            val pwm = ctx.getSystemService("power_whitelist") ?: return null
            Class.forName("android.os.PowerWhitelistManager")
                .getMethod("addToWhitelist", String::class.java).invoke(pwm, a[3].removePrefix("+"))
            ok()
        }
        "reboot" -> power(ctx, a)
        "setprop" -> a.getOrNull(2)?.let { tz ->
            ctx.getSystemService(AlarmManager::class.java).setTimeZone(tz); ok()
        }
        else -> null
    }

    // ---- settings get|put|delete <system|secure|global> <key> [value]

    private fun settings(ctx: Context, a: List<String>): RootShell.Result? {
        val ns = a.getOrNull(2) ?: return null
        val key = a.getOrNull(3) ?: return null
        val cr = ctx.contentResolver
        return when (a[1]) {
            "get" -> if (a.size != 4) null else ok((when (ns) {
                "system" -> Settings.System.getString(cr, key)
                "secure" -> Settings.Secure.getString(cr, key)
                "global" -> Settings.Global.getString(cr, key)
                else -> return null
            } ?: "null") + "\n")
            "put", "delete" -> {
                val value = if (a[1] == "put") (if (a.size == 5) a[4] else return null) else
                    (if (a.size == 4) null else return null)
                val done = when (ns) {
                    "system" -> Settings.System.putString(cr, key, value)
                    "secure" -> Settings.Secure.putString(cr, key, value)
                    "global" -> Settings.Global.putString(cr, key, value)
                    else -> return null
                }
                if (done) ok() else null
            }
            else -> null
        }
    }

    // ---- svc wifi|bluetooth|data|nfc enable|disable

    @Suppress("DEPRECATION")
    private fun svc(ctx: Context, a: List<String>): RootShell.Result? {
        val on = when (a.getOrNull(2)) { "enable" -> true; "disable" -> false; else -> return null }
        if (a.size != 3) return null
        val done = when (a[1]) {
            "wifi" -> ctx.getSystemService(WifiManager::class.java).setWifiEnabled(on)
            "bluetooth" -> ctx.getSystemService(BluetoothManager::class.java)?.adapter?.let {
                if (on) it.enable() else it.disable()
            } ?: return null
            "data" -> {
                ctx.getSystemService(TelephonyManager::class.java)
                    .setDataEnabledForReason(TelephonyManager.DATA_ENABLED_REASON_USER, on)
                true
            }
            "nfc" -> {
                val nfc = NfcAdapter.getDefaultAdapter(ctx) ?: return null
                NfcAdapter::class.java.getMethod(if (on) "enable" else "disable").invoke(nfc) as Boolean
            }
            else -> return null
        }
        return if (done) ok() else null
    }

    // ---- pm suspend|unsuspend [--user 0] <pkg>, grant|revoke <pkg> <perm>, clear <pkg>, trim-caches <bytes>

    private fun pm(ctx: Context, a: List<String>): RootShell.Result? {
        val pm = ctx.packageManager
        val args = stripUser(a.drop(2)) ?: return null
        return when (a[1]) {
            "suspend", "unsuspend" -> {
                val pkg = args.singleOrNull() ?: return null
                val m = PackageManager::class.java.getMethod(
                    "setPackagesSuspended", Array<String>::class.java, Boolean::class.javaPrimitiveType,
                    PersistableBundle::class.java, PersistableBundle::class.java,
                    Class.forName("android.content.pm.SuspendDialogInfo"),
                )
                @Suppress("UNCHECKED_CAST")
                val failed = m.invoke(pm, arrayOf(pkg), a[1] == "suspend", null, null, null) as Array<String>?
                if (failed.isNullOrEmpty()) ok() else fail("not changed: $pkg")
            }
            "grant", "revoke" -> {
                if (args.size != 2) return null
                PackageManager::class.java.getMethod(
                    if (a[1] == "grant") "grantRuntimePermission" else "revokeRuntimePermission",
                    String::class.java, String::class.java, UserHandle::class.java,
                ).invoke(pm, args[0], args[1], Process.myUserHandle())
                ok()
            }
            "clear" -> {
                val pkg = args.singleOrNull() ?: return null
                val am = ctx.getSystemService(ActivityManager::class.java)
                val cleared = ActivityManager::class.java.getMethod(
                    "clearApplicationUserData", String::class.java,
                    Class.forName("android.content.pm.IPackageDataObserver"),
                ).invoke(am, pkg, null) as Boolean
                if (cleared) ok("Success\n") else fail("Failed")
            }
            "trim-caches" -> {
                val bytes = args.singleOrNull()?.toLongOrNull() ?: return null
                PackageManager::class.java.getMethod(
                    "freeStorageAndNotify", String::class.java, Long::class.javaPrimitiveType,
                    Class.forName("android.content.pm.IPackageDataObserver"),
                ).invoke(pm, null, bytes, null)
                ok()
            }
            else -> null
        }
    }

    /** Drops `--user 0` / `--user current`; another user is left to su. */
    private fun stripUser(args: List<String>): List<String>? {
        val i = args.indexOf("--user")
        if (i < 0) return args
        if (args.getOrNull(i + 1) !in setOf("0", "current")) return null
        return args.filterIndexed { j, _ -> j != i && j != i + 1 }
    }

    // ---- appops set <pkg> <OP> <mode>, appops get <pkg> <OP>

    private fun appops(ctx: Context, a: List<String>): RootShell.Result? {
        val pkg = a.getOrNull(2) ?: return null
        val op = a.getOrNull(3) ?: return null
        if (!op.all { it.isUpperCase() || it == '_' || it.isDigit() }) return null
        val opStr = "android:" + op.lowercase()
        val uid = ctx.packageManager.getPackageUid(pkg, 0)
        val ops = ctx.getSystemService(AppOpsManager::class.java)
        return when (a[1]) {
            "set" -> {
                if (a.size != 5) return null
                val mode = when (a[4]) {
                    "allow" -> AppOpsManager.MODE_ALLOWED
                    "ignore" -> AppOpsManager.MODE_IGNORED
                    "deny", "errored" -> AppOpsManager.MODE_ERRORED
                    "default" -> AppOpsManager.MODE_DEFAULT
                    "foreground" -> AppOpsManager.MODE_FOREGROUND
                    else -> return null
                }
                AppOpsManager::class.java.getMethod(
                    "setMode", String::class.java, Int::class.javaPrimitiveType,
                    String::class.java, Int::class.javaPrimitiveType,
                ).invoke(ops, opStr, uid, pkg, mode)
                ok()
            }
            "get" -> {
                if (a.size != 4) return null
                val word = when (ops.unsafeCheckOpNoThrow(opStr, uid, pkg)) {
                    AppOpsManager.MODE_ALLOWED -> "allow"
                    AppOpsManager.MODE_IGNORED -> "ignore"
                    AppOpsManager.MODE_ERRORED -> "deny"
                    AppOpsManager.MODE_FOREGROUND -> "foreground"
                    else -> "default"
                }
                ok("$op: $word\n")
            }
            else -> null
        }
    }

    // ---- am force-stop <pkg>, am kill <pkg>, am broadcast -a <known action> [extras]

    @Suppress("DEPRECATION")
    private fun am(ctx: Context, a: List<String>): RootShell.Result? {
        val manager = ctx.getSystemService(ActivityManager::class.java)
        if (a[1] == "force-stop") {
            val pkg = stripUser(a.drop(2))?.singleOrNull() ?: return null
            ActivityManager::class.java.getMethod("forceStopPackage", String::class.java).invoke(manager, pkg)
            return ok()
        }
        if (a[1] == "kill") {
            val pkg = stripUser(a.drop(2))?.singleOrNull() ?: return null
            manager.killBackgroundProcesses(pkg)
            return ok()
        }
        if (a.getOrNull(2) != "-a") return null
        return when (a[3]) {
            "android.intent.action.AIRPLANE_MODE" -> {
                val i = a.indexOf("--ez")
                val on = a.getOrNull(i + 2)?.toBooleanStrictOrNull() ?: return null
                if (i < 0 || a.getOrNull(i + 1) != "state") return null
                ConnectivityManager::class.java.getMethod("setAirplaneMode", Boolean::class.javaPrimitiveType)
                    .invoke(ctx.getSystemService(ConnectivityManager::class.java), on)
                ok()
            }
            "android.intent.action.CLOSE_SYSTEM_DIALOGS" -> {
                if (a.size != 4) return null
                ctx.sendBroadcast(Intent(Intent.ACTION_CLOSE_SYSTEM_DIALOGS))
                ok()
            }
            "android.intent.action.LOCALE_CHANGED" -> {
                // `settings put system system_locales` ran just before; apply it the way Settings does.
                val tags = Settings.System.getString(ctx.contentResolver, "system_locales") ?: return null
                Class.forName("com.android.internal.app.LocalePicker")
                    .getMethod("updateLocales", LocaleList::class.java)
                    .invoke(null, LocaleList.forLanguageTags(tags))
                ok()
            }
            // AlarmManager.setTimeZone (the setprop just before) already sends this broadcast.
            "android.intent.action.TIMEZONE_CHANGED" -> ok()
            else -> null
        }
    }

    // ---- cmd location|notification|uimode|netpolicy …

    private fun cmd(ctx: Context, a: List<String>): RootShell.Result? {
        val arg = a.getOrNull(3)
        return when ("${a[1]} ${a[2]}") {
            "location set-location-enabled" -> {
                val on = arg?.toBooleanStrictOrNull() ?: return null
                LocationManager::class.java.getMethod(
                    "setLocationEnabledForUser", Boolean::class.javaPrimitiveType, UserHandle::class.java,
                ).invoke(ctx.getSystemService(LocationManager::class.java), on, Process.myUserHandle())
                ok()
            }
            "notification allow_dnd" -> {
                val pkg = arg ?: return null
                NotificationManager::class.java.getMethod(
                    "setNotificationPolicyAccessGranted", String::class.java, Boolean::class.javaPrimitiveType,
                ).invoke(ctx.getSystemService(NotificationManager::class.java), pkg, true)
                ok()
            }
            "notification set_dnd" -> {
                val filter = when (arg) {
                    "on", "priority" -> NotificationManager.INTERRUPTION_FILTER_PRIORITY
                    "alarms" -> NotificationManager.INTERRUPTION_FILTER_ALARMS
                    "none" -> NotificationManager.INTERRUPTION_FILTER_NONE
                    "off", "all" -> NotificationManager.INTERRUPTION_FILTER_ALL
                    else -> return null
                }
                ctx.getSystemService(NotificationManager::class.java).setInterruptionFilter(filter)
                ok()
            }
            "notification allow_listener", "notification disallow_listener" -> {
                val comp = arg?.let(ComponentName::unflattenFromString) ?: return null
                NotificationManager::class.java.getMethod(
                    "setNotificationListenerAccessGranted", ComponentName::class.java, Boolean::class.javaPrimitiveType,
                ).invoke(ctx.getSystemService(NotificationManager::class.java), comp, a[2] == "allow_listener")
                ok()
            }
            "uimode night" -> {
                val mode = when (arg) {
                    "yes" -> UiModeManager.MODE_NIGHT_YES
                    "no" -> UiModeManager.MODE_NIGHT_NO
                    "auto" -> UiModeManager.MODE_NIGHT_AUTO
                    else -> return null
                }
                ctx.getSystemService(UiModeManager::class.java).nightMode = mode
                ok()
            }
            "netpolicy set", "netpolicy get" -> {
                if (arg != "restrict-background") return null
                val npm = ctx.getSystemService("netpolicy") ?: return null
                val cls = Class.forName("android.net.NetworkPolicyManager")
                if (a[2] == "get") {
                    val on = cls.getMethod("getRestrictBackground").invoke(npm) as Boolean
                    ok("Restrict background status: ${if (on) "enabled" else "disabled"}\n")
                } else {
                    val on = a.getOrNull(4)?.toBooleanStrictOrNull() ?: return null
                    cls.getMethod("setRestrictBackground", Boolean::class.javaPrimitiveType).invoke(npm, on)
                    ok()
                }
            }
            else -> null
        }
    }

    // ---- input keyevent <code>

    private fun keyevent(ctx: Context, a: List<String>): RootShell.Result? {
        val code = a.getOrNull(2)?.let { it.toIntOrNull() ?: KeyEvent.keyCodeFromString(it) }
            ?.takeIf { it != KeyEvent.KEYCODE_UNKNOWN } ?: return null
        if (a.size != 3) return null
        val im = ctx.getSystemService(InputManager::class.java)
        val inject = InputManager::class.java.getMethod(
            "injectInputEvent", InputEvent::class.java, Int::class.javaPrimitiveType,
        )
        val now = SystemClock.uptimeMillis()
        for (action in intArrayOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) {
            val ev = KeyEvent(now, now, action, code, 0, 0, KeyCharacterMap.VIRTUAL_KEYBOARD, 0, 0, 0x101)
            if (inject.invoke(im, ev, 0) != true) return null
        }
        return ok()
    }

    // ---- wm density <dpi>|reset

    private fun density(a: List<String>): RootShell.Result? {
        val arg = a.getOrNull(2) ?: return null
        if (a.size != 3) return null
        val wm = Class.forName("android.view.WindowManagerGlobal")
            .getMethod("getWindowManagerService").invoke(null) ?: return null
        val int = Int::class.javaPrimitiveType
        val currentUser = -2 // UserHandle.USER_CURRENT
        if (arg == "reset") {
            wm.javaClass.getMethod("clearForcedDisplayDensityForUser", int, int).invoke(wm, 0, currentUser)
        } else {
            val dpi = arg.toIntOrNull() ?: return null
            wm.javaClass.getMethod("setForcedDisplayDensityForUser", int, int, int).invoke(wm, 0, dpi, currentUser)
        }
        return ok()
    }

    // ---- reboot, reboot -p

    private fun power(ctx: Context, a: List<String>): RootShell.Result? {
        val pm = ctx.getSystemService(PowerManager::class.java)
        when (a.drop(1)) {
            emptyList<String>() -> pm.reboot(null)
            listOf("-p") -> PowerManager::class.java.getMethod(
                "shutdown", Boolean::class.javaPrimitiveType, String::class.java, Boolean::class.javaPrimitiveType,
            ).invoke(pm, false, null, false)
            else -> return null
        }
        return ok()
    }

    private fun ok(output: String = "") = RootShell.Result(output, "", 0)
    private fun fail(error: String) = RootShell.Result("", error, 1)
}
