package com.future.tools.ui

import com.future.sharednav.i18n.tr
import com.future.sharednav.theme.textAlpha
import com.future.sharednav.theme.subtleTextColor
import com.future.sharednav.theme.mutedTextColor

import com.future.sharednav.theme.FutureTypography
import android.Manifest
import android.annotation.SuppressLint
import android.hardware.GeomagneticField
import android.hardware.Sensor
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.future.sharednav.theme.FutureTheme
import com.future.tools.logic.CompassMath
import com.future.tools.logic.GpsGyroHeading
import com.future.tools.logic.HardIronCalibrator
import kotlin.math.roundToInt

private fun cardinalFor(degrees: Float): String {
    val dirs = listOf(tr("צפון"), tr("צפון-מזרח"), tr("מזרח"), tr("דרום-מזרח"), tr("דרום"), tr("דרום-מערב"), tr("מערב"), tr("צפון-מערב"))
    val index = (((degrees + 22.5f) / 45f).toInt()) % 8
    return dirs[if (index < 0) index + 8 else index]
}

/** [calibration] - כמה מכיול המגנטומטר הושלם (0-1). 1 = מכויל, או שהחיישן כבר מכויל בחומרה. */
private data class CompassState(
    val azimuth: Float,
    val hasSensors: Boolean,
    val calibration: Float,
    /** למה אין כיוון (חיישן שלא שולח נתונים), או null כשהכול עובד */
    val problem: String? = null,
    /** מאיפה הכיוון: מגנטומטר, GPS+ג'ירוסקופ, או עוד אין כיוון */
    val source: HeadingSource = HeadingSource.MAGNETIC,
    /** במצב GPS+ג'ירוסקופ: עבר הרבה זמן מאז שננעל, כדאי ללכת שוב */
    val stale: Boolean = false,
)

private enum class HeadingSource { MAGNETIC, GPS_GYRO, NONE }
private data class AltitudeState(val meters: Float?, val hasSensor: Boolean)

/** גובה משוער מעל פני הים לפי חיישן הלחץ הברומטרי, מוחלק בפילטר low-pass -
 * מבוסס על הנחת לחץ ים סטנדרטי, לא כיול GPS, ולכן זה קירוב ולא מדידה מדויקת. */
@Composable
private fun rememberAltitudeState(): AltitudeState {
    val context = LocalContext.current
    var meters by remember { mutableStateOf<Float?>(null) }
    var hasSensor by remember { mutableStateOf(true) }

    val resumed by rememberIsResumed()
    DisposableEffect(resumed) {
        if (!resumed) return@DisposableEffect onDispose {}
        val sensorManager = context.getSystemService(android.content.Context.SENSOR_SERVICE) as SensorManager
        val pressureSensor = sensorManager.getDefaultSensor(Sensor.TYPE_PRESSURE)
        hasSensor = pressureSensor != null
        var smoothed: Float? = null

        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                val altitude = SensorManager.getAltitude(SensorManager.PRESSURE_STANDARD_ATMOSPHERE, event.values[0])
                smoothed = if (smoothed == null) altitude else smoothed!! + (altitude - smoothed!!) * 0.1f
                meters = smoothed
            }
            override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) {}
        }

        if (pressureSensor != null) {
            sensorManager.registerListener(listener, pressureSensor, SensorManager.SENSOR_DELAY_UI)
        }

        onDispose { sensorManager.unregisterListener(listener) }
    }

    return AltitudeState(meters, hasSensor)
}

private const val CALIBRATION_PREFS = "compass_calibration"
private const val CALIBRATION_KEY = "hard_iron"

/**
 * מחזיר את הכיוון הנוכחי (0-360, 0=צפון) על בסיס חיישני תאוצה ומגנטומטר, מוחלק
 * בפילטר low-pass, האם החיישנים קיימים במכשיר, והאם המגנטומטר מכויל.
 */
@Composable
private fun rememberCompassState(gpsGyro: GpsGyroHeading): CompassState {
    val context = LocalContext.current
    var azimuth by remember { mutableFloatStateOf(0f) }
    var hasSensors by remember { mutableStateOf(true) }
    var calibration by remember { mutableFloatStateOf(1f) }
    var problem by remember { mutableStateOf<String?>(null) }
    var source by remember { mutableStateOf(HeadingSource.NONE) }
    var stale by remember { mutableStateOf(false) }

    val resumed by rememberIsResumed()
    DisposableEffect(resumed) {
        if (!resumed) return@DisposableEffect onDispose {}
        val sensorManager = context.getSystemService(android.content.Context.SENSOR_SERVICE) as SensorManager
        val prefs = context.getSharedPreferences(CALIBRATION_PREFS, android.content.Context.MODE_PRIVATE)
        val accelerometer = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        // ב-F22 Pro יש רק מגנטומטר לא-מכויל (UNCALI_MAG), בלי bias מהדרייבר.
        // במקרה כזה מכיילים בעצמנו (HardIronCalibrator) ושומרים את הכיול.
        // נרשמים לכל המגנטומטרים שהמכשיר מציג (מכויל/לא מכויל, wake-up או לא),
        // ומשתמשים בראשון ששולח נתונים אמיתיים. ה-default לבד החזיר שם חיישן ששתק.
        val magnetometers = (sensorManager.getSensorList(Sensor.TYPE_MAGNETIC_FIELD) +
            sensorManager.getSensorList(Sensor.TYPE_MAGNETIC_FIELD_UNCALIBRATED)).distinct()
        // בלי מגנטומטר שעובד (F22 Pro): הג'ירוסקופ מחזיק כיוון שה-GPS קובע בהליכה (GpsGyroHeading)
        val gameRotation = sensorManager.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR)
        val gameMatrix = FloatArray(9)
        gpsGyro.reset()
        source = HeadingSource.NONE
        hasSensors = accelerometer != null && (magnetometers.isNotEmpty() || gameRotation != null)
        val calibrator = HardIronCalibrator()
        calibrator.restore(prefs.getString(CALIBRATION_KEY, null))
        var needsCalibration = magnetometers.none { it.type == Sensor.TYPE_MAGNETIC_FIELD }
        calibration = if (needsCalibration) calibrator.progress else 1f
        var magSource: Sensor? = null
        var magRegistered = 0
        var accelEvents = 0
        var magEvents = 0
        var headingEvents = 0
        val startedAt = android.os.SystemClock.elapsedRealtime()
        var savedCalibrated = calibrator.isCalibrated

        val gravity = FloatArray(3)
        val geomagnetic = FloatArray(3)
        val raw = FloatArray(3)
        var hasGravity = false
        var hasGeomagnetic = false
        var smoothed = Float.NaN

        fun updateProblem() {
            if (headingEvents > 0 || gameRotation != null) { problem = null; return }
            if (android.os.SystemClock.elapsedRealtime() - startedAt < 3_000L) return
            if (problem == null) android.util.Log.w("FutureCompass", "no heading after 3s: accel=$accelEvents mag=$magEvents registered=$magRegistered/${magnetometers.size} source=${magSource?.name}")
            problem = when {
                accelEvents == 0 -> tr("חיישן התאוצה לא שולח נתונים")
                magEvents == 0 && magRegistered == 0 -> tr("המערכת דחתה את החיבור למגנטומטר") + " (" + magnetometers.joinToString { it.name } + ")"
                magEvents == 0 -> tr("המגנטומטר לא שולח נתונים") + " (" + magnetometers.joinToString { it.name } + ")"
                magSource == null -> tr("המגנטומטר מחזיר רק אפסים")
                else -> tr("לא ניתן לחשב כיוון מהחיישנים")
            }
        }
        // גם אם אף חיישן לא שולח כלום, אחרי 3 שניות מראים מה חסר
        val handler = android.os.Handler(android.os.Looper.getMainLooper())
        handler.postDelayed({ updateProblem() }, 3_200L)

        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                if (event.sensor.type == Sensor.TYPE_MAGNETIC_FIELD || event.sensor.type == Sensor.TYPE_MAGNETIC_FIELD_UNCALIBRATED) {
                    magEvents++
                    if (magSource == null) {
                        // חיישן שמחזיר רק אפסים לא נחשב "שולח נתונים"
                        if (event.values.size < 3 || (event.values[0] == 0f && event.values[1] == 0f && event.values[2] == 0f)) return
                        magSource = event.sensor
                        needsCalibration = event.sensor.type == Sensor.TYPE_MAGNETIC_FIELD_UNCALIBRATED
                        calibration = if (needsCalibration) calibrator.progress else 1f
                    }
                    if (event.sensor != magSource) return
                }
                if (event.sensor.type == Sensor.TYPE_GAME_ROTATION_VECTOR) {
                    SensorManager.getRotationMatrixFromVector(gameMatrix, event.values)
                    gpsGyro.onGyroYaw(CompassMath.headingDegrees(gameMatrix))
                    // המגנטומטר עובד - הוא קובע. אחרת הכיוון מה-GPS+ג'ירוסקופ, ורק אחרי נעילה
                    if (headingEvents == 0) {
                        val h = gpsGyro.heading()
                        if (h != null) {
                            smoothed = if (smoothed.isNaN()) h else CompassMath.smoothAngle(smoothed, h, 0.3f)
                            azimuth = smoothed
                            source = HeadingSource.GPS_GYRO
                            stale = gpsGyro.isStale(System.currentTimeMillis())
                        } else source = HeadingSource.NONE
                    }
                    return
                }
                when (event.sensor.type) {
                    Sensor.TYPE_ACCELEROMETER -> {
                        accelEvents++
                        // low-pass: רעד היד לא מזיז את המחט
                        for (i in 0..2) {
                            gravity[i] = if (hasGravity) gravity[i] + (event.values[i] - gravity[i]) * 0.2f else event.values[i]
                        }
                        hasGravity = true
                    }
                    Sensor.TYPE_MAGNETIC_FIELD -> {
                        System.arraycopy(event.values, 0, geomagnetic, 0, 3)
                        hasGeomagnetic = true
                    }
                    Sensor.TYPE_MAGNETIC_FIELD_UNCALIBRATED -> {
                        for (i in 0..2) raw[i] = event.values[i] - event.values.getOrElse(i + 3) { 0f }
                        calibrator.correct(raw, geomagnetic, android.os.SystemClock.elapsedRealtime())
                        calibration = calibrator.progress
                        if (calibrator.isCalibrated != savedCalibrated) {
                            savedCalibrated = calibrator.isCalibrated
                            prefs.edit().putString(CALIBRATION_KEY, if (savedCalibrated) calibrator.save() else null).apply()
                        }
                        hasGeomagnetic = true
                    }
                }
                if (hasGravity && hasGeomagnetic) {
                    val rotation = CompassMath.rotationMatrix(gravity, geomagnetic) ?: return
                    // כיוון לפי ראש הטלפון כשהוא שטוח ולפי הגב כשהוא זקוף (ראו CompassMath)
                    val degrees = CompassMath.headingDegrees(rotation)
                    smoothed = if (smoothed.isNaN()) degrees else CompassMath.smoothAngle(smoothed, degrees, 0.15f)
                    azimuth = smoothed
                    headingEvents++
                    source = HeadingSource.MAGNETIC
                }
                updateProblem()
            }
            override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) {}
        }

        if (hasSensors) {
            sensorManager.registerListener(listener, accelerometer, SensorManager.SENSOR_DELAY_GAME)
            magnetometers.forEach {
                val ok = sensorManager.registerListener(listener, it, SensorManager.SENSOR_DELAY_GAME)
                if (ok) magRegistered++
                // נכנס ל-logcat, כדי שאפשר יהיה לאבחן מהמחשב (adb logcat -s FutureCompass)
                android.util.Log.i("FutureCompass", "register ${it.name} type=${it.type} vendor=${it.vendor} wakeUp=${it.isWakeUpSensor} -> $ok")
            }
            if (gameRotation != null) sensorManager.registerListener(listener, gameRotation, SensorManager.SENSOR_DELAY_GAME)
        }

        onDispose {
            sensorManager.unregisterListener(listener)
            handler.removeCallbacksAndMessages(null)
            // שומרים גם את ההתקדמות של כיול שהושלם, כדי שבפעם הבאה הוא יהיה מדויק יותר
            if (needsCalibration && calibrator.isCalibrated) {
                prefs.edit().putString(CALIBRATION_KEY, calibrator.save()).apply()
            }
        }
    }

    return CompassState(azimuth, hasSensors, calibration, problem, source, stale)
}

private data class LocationFix(
    val latitude: Double,
    val longitude: Double,
    val altitude: Double?,
    val accuracy: Float,
    val declination: Float,
    /** כיוון התנועה לפי ה-GPS - רק כשזזים מספיק מהר כדי שיהיה אמין */
    val course: Float?,
    /** כיוון התנועה הגולמי ומהירות - ל-GpsGyroHeading, שמחליט בעצמו מתי הם אמינים */
    val bearing: Float? = null,
    val speed: Float = 0f,
    val timeMs: Long = 0L,
)

private const val JERUSALEM_LAT = 31.7781
private const val JERUSALEM_LON = 35.2354

/** כיוון (0-360 מצפון אמיתי) מהנקודה הנוכחית לנקודת היעד, לפי מסלול מעגל גדול. */
private fun bearingTo(lat: Double, lon: Double, toLat: Double, toLon: Double): Float {
    val p1 = Math.toRadians(lat); val p2 = Math.toRadians(toLat)
    val dl = Math.toRadians(toLon - lon)
    val y = kotlin.math.sin(dl) * kotlin.math.cos(p2)
    val x = kotlin.math.cos(p1) * kotlin.math.sin(p2) - kotlin.math.sin(p1) * kotlin.math.cos(p2) * kotlin.math.cos(dl)
    return ((Math.toDegrees(kotlin.math.atan2(y, x)) + 360.0) % 360.0).toFloat()
}

/**
 * מיקום נוכחי מ-GPS/רשת. ממנו נגזרת סטיית המגנטיות (GeomagneticField) כדי
 * להפוך את הכיוון המגנטי של החיישן לצפון אמיתי, ובתנועה גם כיוון ה-GPS עצמו.
 */
@SuppressLint("MissingPermission")
@Composable
private fun rememberLocationFix(enabled: Boolean): LocationFix? {
    val context = LocalContext.current
    var fix by remember { mutableStateOf<LocationFix?>(null) }

    val resumed by rememberIsResumed()
    DisposableEffect(enabled, resumed) {
        if (!enabled || !resumed) return@DisposableEffect onDispose {}
        val lm = context.getSystemService(android.content.Context.LOCATION_SERVICE) as LocationManager
        fun publish(location: Location) {
            val field = GeomagneticField(
                location.latitude.toFloat(), location.longitude.toFloat(),
                location.altitude.toFloat(), System.currentTimeMillis()
            )
            fix = LocationFix(
                latitude = location.latitude,
                longitude = location.longitude,
                altitude = if (location.hasAltitude()) location.altitude else null,
                accuracy = location.accuracy,
                declination = field.declination,
                course = if (location.hasBearing() && location.hasSpeed() && location.speed > 1.5f) location.bearing else null,
                bearing = if (location.hasBearing()) location.bearing else null,
                speed = if (location.hasSpeed()) location.speed else 0f,
                timeMs = location.time,
            )
        }
        val listener = object : LocationListener {
            override fun onLocationChanged(location: Location) = publish(location)
            override fun onProviderEnabled(provider: String) {}
            override fun onProviderDisabled(provider: String) {}
            @Deprecated("Deprecated in Java")
            override fun onStatusChanged(provider: String?, status: Int, extras: android.os.Bundle?) {}
        }
        val providers = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
            .filter { runCatching { lm.isProviderEnabled(it) }.getOrDefault(false) }
        // מיקום אחרון ידוע - כדי שהצפון האמיתי יופיע מיד, לפני שה-GPS ננעל
        providers.mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }
            .maxByOrNull { it.time }?.let(::publish)
        providers.forEach {
            runCatching { lm.requestLocationUpdates(it, 1000L, 0f, listener, android.os.Looper.getMainLooper()) }
        }
        onDispose { lm.removeUpdates(listener) }
    }
    return fix
}

private fun formatCoordinate(value: Double, positive: String, negative: String): String {
    val abs = kotlin.math.abs(value)
    val degrees = abs.toInt()
    val minutesFull = (abs - degrees) * 60
    val minutes = minutesFull.toInt()
    val seconds = (minutesFull - minutes) * 60
    return "%d°%02d'%04.1f\" %s".format(degrees, minutes, seconds, if (value >= 0) positive else negative)
}

@Composable
fun CompassScreen(theme: FutureTheme, onBack: () -> Unit) {
    val gpsGyro = remember { GpsGyroHeading() }
    val compassState = rememberCompassState(gpsGyro)
    // מיקום מדויק: בלי מגנטומטר (F22 Pro) הכיוון נקבע מכיוון ההליכה לפי ה-GPS.
    // אנדרואיד 12 מחייב לבקש מדויק ומקורב יחד; אם אישרו רק מקורב, אין GPS ולכן אין כיוון.
    val locationPermissions by rememberRuntimePermissions(
        arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
    )
    val hasLocationPermission = locationPermissions.values.any { it }
    val hasPreciseLocation = locationPermissions[Manifest.permission.ACCESS_FINE_LOCATION] == true
    // מפתח על "מדויק": כשמאשרים מדויק אחרי מקורב, נרשמים מחדש גם ל-GPS
    val fix = key(hasPreciseLocation) { rememberLocationFix(hasLocationPermission) }
    LaunchedEffect(fix) { fix?.let { gpsGyro.onGps(it.bearing, it.speed, it.timeMs) } }
    val noHeading = compassState.source == HeadingSource.NONE
    // מגנטומטר: צפון מגנטי + סטייה מקומית. GPS+ג'ירוסקופ: כבר צפון אמיתי.
    val azimuth = when {
        compassState.source == HeadingSource.GPS_GYRO -> compassState.azimuth
        fix?.course != null -> fix.course
        fix != null -> (compassState.azimuth + fix.declination + 360f) % 360f
        else -> compassState.azimuth
    }
    val jerusalemBearing = fix?.let { bearingTo(it.latitude, it.longitude, JERUSALEM_LAT, JERUSALEM_LON) }
    val altitudeState = rememberAltitudeState()

    CompositionLocalProvider(LocalLayoutDirection provides com.future.sharednav.i18n.Tr.layoutDirection) {
        Box(modifier = Modifier.fillMaxSize().background(theme.backgroundColor)) {
            Column(modifier = Modifier.fillMaxSize()) {
                ToolsHeader(title = tr("מצפן"), theme = theme, onBack = onBack)

                Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    if (!compassState.hasSensors) {
                        Text(
                            tr("לא נמצא חיישן מצפן (תאוצה/מגנטומטר) במכשיר הזה"),
                            color = theme.mutedTextColor,
                            fontSize = FutureTypography.body,
                            modifier = Modifier.padding(horizontal = 32.dp)
                        )
                    } else {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                          if (noHeading) {
                            // אין עדיין כיוון: לא מציגים מחט או מעלות מומצאות
                            Text(tr("עדיין אין כיוון"), color = theme.textColor, fontSize = FutureTypography.title, fontWeight = FontWeight.Medium)
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                when {
                                    compassState.problem != null -> compassState.problem
                                    !hasPreciseLocation -> tr("כדי למצוא כיוון צריך לאשר מיקום מדויק")
                                    fix == null -> tr("מחפש GPS. כדאי לצאת החוצה")
                                    else -> tr("צעדו כמה צעדים בחוץ, עם ראש הטלפון קדימה. ה-GPS יקבע את הכיוון, והטלפון ישמור אותו גם בעמידה")
                                },
                                color = theme.accentColor,
                                fontSize = FutureTypography.body,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                modifier = Modifier.padding(horizontal = 24.dp)
                            )
                          } else {
                            CompassRose(azimuth = azimuth, targetBearing = jerusalemBearing, theme = theme)
                            Spacer(modifier = Modifier.height(16.dp))
                            Text("${azimuth.roundToInt() % 360}°", color = theme.textColor, fontSize = FutureTypography.display, fontWeight = FontWeight.Light)
                            Text(cardinalFor(azimuth), color = theme.mutedTextColor, fontSize = FutureTypography.bodyLarge)
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                when {
                                    compassState.source == HeadingSource.GPS_GYRO && compassState.stale -> tr("כיוון לפי GPS וג'ירוסקופ · כדאי לצעוד שוב כמה צעדים")
                                    compassState.source == HeadingSource.GPS_GYRO -> tr("כיוון לפי GPS וג'ירוסקופ")
                                    fix?.course != null -> tr("כיוון תנועה לפי GPS")
                                    fix != null -> "צפון אמיתי · סטייה מגנטית ${"%.1f".format(fix.declination)}°"
                                    !hasLocationPermission -> tr("צפון מגנטי · אין הרשאת מיקום")
                                    else -> tr("צפון מגנטי · מחפש מיקום")
                                },
                                color = theme.subtleTextColor,
                                fontSize = FutureTypography.caption
                            )
                            if (compassState.problem != null) {
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    compassState.problem,
                                    color = theme.accentColor,
                                    fontSize = FutureTypography.caption,
                                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                    modifier = Modifier.padding(horizontal = 24.dp)
                                )
                            } else if (compassState.source == HeadingSource.MAGNETIC && compassState.calibration < 1f) {
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    tr("כיול {0}% · סובבו את הטלפון לאט בצורת 8, לכל הכיוונים", (compassState.calibration * 100).roundToInt()),
                                    color = theme.accentColor,
                                    fontSize = FutureTypography.caption,
                                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                    modifier = Modifier.padding(horizontal = 24.dp)
                                )
                            }
                          }
                            Spacer(modifier = Modifier.height(14.dp))
                            if (fix != null) {
                                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                    Text(
                                        "${formatCoordinate(fix.latitude, "N", "S")}   ${formatCoordinate(fix.longitude, "E", "W")}",
                                        color = theme.textColor,
                                        fontSize = FutureTypography.body,
                                        fontFamily = FutureTypography.monoFamily
                                    )
                                }
                                Text(
                                    tr("דיוק ±{0} מ'", fix.accuracy.roundToInt()) + (jerusalemBearing?.let { tr(" · ירושלים {0}°", it.roundToInt()) } ?: ""),
                                    color = theme.subtleTextColor,
                                    fontSize = FutureTypography.caption
                                )
                                Spacer(modifier = Modifier.height(10.dp))
                            }
                            AltitudeRow(altitudeState = altitudeState, gpsAltitude = fix?.altitude, theme = theme)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AltitudeRow(altitudeState: AltitudeState, gpsAltitude: Double?, theme: FutureTheme) {
    if (!altitudeState.hasSensor && gpsAltitude != null) {
        Text("${gpsAltitude.roundToInt()} מ' מעל פני הים (GPS)", color = theme.textColor, fontSize = FutureTypography.title, fontWeight = FontWeight.Medium)
        return
    }
    if (!altitudeState.hasSensor) {
        Text(
            tr("אין חיישן לחץ ברומטרי - לא ניתן למדוד גובה"),
            color = theme.subtleTextColor,
            fontSize = FutureTypography.label
        )
        return
    }
    val meters = altitudeState.meters
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            if (meters != null) tr("{0} מ' מעל פני הים", meters.roundToInt()) else tr("מודד גובה"),
            color = theme.textColor,
            fontSize = FutureTypography.title,
            fontWeight = FontWeight.Medium
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(tr("גובה משוער לפי לחץ אטמוספרי"), color = theme.subtleTextColor, fontSize = FutureTypography.caption)
    }
}

@Composable
private fun CompassRose(azimuth: Float, targetBearing: Float?, theme: FutureTheme) {
    // המסך הוא 320x480dp - וורד קטן יותר משאיר מקום לקואורדינטות ולגובה
    val size = 160.dp
    Box(modifier = Modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val radius = this.size.minDimension / 2f
            drawCircle(color = theme.textColor.copy(alpha = 0.08f), radius = radius)
            drawCircle(color = theme.textAlpha(30), radius = radius, style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.dp.toPx()))

            // הכיוונים מסתובבים נגד כיוון האזימוט כך שהתו "N" תמיד מצביע צפון אמיתי
            rotate(degrees = -azimuth) {
                val labels = listOf("N" to 0f, "E" to 90f, "S" to 180f, "W" to 270f)
                labels.forEach { (label, angle) ->
                    val rad = Math.toRadians((angle - 90).toDouble())
                    val labelRadius = radius * 0.78f
                    val x = center.x + (labelRadius * kotlin.math.cos(rad)).toFloat()
                    val y = center.y + (labelRadius * kotlin.math.sin(rad)).toFloat()
                    drawContext.canvas.nativeCanvas.apply {
                        val paint = android.graphics.Paint().apply {
                            color = if (label == "N") theme.accentColor.toArgb() else theme.textColor.copy(alpha = 0.55f).toArgb()
                            textSize = FutureTypography.dialog.toPx()
                            textAlign = android.graphics.Paint.Align.CENTER
                            isFakeBoldText = label == "N"
                        }
                        drawText(label, x, y + paint.textSize / 3, paint)
                    }
                }
                for (tick in 0 until 360 step 15) {
                    val rad = Math.toRadians((tick - 90).toDouble())
                    val outer = radius * 0.95f
                    val inner = if (tick % 90 == 0) radius * 0.82f else radius * 0.88f
                    val p1 = Offset(center.x + (outer * kotlin.math.cos(rad)).toFloat(), center.y + (outer * kotlin.math.sin(rad)).toFloat())
                    val p2 = Offset(center.x + (inner * kotlin.math.cos(rad)).toFloat(), center.y + (inner * kotlin.math.sin(rad)).toFloat())
                    drawLine(color = theme.textColor.copy(alpha = 0.3f), start = p1, end = p2, strokeWidth = 1.5.dp.toPx())
                }
            }

            // סמן כיוון ירושלים על היקף הוורד - זז יחד עם הכיוונים
            if (targetBearing != null) {
                val rad = Math.toRadians((targetBearing - azimuth - 90).toDouble())
                val r = radius * 0.62f
                drawCircle(
                    color = theme.successColor,
                    radius = 6.dp.toPx(),
                    center = Offset(center.x + (r * kotlin.math.cos(rad)).toFloat(), center.y + (r * kotlin.math.sin(rad)).toFloat())
                )
            }

            // המחט מצביעה תמיד למעלה - כלפי הכיוון שהמכשיר עצמו פונה אליו
            val needleLength = radius * 0.6f
            drawLine(
                color = theme.accentColor,
                start = center,
                end = Offset(center.x, center.y - needleLength),
                strokeWidth = 3.dp.toPx(),
                cap = androidx.compose.ui.graphics.StrokeCap.Round
            )
            drawCircle(color = theme.accentColor, radius = 5.dp.toPx(), center = center)
        }
    }
}
