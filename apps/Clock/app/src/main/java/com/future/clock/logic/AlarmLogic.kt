package com.future.clock.logic

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.util.Log
import com.future.clock.AlarmReceiver
import com.future.clock.ClockWidgetProvider
import com.future.sharednav.widget.FutureContentWidget
import com.google.gson.Gson
import com.google.gson.JsonSyntaxException
import com.google.gson.reflect.TypeToken
import java.util.Calendar

private const val TAG = "Clock/AlarmLogic"

/** דקות הנודניק כברירת מחדל (מעורר שלא נבחר לו משך אחר). */
const val SNOOZE_MINUTES = 5

/** משכי הנודניק שאפשר לבחור למעורר. */
val SNOOZE_MINUTE_OPTIONS = listOf(5, 10, 15, 20, 30)

/** כמה שניות עולה העוצמה בהגברה הדרגתית, משקט כמעט מלא ועד העוצמה המלאה. */
const val GRADUAL_VOLUME_SECONDS = 30

/** מגבלת נודניקים: 0 = ללא הגבלה (ברירת מחדל). אחרת - כמה פעמים אפשר לנדנד באותה אזעקה. */
const val SNOOZE_LIMIT_UNLIMITED = 0

/** תוצאת הקלדת ספרה בגלגל שעה/דקות: הערך החדש, מה שהוקלד עד עכשיו, והאם ההקלדה הושלמה. */
data class TypedDigit(val value: Int, val buffer: String, val complete: Boolean)

/**
 * הקלדת ספרה בגלגל עם מקסימום [max]. ספרה ראשונה שלא יכולה להיות תחילת
 * מספר (למשל 7 בדקות) מסיימת מיד; אחרת מחכים לספרה השנייה, כך ש-4 ואז 0 = 40.
 */
fun typeDigit(buffer: String, digit: Int, max: Int): TypedDigit {
    val next = buffer + digit
    val v = next.toInt()
    return when {
        // שתי ספרות בתוך הטווח - הערך הוא מה שהוקלד.
        next.length >= 2 && v <= max -> TypedDigit(v, "", true)
        // שתי ספרות מחוץ לטווח (2 ואז 5 בשעות): הספרה השנייה מתחילה מחדש לבד,
        // ולא נחתכת לגבול (23) כמו קודם.
        next.length >= 2 -> TypedDigit(digit.coerceAtMost(max), "", true)
        digit * 10 > max -> TypedDigit(digit.coerceAtMost(max), "", true)
        else -> TypedDigit(v, next, false)
    }
}

/**
 * מחזיר רשימה שבה לכל מעורר מזהה ייחודי. מעורר שמזהה כבר הופיע קודם מקבל
 * מזהה חדש (מעל המקסימום), כך שאין שני מעוררים שחולקים PendingIntent וסטטוס.
 */
fun withUniqueIds(alarms: List<Alarm>): List<Alarm> {
    val seen = HashSet<Int>()
    var next = (alarms.maxOfOrNull { it.id } ?: 0) + 1
    return alarms.map { alarm -> if (seen.add(alarm.id)) alarm else alarm.copy(id = next++) }
}

/**
 * הפעולה שמסומנת על ה-Intent שהאזעקה האמיתית מצלצלת בו (בניגוד ל-
 * BOOT_COMPLETED שאותו Receiver גם מאזין לו). בלי הפרדה מפורשת הזאת,
 * AlarmReceiver לא יכול להבדיל בין "המכשיר עלה מחדש" לבין "אזעקה
 * מצלצלת" - זה היה הגורם לכך שבכל אתחול מכשיר, השעון היה מרטט ומציג
 * טוסט "מצלצל" בלי שום אזעקה אמיתית קרתה.
 */
const val ACTION_ALARM_FIRED = "com.future.clock.ACTION_ALARM_FIRED"

/** הטיימר הסתיים - מתוזמן ב-AlarmManager כדי שיצלצל גם כשהמסך כבוי או כשיצאו מהמסך. */
const val ACTION_TIMER_FIRED = "com.future.clock.ACTION_TIMER_FIRED"

/** מפתח תוסף ה-Intent שנושא את מזהה האזעקה שצריכה לצלצל/להתנדנד. */
const val EXTRA_ALARM_ID = "ALARM_ID"

/** האזעקה היא נודניק (ולא ההופעה המתוזמנת של המעורר). */
const val EXTRA_IS_SNOOZE = "IS_SNOOZE"

/**
 * מעורר שמור. השדות שנוספו אחרי הגרסה הראשונה בנויים כך שהערך ש-Gson נותן
 * כשהשדה חסר ב-JSON הישן (false / 0 / null - Gson לא מריץ את ברירות המחדל של
 * Kotlin) הוא גם ברירת המחדל הנכונה: לכן "בלי רטט" ולא "רטט", ומשך נודניק 0
 * פירושו ברירת המחדל. מעוררים שנשמרו לפני ההגדרות האלה ממשיכים לצלצל בדיוק כמו קודם.
 */
data class Alarm(
    val id: Int,
    val hour: Int,
    val minute: Int,
    val days: Set<Int>, // 1 (Sunday) עד 7 (Saturday), כמו Calendar.DAY_OF_WEEK. ריק = חד-פעמי.
    val isEnabled: Boolean = true,
    val label: String = "",
    /** הצליל (content:// של RingtoneManager), או null - צליל המעורר של המערכת. */
    val ringtoneUri: String? = null,
    /** true = בלי רטט. */
    val noVibrate: Boolean = false,
    /** משך הנודניק בדקות; 0 = [SNOOZE_MINUTES]. */
    val snoozeMinutes: Int = 0,
    /** העוצמה עולה בהדרגה במשך [GRADUAL_VOLUME_SECONDS] שניות במקום להתחיל במלואה. */
    val gradualVolume: Boolean = false,
) {
    val vibrate: Boolean get() = !noVibrate
    val effectiveSnoozeMinutes: Int get() = if (snoozeMinutes > 0) snoozeMinutes else SNOOZE_MINUTES

    /**
     * המעורר כפי שנשמר אחרי עריכה. מי שמכוון שעה או ימים למעורר כבוי מצפה שיצלצל, ולכן
     * השינוי מפעיל אותו. שינוי של תווית או צליל בלבד לא מדליק מעורר כבוי.
     */
    fun editedFrom(before: Alarm): Alarm =
        if (hour != before.hour || minute != before.minute || days != before.days) copy(isEnabled = true) else this
}

object AlarmLogic {
    private const val PREFS_NAME = "alarms_prefs"
    private const val ALARMS_KEY = "alarms_list"
    private const val SNOOZE_LIMIT_KEY = "snooze_limit"
    private const val SNOOZE_COUNT_PREFIX = "snooze_count_"
    /** מועד הנודניק הפתוח - AlarmManager מוחק אותו באתחול, וכך אפשר לתזמן אותו מחדש. */
    private const val SNOOZE_AT_PREFIX = "snooze_at_"
    /** נודניק שהמועד שלו עבר בזמן שהמכשיר היה כבוי עוד יצלצל עד כמה זמן אחריו. */
    private const val SNOOZE_LATE_LIMIT_MILLIS = 30 * 60 * 1000L
    /** המועד המדויק של מעורר חד-פעמי, כדי לדעת אחרי הפעלה מחדש אם הוא כבר עבר. */
    private const val ONCE_AT_PREFIX = "once_at_"
    /** העתק של הרשימה הפגומה - שמירה הבאה דורסת את ALARMS_KEY, ובלי זה הנתונים הולכים לאיבוד. */
    private const val ALARMS_CORRUPT_KEY = "alarms_list_corrupt"
    private val gson = Gson()

    /**
     * אם ה-JSON השמור פגום מכל סיבה (עדכון גרסה לא תואם, כתיבה חלקית וכו')
     * מחזיר רשימה ריקה במקום לקרוס בעלייה - קודם זה זרק JsonSyntaxException
     * לא-מטופל וגם הצהיר על ערך מוחזר לא-nullable מפונקציה ש-Gson יכולה
     * להחזיר null ממנה (JSON = "null").
     */
    fun getAlarms(context: Context): List<Alarm> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val json = prefs.getString(ALARMS_KEY, null) ?: return emptyList()
        return try {
            val type = object : TypeToken<List<Alarm>>() {}.type
            (gson.fromJson<List<Alarm>?>(json, type) ?: emptyList())
        } catch (e: JsonSyntaxException) {
            Log.w(TAG, "alarms_list פגום, מתעלם ומחזיר רשימה ריקה", e)
            prefs.edit().putString(ALARMS_CORRUPT_KEY, json).apply()
            emptyList()
        }
    }

    /**
     * הרשימה שמוצגת במסך: תמיד נטענת מההעדפות (המקור היחיד), ואם יש בה מזהים
     * כפולים הם מתוקנים ונשמרים חזרה מיד.
     */
    fun loadAlarms(context: Context): List<Alarm> {
        val stored = getAlarms(context)
        val unique = withUniqueIds(stored)
        if (unique != stored) saveAlarms(context, unique)
        return unique
    }

    /** המעורר לפי מזהה, או null (טיימר, או מעורר שנמחק). */
    fun alarmById(context: Context, alarmId: Int): Alarm? =
        if (alarmId == -1) null else getAlarms(context).firstOrNull { it.id == alarmId }

    /** משך הנודניק של המעורר הזה בדקות. */
    fun snoozeMinutesFor(context: Context, alarmId: Int): Int =
        alarmById(context, alarmId)?.effectiveSnoozeMinutes ?: SNOOZE_MINUTES

    /** מזהה חדש למעורר, לפי מה ששמור בפועל ולא לפי מה שמוצג במסך. */
    fun newAlarmId(context: Context): Int = (getAlarms(context).maxOfOrNull { it.id } ?: 0) + 1

    fun saveAlarms(context: Context, alarms: List<Alarm>) {
        val previous = getAlarms(context)
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString(ALARMS_KEY, gson.toJson(alarms)).apply()

        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        // אזעקה שנמחקה כבר לא ברשימה החדשה, ולכן הלולאה למטה לא ביטלה אותה -
        // ה-PendingIntent שלה (וגם נודניק פתוח) נשאר מתוזמן ב-AlarmManager.
        val keptIds = alarms.mapTo(HashSet()) { it.id }
        previous.filter { it.id !in keptIds }.forEach { removed ->
            cancelAlarm(context, alarmManager, removed)
            cancelSnooze(context, alarmManager, removed.id)
        }
        val previousById = previous.associateBy { it.id }
        alarms.forEach { alarm ->
            // נודניק פתוח של מעורר שכובה או נערך לא צולצל על הנתונים הישנים.
            if (previousById[alarm.id] != alarm) cancelSnooze(context, alarmManager, alarm.id)
            if (alarm.isEnabled) scheduleAlarm(context, alarmManager, alarm) else cancelAlarm(context, alarmManager, alarm)
        }
        // הווידג'ט מציג את המעורר הבא - מבקשים ממנו להתעדכן עכשיו, לא רק כל 30 דקות.
        FutureContentWidget.refresh(context, ClockWidgetProvider::class.java)
    }

    /**
     * נקרא מ-AlarmReceiver ברגע שאזעקה מצלצלת בפועל. במקום לתזמן מחדש את
     * כל הרשימה (כפי ש-saveAlarms עושה), מתעדכנת ונשמרת רק האזעקה שצלצלה -
     * כל השאר לא נוגעות ולא מבוטלות/מתוזמנות מחדש לשווא.
     *
     * אם לאזעקה יש ימים חוזרים (days לא ריק) - היא מתוזמנת מחדש להופעה
     * הבאה שלה ונשארת מופעלת. אם היא חד-פעמית (days ריק) - היא מסומנת
     * ככבויה כדי שלא "תיעלם" מהרשימה מבלי שהמשתמש יבין למה היא לא תצלצל
     * שוב (הבאג המקורי: אזעקה חד-פעמית פשוט נעלמה בלי הסבר אחרי צלצול יחיד).
     */
    fun onAlarmFired(context: Context, alarmId: Int, isSnooze: Boolean = false): Alarm? {
        val alarms = getAlarms(context)
        val index = alarms.indexOfFirst { it.id == alarmId }
        if (index == -1) return null
        val firedAlarm = alarms[index]
        // נודניק מצלצל גם כשהמעורר כבוי: מעורר חד-פעמי מסומן כבוי כבר בצלצול הראשון,
        // ולכן הנודניק שלו לא צלצל אף פעם (CLK-D01). כיבוי או עריכה של המעורר
        // מבטלים את הנודניק ב-saveAlarms, כך שנודניק שהגיע לכאן עדיין רצוי.
        if (isSnooze) {
            prefs(context).edit().remove(snoozeAtKey(alarmId)).apply()
            FutureContentWidget.refresh(context, ClockWidgetProvider::class.java)
            return firedAlarm
        }
        // מעורר שכובה לא מצלצל.
        if (!firedAlarm.isEnabled) return null

        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val updated = if (firedAlarm.days.isEmpty()) {
            firedAlarm.copy(isEnabled = false)
        } else {
            firedAlarm
        }

        val newList = alarms.toMutableList().apply { this[index] = updated }
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString(ALARMS_KEY, gson.toJson(newList)).apply()

        if (updated.isEnabled) {
            scheduleAlarm(context, alarmManager, updated)
        }
        FutureContentWidget.refresh(context, ClockWidgetProvider::class.java)
        return firedAlarm
    }

    /**
     * נקרא מ-AlarmReceiver בתגובה ל-BOOT_COMPLETED. אזעקות ב-AlarmManager
     * לא שורדות אתחול מכשיר - בלי הקריאה הזאת, כל האזעקות המופעלות פשוט
     * מפסיקות לצלצל אחרי כל reboot בלי שום סימן למשתמש.
     */
    fun rescheduleAll(context: Context, afterBoot: Boolean = false) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        if (afterBoot) handleMissedOneTimeAlarms(context)
        getAlarms(context).forEach { alarm ->
            if (alarm.isEnabled) scheduleAlarm(context, alarmManager, alarm)
            // גם למעורר כבוי: מעורר חד-פעמי כבוי כבר בזמן שהנודניק שלו ממתין.
            restoreSnooze(context, alarmManager, alarm.id)
        }
        // טיימר שרץ לא שורד אתחול/שינוי שעה ב-AlarmManager - מתזמנים אותו מחדש לשעת הסיום.
        runningTimer(context)?.let { (end, total) -> scheduleTimer(context, end, total) }
    }

    /**
     * מעורר חד-פעמי שהמועד שלו עבר כשהטלפון היה כבוי. בלי זה הוא תוזמן ל"פעם הבאה" וצלצל למחרת
     * באותה שעה, בלי שמישהו ביקש. עבר ממש עכשיו - מצלצל מיד; אחרת מסומן ככבוי, כמו אחרי צלצול.
     * רק בהפעלה: בשינוי שעה ידני אי אפשר לדעת אם המועד עבר או שהשעון תוקן.
     */
    private fun handleMissedOneTimeAlarms(context: Context) {
        val now = System.currentTimeMillis()
        val alarms = getAlarms(context)
        val updated = alarms.map { alarm ->
            if (!alarm.isEnabled || alarm.days.isNotEmpty()) return@map alarm
            when (missedState(prefs(context).getLong(onceAtKey(alarm.id), 0L), now)) {
                MissedState.PENDING -> alarm
                MissedState.RING_NOW -> {
                    // כמו נודניק שאיחר: מתוזמן לעוד רגע, והמעורר עצמו מסומן ככבוי
                    prefs(context).edit().putLong(snoozeAtKey(alarm.id), now + 1_000L).apply()
                    alarm.copy(isEnabled = false)
                }
                MissedState.EXPIRED -> alarm.copy(isEnabled = false)
            }
        }
        if (updated == alarms) return
        prefs(context).edit().putString(ALARMS_KEY, gson.toJson(updated)).apply()
        updated.filter { !it.isEnabled }.forEach { prefs(context).edit().remove(onceAtKey(it.id)).apply() }
        FutureContentWidget.refresh(context, ClockWidgetProvider::class.java)
    }

    internal enum class MissedState { PENDING, RING_NOW, EXPIRED }

    /** [at] = 0: מעורר מגרסה קודמת, בלי מועד שמור - מתנהג כמו קודם. */
    internal fun missedState(at: Long, now: Long): MissedState = when {
        at == 0L || at > now -> MissedState.PENDING
        now - at <= SNOOZE_LATE_LIMIT_MILLIS -> MissedState.RING_NOW
        else -> MissedState.EXPIRED
    }

    private fun onceAtKey(alarmId: Int) = "$ONCE_AT_PREFIX$alarmId"

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun snoozeLimit(context: Context): Int = prefs(context).getInt(SNOOZE_LIMIT_KEY, SNOOZE_LIMIT_UNLIMITED)

    fun setSnoozeLimit(context: Context, limit: Int) {
        prefs(context).edit().putInt(SNOOZE_LIMIT_KEY, limit).apply()
    }

    /** true אם עוד מותר לנדנד את האזעקה הזאת, לפי המגבלה שהמשתמש בחר ומספר הנודניקים שכבר היו. */
    fun canSnooze(context: Context, alarmId: Int): Boolean {
        val limit = snoozeLimit(context)
        if (limit == SNOOZE_LIMIT_UNLIMITED) return true
        return prefs(context).getInt(snoozeCountKey(alarmId), 0) < limit
    }

    /** מנקה את מספר הנודניקים של אזעקה אחרי שצלצול נסגר בכיבוי (לא בנודניק). */
    fun resetSnoozeCount(context: Context, alarmId: Int) {
        prefs(context).edit().remove(snoozeCountKey(alarmId)).apply()
    }

    fun canScheduleExact(context: Context): Boolean =
        (context.getSystemService(Context.ALARM_SERVICE) as AlarmManager).canScheduleExactAlarms()

    private fun snoozeCountKey(alarmId: Int) = "$SNOOZE_COUNT_PREFIX$alarmId"

    /** מתזמן אזעקה חד-פעמית נוספת בעוד משך הנודניק של המעורר, בלי לגעת באזעקה המקורית. */
    fun scheduleSnooze(context: Context, originalAlarmId: Int) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val countKey = snoozeCountKey(originalAlarmId)
        prefs(context).edit().putInt(countKey, prefs(context).getInt(countKey, 0) + 1).apply()
        val minutes = snoozeMinutesFor(context, originalAlarmId)
        val triggerAt = Calendar.getInstance().apply { add(Calendar.MINUTE, minutes) }.timeInMillis
        prefs(context).edit().putLong(snoozeAtKey(originalAlarmId), triggerAt).apply()
        setSnoozeAlarm(context, alarmManager, originalAlarmId, triggerAt)
    }

    private fun setSnoozeAlarm(context: Context, alarmManager: AlarmManager, alarmId: Int, triggerAt: Long) {
        val intent = Intent(context, AlarmReceiver::class.java).apply {
            action = ACTION_ALARM_FIRED
            putExtra(EXTRA_ALARM_ID, alarmId)
            putExtra(EXTRA_IS_SNOOZE, true)
        }
        val pendingIntent = PendingIntent.getBroadcast(
            context, snoozeRequestCode(alarmId), intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        setExactSafely(context, alarmManager, triggerAt, pendingIntent)
    }

    private fun restoreSnooze(context: Context, alarmManager: AlarmManager, alarmId: Int) {
        val triggerAt = prefs(context).getLong(snoozeAtKey(alarmId), 0L)
        if (triggerAt == 0L) return
        val now = System.currentTimeMillis()
        if (now - triggerAt > SNOOZE_LATE_LIMIT_MILLIS) {
            prefs(context).edit().remove(snoozeAtKey(alarmId)).apply()
        } else {
            setSnoozeAlarm(context, alarmManager, alarmId, maxOf(triggerAt, now + 1_000L))
        }
    }

    private fun cancelSnooze(context: Context, alarmManager: AlarmManager, alarmId: Int) {
        prefs(context).edit().remove(snoozeAtKey(alarmId)).apply()
        cancelRequestCode(context, alarmManager, snoozeRequestCode(alarmId))
    }

    private fun snoozeAtKey(alarmId: Int) = "$SNOOZE_AT_PREFIX$alarmId"

    /**
     * מזהה request code נפרד לנודניק (לא מתנגש עם ה-PendingIntent של האזעקה
     * המקורית) - כדי שהנודניק וההופעה החוזרת הרגילה הבאה יוכלו להתקיים
     * שתיהן מתוזמנות בו-זמנית בלי לדרוס אחת את השנייה.
     */
    private fun snoozeRequestCode(alarmId: Int): Int = alarmId + 1_000_000

    private fun scheduleAlarm(context: Context, alarmManager: AlarmManager, alarm: Alarm) {
        val intent = Intent(context, AlarmReceiver::class.java).apply {
            action = ACTION_ALARM_FIRED
            putExtra(EXTRA_ALARM_ID, alarm.id)
        }
        val pendingIntent = PendingIntent.getBroadcast(
            context, alarm.id, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val triggerAt = nextTriggerMillis(alarm)
        prefs(context).edit().apply {
            if (alarm.days.isEmpty()) putLong(onceAtKey(alarm.id), triggerAt) else remove(onceAtKey(alarm.id))
        }.apply()
        if (alarmManager.canScheduleExactAlarms()) {
            // setAlarmClock ולא setExactAndAllowWhileIdle: זה ה-API של שעון מעורר -
            // לא נדחה במצב Doze עמוק, והמערכת יודעת שיש אזעקה קרובה (getNextAlarmClock).
            val show = PendingIntent.getActivity(
                context, alarm.id, Intent(context, com.future.clock.MainActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            alarmManager.setAlarmClock(AlarmManager.AlarmClockInfo(triggerAt, show), pendingIntent)
        } else {
            setExactSafely(context, alarmManager, triggerAt, pendingIntent)
        }
    }

    private fun setExactSafely(context: Context, alarmManager: AlarmManager, triggerAtMillis: Long, pendingIntent: PendingIntent) {
        // ב-minSdk 31 המשתמש יכול לשלול את ההרשאה SCHEDULE_EXACT_ALARM בכל רגע
        // (הגדרות מערכת) - קריאה ל-setExactAndAllowWhileIdle בלי הבדיקה הזאת
        // זורקת SecurityException ומקריסה את האפליקציה בכל שמירה/עלייה.
        if (alarmManager.canScheduleExactAlarms()) {
            alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pendingIntent)
        } else {
            Log.w(TAG, "אין הרשאת SCHEDULE_EXACT_ALARM - מתזמן אזעקה לא-מדויקת (יכולה לאחר)")
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pendingIntent)
        }
    }

    private fun cancelAlarm(context: Context, alarmManager: AlarmManager, alarm: Alarm) {
        val intent = Intent(context, AlarmReceiver::class.java).apply { action = ACTION_ALARM_FIRED }
        val pendingIntent = PendingIntent.getBroadcast(
            context, alarm.id, intent, PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
        if (pendingIntent != null) alarmManager.cancel(pendingIntent)
        prefs(context).edit().remove(onceAtKey(alarm.id)).apply()
    }

    /**
     * הטיימר רץ בתוך המסך בלבד - delay של קורוטינה לא מתעורר כשהמעבד ישן, וכשיוצאים
     * מהמסך המצב נעלם. לכן סיום הטיימר מתוזמן גם ב-AlarmManager, ושעת הסיום (שעון
     * קיר, שורד אתחול) נשמרת כדי שהמסך ימשיך את הספירה כשחוזרים אליו.
     */
    fun scheduleTimer(context: Context, endWallMillis: Long, totalMillis: Long) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putLong(TIMER_END_KEY, endWallMillis).putLong(TIMER_TOTAL_KEY, totalMillis).apply()
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        setExactSafely(context, alarmManager, endWallMillis, timerIntent(context))
    }

    fun cancelTimer(context: Context) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .remove(TIMER_END_KEY).remove(TIMER_TOTAL_KEY).apply()
        (context.getSystemService(Context.ALARM_SERVICE) as AlarmManager).cancel(timerIntent(context))
    }

    /** (שעת סיום בשעון קיר, אורך מלא) של טיימר שעדיין רץ, או null. */
    fun runningTimer(context: Context): Pair<Long, Long>? {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val end = prefs.getLong(TIMER_END_KEY, 0L)
        if (end <= System.currentTimeMillis()) return null
        return end to prefs.getLong(TIMER_TOTAL_KEY, 0L)
    }

    /**
     * טיימר מושהה - נשמר כדי שמעבר לשונית או יציאה מהאפליקציה לא ימחקו אותו (CLK-08).
     * קודם הזמן שנשאר היה רק ב-remember של המסך, וההשהיה ביטלה את מה שנשמר.
     */
    fun savePausedTimer(context: Context, remainingMillis: Long, totalMillis: Long) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putLong(TIMER_PAUSED_LEFT_KEY, remainingMillis).putLong(TIMER_TOTAL_KEY, totalMillis).apply()
    }

    fun clearPausedTimer(context: Context) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit().remove(TIMER_PAUSED_LEFT_KEY).apply()
    }

    /** (זמן שנשאר, אורך מלא) של טיימר מושהה, או null. */
    fun pausedTimer(context: Context): Pair<Long, Long>? {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val left = prefs.getLong(TIMER_PAUSED_LEFT_KEY, 0L)
        if (left <= 0L) return null
        return left to prefs.getLong(TIMER_TOTAL_KEY, 0L)
    }

    private fun timerIntent(context: Context): PendingIntent = PendingIntent.getBroadcast(
        context, TIMER_REQUEST_CODE,
        Intent(context, AlarmReceiver::class.java).setAction(ACTION_TIMER_FIRED),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    private const val TIMER_END_KEY = "timer_end_wall"
    private const val TIMER_TOTAL_KEY = "timer_total"
    private const val TIMER_PAUSED_LEFT_KEY = "timer_paused_left"
    private const val TIMER_REQUEST_CODE = 2_000_000

    private fun cancelRequestCode(context: Context, alarmManager: AlarmManager, requestCode: Int) {
        val intent = Intent(context, AlarmReceiver::class.java).apply { action = ACTION_ALARM_FIRED }
        PendingIntent.getBroadcast(context, requestCode, intent, PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE)
            ?.let { alarmManager.cancel(it) }
    }

    /**
     * מחשב את מועד ההפעלה הבא של אזעקה - התיקון המרכזי לבאג שבו alarm.days
     * הוגדר ב-data class אבל מעולם לא נקרא בפועל בזמן התזמון: אזעקה שבועית
     * חוזרת הייתה מתוזמנת תמיד כחד-פעמית ליום הקרוב הבא, בלי שום קשר לימים
     * שנבחרו.
     *
     * days ריק = חד-פעמי: היום אם השעה עוד לא עברה, אחרת מחר.
     * days לא ריק = היום החוזר הקרוב ביותר (כולל היום עצמו אם השעה עוד לא
     * עברה), עם גלגול לשבוע הבא אם אף יום מהנבחרים לא נשאר השבוע.
     */
    internal fun nextTriggerMillis(alarm: Alarm, now: Calendar = Calendar.getInstance()): Long {
        val candidate = (now.clone() as Calendar).apply {
            set(Calendar.HOUR_OF_DAY, alarm.hour)
            set(Calendar.MINUTE, alarm.minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }

        if (alarm.days.isEmpty()) {
            if (!candidate.after(now)) candidate.add(Calendar.DATE, 1)
            return candidate.timeInMillis
        }

        // בודקים את 7 הימים הבאים (כולל היום) ובוחרים את הראשון שנמצא ב-days
        // ושהזמן שלו עדיין לא עבר.
        for (offset in 0..6) {
            val day = (candidate.clone() as Calendar).apply { add(Calendar.DATE, offset) }
            if (day.get(Calendar.DAY_OF_WEEK) in alarm.days && day.after(now)) {
                return day.timeInMillis
            }
        }
        // לא אמור לקרות (days לא ריק => יש תמיד יום תואם תוך 7 ימים), אבל
        // fallback בטוח לשבוע קדימה במקום לזרוק חריגה.
        return (candidate.clone() as Calendar).apply { add(Calendar.DATE, 7) }.timeInMillis
    }
}
