package com.future.tools

import com.future.tools.logic.CompassMath
import com.future.tools.logic.HardIronCalibrator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.cos
import kotlin.math.sin

class CompassMathTest {

    // שדה כדור הארץ בעולם (מזרח, צפון, למעלה) בערך כמו בישראל: 33µT אופקי, 29µT כלפי מטה
    private val earthField = floatArrayOf(0f, 33f, -29f)
    private val up = floatArrayOf(0f, 0f, 9.81f)

    /** מטריצה עולם←מכשיר מצירי המכשיר בעולם (עמודות X, Y, Z). */
    private fun deviceToWorld(x: FloatArray, y: FloatArray, z: FloatArray) =
        floatArrayOf(x[0], y[0], z[0], x[1], y[1], z[1], x[2], y[2], z[2])

    /** וקטור עולם בקואורדינטות המכשיר (כפל בשחלוף). */
    private fun toDevice(r: FloatArray, w: FloatArray) = FloatArray(3) { i -> r[i] * w[0] + r[3 + i] * w[1] + r[6 + i] * w[2] }

    /** מכשיר שהמשתמש מחזיק בהטיה [tiltDeg] (0=שטוח, 90=זקוף) ופונה ל-[headingDeg]. */
    private fun device(headingDeg: Double, tiltDeg: Double): FloatArray {
        val h = Math.toRadians(headingDeg); val t = Math.toRadians(tiltDeg)
        val fwd = floatArrayOf(sin(h).toFloat(), cos(h).toFloat(), 0f)
        val right = floatArrayOf(cos(h).toFloat(), -sin(h).toFloat(), 0f)
        // ראש הטלפון מתרומם מהכיוון קדימה כלפי מעלה, והמסך (Z) פונה מהשמיים אל המשתמש
        val y = floatArrayOf(fwd[0] * cos(t).toFloat(), fwd[1] * cos(t).toFloat(), sin(t).toFloat())
        val z = floatArrayOf(-fwd[0] * sin(t).toFloat(), -fwd[1] * sin(t).toFloat(), cos(t).toFloat())
        return deviceToWorld(right, y, z)
    }

    private fun headingOf(r: FloatArray, magOffset: FloatArray = FloatArray(3)): Float {
        val mag = toDevice(r, earthField).let { m -> FloatArray(3) { m[it] + magOffset[it] } }
        val rot = CompassMath.rotationMatrix(toDevice(r, up), mag)
        assertNotNull(rot)
        return CompassMath.headingDegrees(rot!!)
    }

    private fun assertAngle(expected: Float, actual: Float, tol: Float) {
        var d = (actual - expected) % 360f
        if (d > 180f) d -= 360f
        if (d < -180f) d += 360f
        assertEquals("expected $expected got $actual", 0f, d, tol)
    }

    @Test
    fun heading_correctInEveryHoldingAngle() {
        for (heading in listOf(0.0, 45.0, 90.0, 180.0, 270.0, 315.0)) {
            for (tilt in listOf(0.0, 30.0, 60.0, 90.0)) {
                assertAngle(heading.toFloat(), headingOf(device(heading, tilt)), 0.5f)
            }
        }
    }

    @Test
    fun smoothAngle_wrapsAcrossNorth() {
        val s = CompassMath.smoothAngle(350f, 10f, 0.5f)
        assertEquals(0f, s, 0.01f)
        assertEquals(355f, CompassMath.smoothAngle(5f, 345f, 0.5f), 0.01f)
    }

    @Test
    fun calibrator_removesHardIronOffset() {
        // מגנט בתוך הטלפון גדול משדה כדור הארץ - בלי כיול המחט "תקועה"
        val offset = floatArrayOf(120f, -80f, 200f)
        val cal = HardIronCalibrator()
        val out = FloatArray(3)
        var t = 0L
        // סיבוב בצורת 8: כל הכיוונים וההטיות
        for (heading in 0 until 360 step 15) for (tilt in -180 until 180 step 15) {
            val r = device(heading.toDouble(), tilt.toDouble())
            val m = toDevice(r, earthField)
            cal.correct(FloatArray(3) { m[it] + offset[it] }, out, t); t += 20
        }
        assertTrue(cal.isCalibrated)
        assertEquals(1f, cal.progress, 0f)
        for (heading in listOf(0.0, 90.0, 200.0)) {
            val r = device(heading, 60.0)
            val m = toDevice(r, earthField)
            cal.correct(FloatArray(3) { m[it] + offset[it] }, out, t); t += 20
            val rot = CompassMath.rotationMatrix(toDevice(r, up), out)!!
            assertAngle(heading.toFloat(), CompassMath.headingDegrees(rot), 8f)
        }
    }

    @Test
    fun calibrator_notCalibratedBeforeRotating_andSaveRestoreRoundTrip() {
        val cal = HardIronCalibrator()
        val out = FloatArray(3)
        cal.correct(floatArrayOf(10f, 20f, 30f), out, 0)
        assertFalse(cal.isCalibrated)
        assertTrue(cal.progress < 1f)
        assertFalse(HardIronCalibrator().restore(cal.save()))
        assertFalse(HardIronCalibrator().restore("garbage"))

        cal.correct(floatArrayOf(-50f, -40f, -30f), out, 10)
        cal.correct(floatArrayOf(50f, 60f, 70f), out, 20)
        assertTrue(cal.isCalibrated)
        val copy = HardIronCalibrator()
        assertTrue(copy.restore(cal.save()))
        val a = FloatArray(3); val b = FloatArray(3)
        cal.correct(floatArrayOf(30f, 0f, 20f), a, 30)
        copy.correct(floatArrayOf(30f, 0f, 20f), b, 30)
        assertEquals(a.toList(), b.toList())
    }

    @Test
    fun calibrator_resetsWhenCalibrationGoesStale() {
        val cal = HardIronCalibrator()
        val out = FloatArray(3)
        cal.correct(floatArrayOf(-44f, -44f, -44f), out, 0)
        cal.correct(floatArrayOf(44f, 44f, 44f), out, 10)
        assertTrue(cal.isCalibrated)
        // מגנט חדש (כיסוי) מזיז את השדה ב-300µT - אחרי כמה שניות הכיול מתאפס
        for (t in 20L..6_000L step 100) cal.correct(floatArrayOf(300f, 0f, 0f), out, t)
        assertFalse(cal.isCalibrated)
    }

    @Test
    fun gpsGyro_noHeadingUntilWalking_thenFollowsGyro() {
        val est = com.future.tools.logic.GpsGyroHeading()
        // ההפרש האמיתי בין מסגרת הג'ירוסקופ לצפון: 70°
        est.onGyroYaw(10f)
        assertEquals(null, est.heading())
        est.onGps(80f, 0.3f, 0)          // עומדים - לא נחשב
        assertEquals(null, est.heading())
        est.onGps(80f, 1.4f, 1000); est.onGps(81f, 1.4f, 2000)
        assertEquals(null, est.heading()) // עוד לא מספיק מדידות
        est.onGps(79f, 1.4f, 3000)
        assertAngle(80f, est.heading()!!, 3f)
        // מסתובבים במקום 90° ימינה: הג'ירוסקופ לבד מזיז את הכיוון
        est.onGyroYaw(100f)
        assertAngle(170f, est.heading()!!, 3f)
        assertFalse(est.isStale(4000))
        assertTrue(est.isStale(3000 + 11 * 60_000L))
        est.reset()
        assertEquals(null, est.heading())
    }

    @Test
    fun gpsGyro_singleSidewaysSampleDoesNotMoveHeading_butConsistentOnesDo() {
        val est = com.future.tools.logic.GpsGyroHeading()
        est.onGyroYaw(0f)
        for (t in 0L..3L) est.onGps(350f, 1.5f, t * 1000)
        assertAngle(350f, est.heading()!!, 3f)
        est.onGps(80f, 1.5f, 5000)        // מדידה אחת חריגה
        assertAngle(350f, est.heading()!!, 3f)
        est.onGps(81f, 1.5f, 6000); est.onGps(79f, 1.5f, 7000)
        assertAngle(80f, est.heading()!!, 5f)
    }
}
