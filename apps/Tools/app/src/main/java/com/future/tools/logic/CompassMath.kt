package com.future.tools.logic

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.sqrt

/**
 * החישובים של המצפן, בלי Android ובלי Compose, כדי שיהיה אפשר לבדוק אותם בבדיקות יחידה.
 *
 * למה זה נחוץ: ב-F22 Pro אין מגנטומטר מכויל (TYPE_MAGNETIC_FIELD), רק
 * TYPE_MAGNETIC_FIELD_UNCALIBRATED, והדרייבר של MTK לא מדווח bias. בלי כיול,
 * השדה של המגנטים בתוך הטלפון (רמקול, רטט) גדול משדה כדור הארץ, והמחט כמעט לא זזה.
 */
object CompassMath {

    /**
     * מטריצת סיבוב 3x3 (שורות: מזרח, צפון, למעלה, בקואורדינטות המכשיר) מכבידה
     * ושדה מגנטי - אותו חישוב כמו SensorManager.getRotationMatrix. null כשהמכשיר
     * בנפילה חופשית או שהשדה כמעט מקביל לכבידה.
     */
    fun rotationMatrix(gravity: FloatArray, geomagnetic: FloatArray): FloatArray? {
        val ax = gravity[0]; val ay = gravity[1]; val az = gravity[2]
        val ex = geomagnetic[0]; val ey = geomagnetic[1]; val ez = geomagnetic[2]
        var hx = ey * az - ez * ay
        var hy = ez * ax - ex * az
        var hz = ex * ay - ey * ax
        val normH = sqrt(hx * hx + hy * hy + hz * hz)
        val normA = sqrt(ax * ax + ay * ay + az * az)
        if (normH < 0.1f || normA < 0.1f) return null
        hx /= normH; hy /= normH; hz /= normH
        val gx = ax / normA; val gy = ay / normA; val gz = az / normA
        val mx = gy * hz - gz * hy
        val my = gz * hx - gx * hz
        val mz = gx * hy - gy * hx
        return floatArrayOf(hx, hy, hz, mx, my, mz, gx, gy, gz)
    }

    /**
     * הכיוון (0-360, 0=צפון) שהמשתמש פונה אליו, בכל זווית אחיזה.
     *
     * לוקחים את החיבור של "ראש הטלפון" (ציר Y) ו"גב הטלפון" (ציר -Z) ומטילים על
     * המישור האופקי: כשהטלפון שטוח זה ראש הטלפון, כשהוא זקוף זה הגב (הכיוון
     * שמסתכלים אליו), ובאמצע שניהם מצביעים לאותו כיוון. כך אין קפיצות במעבר,
     * ואין נקודה מתה כשמניחים את הטלפון על השולחן (הבעיה של remap ל-AXIS_Z).
     */
    fun headingDegrees(r: FloatArray): Float {
        val east = r[1] - r[2]
        val north = r[4] - r[5]
        val deg = Math.toDegrees(atan2(east.toDouble(), north.toDouble())).toFloat()
        return (deg + 360f) % 360f
    }

    /** החלקה של זווית בלי קפיצה במעבר 359°→0°. */
    fun smoothAngle(previous: Float, target: Float, alpha: Float): Float {
        var delta = target - previous
        if (delta > 180f) delta -= 360f
        if (delta < -180f) delta += 360f
        return ((previous + delta * alpha) % 360f + 360f) % 360f
    }
}

/**
 * כיול hard-iron למגנטומטר לא-מכויל: לכל ציר שומרים את המינימום והמקסימום
 * שנמדדו, והמרכז שלהם הוא ההיסט של המגנטים שבתוך הטלפון. הכיול נשמר בין
 * פתיחות (save/restore), ומתאפס לבד אם הוא כבר לא מתאים (למשל אחרי שהוסיפו
 * כיסוי עם מגנט): עוצמת השדה אחרי התיקון צריכה להיות בערך של כדור הארץ.
 */
class HardIronCalibrator(
    /** טווח מינימלי בכל ציר (µT) כדי שהכיול ייחשב גמור. שדה כדור הארץ בישראל ≈ 44µT, סיבוב מלא נותן ≈ 88. */
    private val minRangeUt: Float = 40f,
) {
    private val min = FloatArray(3) { Float.MAX_VALUE }
    private val max = FloatArray(3) { -Float.MAX_VALUE }
    private var badSince = -1L

    val isCalibrated: Boolean
        get() = (0..2).all { max[it] - min[it] >= minRangeUt }

    /** כמה מהכיול הושלם (0-1), לפי הציר עם הטווח הקטן ביותר. */
    val progress: Float
        get() = (0..2).minOf { i ->
            if (max[i] < min[i]) 0f else ((max[i] - min[i]) / minRangeUt).coerceIn(0f, 1f)
        }

    fun reset() {
        min.fill(Float.MAX_VALUE); max.fill(-Float.MAX_VALUE); badSince = -1L
    }

    /**
     * מקבל מדידה גולמית (אחרי הפחתת ה-bias של הדרייבר, אם יש) ומחזיר את השדה המתוקן
     * לתוך [out]. [timeMs] משמש לזיהוי כיול שהתיישן.
     */
    fun correct(raw: FloatArray, out: FloatArray, timeMs: Long) {
        for (i in 0..2) {
            if (raw[i] < min[i]) min[i] = raw[i]
            if (raw[i] > max[i]) max[i] = raw[i]
        }
        if (!isCalibrated) {
            for (i in 0..2) out[i] = raw[i]
            return
        }
        for (i in 0..2) out[i] = raw[i] - (max[i] + min[i]) / 2f
        val magnitude = sqrt(out[0] * out[0] + out[1] * out[1] + out[2] * out[2])
        if (magnitude in 15f..100f) {
            badSince = -1L
        } else if (badSince < 0) {
            badSince = timeMs
        } else if (timeMs - badSince > STALE_MS) {
            // הכיול לא מתאים יותר - מתחילים מחדש מהמדידה הנוכחית
            reset()
            for (i in 0..2) { min[i] = raw[i]; max[i] = raw[i]; out[i] = raw[i] }
        }
    }

    /** הכיול כטקסט לשמירה ב-SharedPreferences. */
    fun save(): String = (min.toList() + max.toList()).joinToString(",")

    /** טוען כיול שנשמר. מחזיר false (ולא משנה כלום) אם הטקסט לא תקין. */
    fun restore(saved: String?): Boolean {
        val parts = saved?.split(",")?.mapNotNull { it.toFloatOrNull() } ?: return false
        if (parts.size != 6 || parts.any { !it.isFinite() || abs(it) > 10_000f }) return false
        for (i in 0..2) { min[i] = parts[i]; max[i] = parts[i + 3] }
        if (!isCalibrated) { reset(); return false }
        return true
    }

    private companion object {
        const val STALE_MS = 4_000L
    }
}

/**
 * מצפן בלי מגנטומטר (F22 Pro): הג'ירוסקופ (GAME_ROTATION_VECTOR) יודע בכמה מעלות
 * הטלפון הסתובב, אבל לא איפה הצפון. כשהולכים עם ראש הטלפון קדימה, כיוון התנועה
 * לפי ה-GPS הוא הכיוון האמיתי, וממנו מחשבים את ההפרש הקבוע בין הג'ירוסקופ לצפון.
 * אחרי כמה מדידות שמסכימות ביניהן הכיוון "נעול", והג'ירוסקופ מחזיק אותו גם בעמידה.
 * בלי נעילה אין כיוון בכלל (null), כדי לא להציג כיוון מומצא.
 */
class GpsGyroHeading(
    private val minSpeedMps: Float = 1.0f,
    private val samplesToLock: Int = 3,
    private val agreeDeg: Float = 35f,
    private val staleMs: Long = 10 * 60_000L,
) {
    private var yaw = Float.NaN
    private var offset = Float.NaN
    private var agreeing = 0
    private var candidate = Float.NaN
    private var candidateCount = 0
    private var lastFixMs = -1L
    var isLocked = false
        private set

    /** המסגרת של הג'ירוסקופ מתחילה מחדש בכל הרשמה לחיישן, אז גם הנעילה מתחילה מחדש. */
    fun reset() {
        yaw = Float.NaN; offset = Float.NaN; agreeing = 0
        candidate = Float.NaN; candidateCount = 0; lastFixMs = -1L; isLocked = false
    }

    /** כיוון הג'ירוסקופ (0-360, במסגרת שרירותית אבל קבועה). */
    fun onGyroYaw(yawDeg: Float) { yaw = yawDeg }

    /** מדידת GPS. [courseDeg] = כיוון התנועה מצפון אמיתי, null כשאין. */
    fun onGps(courseDeg: Float?, speedMps: Float, timeMs: Long) {
        if (courseDeg == null || yaw.isNaN() || speedMps < minSpeedMps) return
        val sample = norm(courseDeg - yaw)
        if (offset.isNaN()) {
            offset = sample; agreeing = 1
        } else if (abs(diff(sample, offset)) <= agreeDeg) {
            offset = CompassMath.smoothAngle(offset, sample, if (isLocked) 0.2f else 0.5f)
            agreeing++
            candidateCount = 0
        } else {
            // הטלפון הוחזק הצידה בזמן ההליכה, או שהג'ירוסקופ זז: רק כמה מדידות
            // רצופות שמסכימות ביניהן מחליפות את ההפרש
            if (!candidate.isNaN() && abs(diff(sample, candidate)) <= agreeDeg) candidateCount++ else {
                candidate = sample; candidateCount = 1
            }
            if (candidateCount >= samplesToLock) {
                offset = candidate; agreeing = candidateCount; candidateCount = 0
            } else return
        }
        if (agreeing >= samplesToLock) {
            isLocked = true
            lastFixMs = timeMs
        }
    }

    /** הכיוון מצפון אמיתי, או null כשעוד לא ננעל. */
    fun heading(): Float? = if (isLocked && !yaw.isNaN()) norm(yaw + offset) else null

    /** עבר הרבה זמן מאז המדידה האחרונה - הג'ירוסקופ אולי זז, כדאי ללכת שוב. */
    fun isStale(nowMs: Long): Boolean = isLocked && nowMs - lastFixMs > staleMs

    private fun norm(d: Float) = ((d % 360f) + 360f) % 360f
    private fun diff(a: Float, b: Float): Float {
        var d = a - b
        if (d > 180f) d -= 360f
        if (d < -180f) d += 360f
        return d
    }
}
