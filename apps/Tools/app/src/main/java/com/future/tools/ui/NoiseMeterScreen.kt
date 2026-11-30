package com.future.tools.ui

import com.future.sharednav.i18n.tr
import com.future.sharednav.theme.subtleTextColor
import com.future.sharednav.theme.mutedTextColor

import com.future.sharednav.theme.FutureTypography
import android.Manifest
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Handler
import android.os.Looper
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.future.sharednav.theme.FutureTheme
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.roundToInt

private const val SAMPLE_RATE = 44100

/** מצב המדידה: עוצמה, ואם המיקרופון לא זמין (תפוס באפליקציה אחרת או נכשל באתחול). */
private data class NoiseState(val db: Float, val micUnavailable: Boolean)

/** קורא רמת עוצמה גולמית מהמיקרופון וממיר אותה לדציבלים משוערים (יחסי - לא
 * כיול אבסולוטי מול מד SPL מקצועי, אבל שימושי להשוואה בין סביבות). */
@Composable
private fun rememberDecibels(enabled: Boolean): NoiseState {
    var db by remember { mutableFloatStateOf(0f) }
    var micUnavailable by remember { mutableStateOf(false) }
    // הקריאות מגיעות מ-Thread ההקלטה - ה-state של Compose מתעדכן רק מה-Main thread
    val mainHandler = remember { Handler(Looper.getMainLooper()) }

    val resumed by rememberIsResumed()
    DisposableEffect(enabled, resumed) {
        if (!enabled || !resumed) return@DisposableEffect onDispose {}

        val running = java.util.concurrent.atomic.AtomicBoolean(true)
        val thread = Thread {
            var record: AudioRecord? = null
            try {
                val minBufSize = AudioRecord.getMinBufferSize(
                    SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT
                )
                if (minBufSize <= 0) {
                    mainHandler.post { micUnavailable = true }
                    return@Thread
                }
                val bufSize = max(minBufSize, 2048)
                @Suppress("MissingPermission")
                val rec = AudioRecord(
                    MediaRecorder.AudioSource.MIC, SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, bufSize
                )
                record = rec
                if (rec.state != AudioRecord.STATE_INITIALIZED) {
                    // המיקרופון תפוס באפליקציה אחרת - מציגים את זה, לא 0 dB "שקט"
                    mainHandler.post { micUnavailable = true }
                    return@Thread
                }
                rec.startRecording()
                val buffer = ShortArray(bufSize)
                while (running.get()) {
                    val read = rec.read(buffer, 0, bufSize)
                    if (read > 0) {
                        var sum = 0.0
                        for (i in 0 until read) sum += (buffer[i] * buffer[i]).toDouble()
                        val rms = kotlin.math.sqrt(sum / read)
                        val calculatedDb = if (rms > 1.0) 20 * log10(rms) else 0.0
                        val value = calculatedDb.toFloat().coerceIn(0f, 120f)
                        mainHandler.post { db = value }
                    }
                }
            } catch (e: Exception) {
                // אין הרשאה/מיקרופון תפוס - מסמנים שהמיקרופון לא זמין
                mainHandler.post { micUnavailable = true }
            } finally {
                try { record?.stop() } catch (e: Exception) {
                    android.util.Log.w("NoiseMeterScreen", "rememberDecibels failed", e)
                }
                record?.release()
            }
        }
        thread.start()

        onDispose {
            // דגל volatile-כמו: הלולאה נעצרת אחרי read הבא, וה-finally משחרר את המיקרופון
            running.set(false)
            thread.interrupt()
        }
    }

    return NoiseState(db, micUnavailable)
}

private fun levelLabel(db: Float): String = when {
    db < 30f -> tr("שקט")
    db < 50f -> tr("רגוע")
    db < 65f -> tr("שיחה רגילה")
    db < 80f -> tr("רועש")
    db < 95f -> tr("רועש מאוד")
    else -> tr("חשוף לנזק שמיעה")
}

@Composable
fun NoiseMeterScreen(theme: FutureTheme, onBack: () -> Unit) {
    val hasPermission by rememberRuntimePermission(Manifest.permission.RECORD_AUDIO)
    val noise = rememberDecibels(enabled = hasPermission)
    val db = noise.db

    CompositionLocalProvider(LocalLayoutDirection provides com.future.sharednav.i18n.Tr.layoutDirection) {
        Box(modifier = Modifier.fillMaxSize().background(theme.backgroundColor)) {
            Column(modifier = Modifier.fillMaxSize()) {
                ToolsHeader(title = tr("מד רעש"), theme = theme, onBack = onBack)

                Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    if (!hasPermission) {
                        Text(
                            tr("נדרשת הרשאת מיקרופון כדי למדוד רעש"),
                            color = theme.mutedTextColor,
                            fontSize = FutureTypography.body,
                            modifier = Modifier.padding(horizontal = 32.dp)
                        )
                    } else if (noise.micUnavailable) {
                        Text(
                            "המיקרופון בשימוש באפליקציה אחרת או לא זמין כרגע",
                            color = theme.mutedTextColor,
                            fontSize = FutureTypography.body,
                            modifier = Modifier.padding(horizontal = 32.dp)
                        )
                    } else {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            NoiseGauge(db = db, theme = theme)
                            Spacer(modifier = Modifier.height(20.dp))
                            // LRI…PDI: בלי זה ה-BiDi של המסך הציג "dB 19".
                            Text("⁦${db.roundToInt()} dB⁩", color = theme.textColor, fontSize = FutureTypography.display, fontWeight = FontWeight.Light)
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(levelLabel(db), color = theme.accentColor, fontSize = FutureTypography.bodyLarge, fontWeight = FontWeight.Medium)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NoiseGauge(db: Float, theme: FutureTheme) {
    val size = 220.dp
    val fraction = (db / 120f).coerceIn(0f, 1f)
    val gaugeColor = when {
        db < 50f -> theme.successColor
        db < 80f -> theme.warningColor
        else -> theme.dangerColor
    }
    Box(modifier = Modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokeWidth = 16.dp.toPx()
            val arcSize = Size(this.size.width - strokeWidth, this.size.height - strokeWidth)
            val topLeft = Offset(strokeWidth / 2, strokeWidth / 2)
            drawArc(
                color = theme.textColor.copy(alpha = 0.1f),
                startAngle = 135f, sweepAngle = 270f, useCenter = false,
                topLeft = topLeft, size = arcSize,
                style = Stroke(width = strokeWidth, cap = androidx.compose.ui.graphics.StrokeCap.Round)
            )
            drawArc(
                color = gaugeColor,
                startAngle = 135f, sweepAngle = 270f * fraction, useCenter = false,
                topLeft = topLeft, size = arcSize,
                style = Stroke(width = strokeWidth, cap = androidx.compose.ui.graphics.StrokeCap.Round)
            )
        }
    }
}
