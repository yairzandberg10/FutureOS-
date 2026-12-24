package com.future.assistant.asr

import android.content.Context
import java.io.File
import java.io.FileOutputStream

/**
 * עטיפת Kotlin נוחה סביב Whisper.cpp (מנוע זיהוי דיבור מקומי, native) +
 * Recorder - מקליטה ומתמללת לגמרי בתוך האפליקציה, בלי להסתמך על שירות
 * זיהוי הדיבור של המערכת (SpeechRecognizer/RecognitionService) שיכול
 * להיות חסום ברמת המכשיר (למשל ע"י Device Admin/MDM שחוסם RECORD_AUDIO
 * לאפליקציית המערכת שמבצעת את הזיהוי בפועל, גם כשלאפליקציה שלנו יש הרשאת
 * מיקרופון תקינה משלה). בניגוד לגישת TFLite הקודמת, כאן השפה (עברית)
 * נבחרת בזמן ריצה ולא צרובה בתוך המודל.
 */
class LocalSpeechEngine(private val context: Context) {
    private val recorder = Recorder(context)
    // קובץ ייחודי לכל מופע: העוזר והשירות (AssistantRecognitionService) לא מוחקים
    // את ההקלטה של השני (cancelRecording מוחק את הקובץ).
    private val wavFile = File(context.filesDir, "assistant_recording_${System.nanoTime()}.wav")

    /** טוען את המודל מה-assets (מעתיק לאחסון פנימי בפעם הראשונה). חוסם - יש לקרוא מ-thread ברקע. */
    fun loadModel() = preload(context)

    // בזמן הקלטה המודל לא משתחרר (ר' hold) - התמלול בסופה צריך אותו
    private var holdingForRecording = false

    private fun holdForRecording(on: Boolean) = synchronized(this) {
        if (on == holdingForRecording) return@synchronized
        holdingForRecording = on
        if (on) hold() else unhold()
    }

    /** [onLevel] - עוצמת הקול בזמן אמת (סקאלת onRmsChanged), מ-thread ההקלטה. */
    fun startRecording(onLevel: ((Float) -> Unit)? = null) {
        holdForRecording(true)
        recorder.setLevelListener(onLevel?.let { cb -> Recorder.LevelListener { cb(it) } })
        recorder.setFilePath(wavFile.absolutePath)
        recorder.start()
    }

    /** עוצר את ההקלטה בלי לתמלל (ביטול). */
    fun cancelRecording() {
        try {
            recorder.stop()
            wavFile.delete()
        } finally {
            holdForRecording(false)
        }
    }

    /** עוצר את ההקלטה ומתמלל. חוסם - יש לקרוא מ-thread ברקע. מחזיר טקסט ריק אם נכשל.
     * [language] הוא קוד ISO 639-1 דו-אותי (כמו "he"/"en"/"es") - המודל
     * (ggml-small, בלי סיומת ".en") רב-לשוני, לא רק עברית (ר' AssistantRecognitionService
     * שמעביר כאן את שפת המקלדת הנוכחית כשמקלדת T9 מבקשת תמלול). */
    fun stopRecordingAndTranscribe(language: String = "he"): String {
        try {
            recorder.stop()
            val raw = WaveUtil.getSamples(wavFile.absolutePath)
            // ההקלטה (קול המשתמש, כל מה שהוכתב - גם מהמקלדת) לא נשארת על הדיסק אחרי התמלול.
            wavFile.delete()
            val samples = trimSilence(raw)
            if (samples.isEmpty()) return ""
            // ההקלטה מתחילה עוד לפני שהמודל סיים להיטען (או אחרי שהוא שוחרר בזמן
            // בטלה) - כאן מחכים לטעינה, במקום להחזיר טקסט ריק. המודל נלקח בתוך
            // ה-lock, כדי ששחרור בטלה לא ישחרר אותו בין הלקיחה לתמלול.
            // העוזר והשירות (AssistantRecognitionService) רצים באותו תהליך וחולקים
            // את אותו context, ש-whisper_full לא בטוח להריץ עליו במקביל.
            val text = synchronized(lock) {
                val whisper = sharedWhisper ?: runCatching { preload(context); sharedWhisper }.getOrNull() ?: return ""
                whisper.transcribe(samples, language)
            }
            return RepetitionFilter.collapse(text)
        } finally {
            touch()
            holdForRecording(false)
        }
    }

    /**
     * חותך שקט מתחילת ההקלטה ומסופה: עלות ה-encoder תלויה באורך האודיו
     * (audio_ctx), ובדרך כלל יש שנייה-שתיים של שקט עד שמתחילים לדבר ואחרי
     * שמסיימים. הקלטה שכולה שקט מחזירה מערך ריק - בלי לבזבז זמן (ובלי
     * ש-Whisper "ימציא" טקסט על שקט).
     */
    private fun trimSilence(samples: FloatArray): FloatArray = Companion.trimSilence(samples)

    companion object {
    internal fun trimSilence(samples: FloatArray): FloatArray {
        if (samples.isEmpty()) return samples
        val window = SAMPLE_RATE / 50 // 20ms
        val count = samples.size / window
        if (count == 0) return samples
        val rms = FloatArray(count) { w ->
            var sum = 0f
            for (i in w * window until (w + 1) * window) sum += samples[i] * samples[i]
            kotlin.math.sqrt(sum / window)
        }
        val peak = rms.maxOrNull() ?: 0f
        if (peak < MIN_SPEECH_RMS) return FloatArray(0)
        val threshold = maxOf(MIN_SPEECH_RMS, peak * 0.08f)
        val first = rms.indexOfFirst { it >= threshold }
        val last = rms.indexOfLast { it >= threshold }
        val pad = SAMPLE_RATE * 3 / 10 // 300ms שוליים, כדי לא לקטוע הברה
        val start = (first * window - pad).coerceAtLeast(0)
        val end = ((last + 1) * window + pad).coerceAtMost(samples.size)
        val trimmed = samples.copyOfRange(start, end)
        // נרמול עוצמה: דיבור שקט (טלפון רחוק מהפה) מגיע לשיא של 0.05-0.1, ו-Whisper
        // מזהה אותו הרבה פחות טוב. מגבירים עד שיא של 0.9, לא יותר מפי 10.
        var maxAbs = 0f
        for (v in trimmed) { val a = kotlin.math.abs(v); if (a > maxAbs) maxAbs = a }
        if (maxAbs in 1e-4f..0.5f) {
            val gain = (0.9f / maxAbs).coerceAtMost(10f)
            for (i in trimmed.indices) trimmed[i] = trimmed[i] * gain
        }
        // Whisper מחזיר תוצאה ריקה על פחות משנייה של אודיו - משלימים באפסים.
        val minLen = SAMPLE_RATE * 11 / 10
        return if (trimmed.size >= minLen) trimmed else trimmed.copyOf(minLen)
    }

        /**
         * Whisper small (רב-לשוני, מכומת 8 ביט, 264MB). tiny, שהיה כאן קודם,
         * חלש מדי בעברית. small-q8_0 ולא q5_1 הקטן יותר: עם dotprod, ‏q8_0 מהיר
         * פי 4 על המכשיר (הפענוח של q5_1 כבד).
         */
        private const val MODEL_FILE = "ggml-small-q8_0.bin"

        private const val SAMPLE_RATE = 16000
        // מתחת לזה ההקלטה כולה נחשבת שקט (רעש רקע של המיקרופון).
        private const val MIN_SPEECH_RMS = 0.006f

        // מודל אחד לכל התהליך - העוזר והשירות טוענים אותו שניהם, ושני עותקים
        // של המודל בזיכרון הם כחצי ג'יגה על מכשיר עם 4GB.
        private val lock = Any()
        @Volatile private var sharedWhisper: WhisperCpp? = null

        val isLoaded: Boolean get() = sharedWhisper != null

        /**
         * מתמלל דגימות שכבר הוקלטו (16kHz, -1..1) - בשביל זיהוי מילת ההפעלה
         * (WakeWordListener), שמקליט בעצמו. חוסם, מ-thread ברקע.
         */
        fun transcribeSamples(context: Context, raw: FloatArray, prompt: String? = null, fast: Boolean = false, maxTokens: Int = 0): String {
            val samples = trimSilence(raw)
            if (samples.isEmpty()) return ""
            try {
                val text = synchronized(lock) {
                    val whisper = sharedWhisper ?: runCatching { preload(context); sharedWhisper }.getOrNull() ?: return ""
                    whisper.transcribe(samples, "he", prompt, fast, maxTokens)
                }
                return RepetitionFilter.collapse(text)
            } finally {
                touch()
            }
        }

        // ---- שחרור המודל בזמן בטלה ----
        // המודל (264MB) נשאר בזיכרון של התהליך. קודם הוא נטען בכל פעם שהמקלדת נפתחה
        // בשדה טקסט ונשאר שם לתמיד - לחץ זיכרון קבוע על מכשיר של 4GB. עכשיו הוא
        // משתחרר אחרי [IDLE_RELEASE_MS] בלי שימוש, כשאף אחד לא "מחזיק" אותו:
        // חלון העוזר הפתוח (מילת ההפעלה מתמללת כל הזמן) או הקלטה שבאמצע.
        // השימוש הבא טוען אותו מחדש (preload), כמו בפעם הראשונה.

        private const val IDLE_RELEASE_MS = 60_000L
        private val holdLock = Any()
        private var holds = 0
        @Volatile private var lastUsedAt = 0L
        private val idleHandler by lazy { android.os.Handler(android.os.Looper.getMainLooper()) }
        private val idleCheck = Runnable { Thread { releaseIfIdle() }.start() }

        /** מסמן שימוש במודל ומתזמן בדיקת בטלה. */
        private fun touch() {
            lastUsedAt = android.os.SystemClock.elapsedRealtime()
            scheduleIdleCheck(IDLE_RELEASE_MS)
        }

        private fun scheduleIdleCheck(delayMs: Long) {
            idleHandler.removeCallbacks(idleCheck)
            idleHandler.postDelayed(idleCheck, delayMs.coerceAtLeast(1_000L))
        }

        /** כל עוד יש החזקה פתוחה המודל לא משתחרר (חלון העוזר בחזית, הקלטה). */
        fun hold() {
            synchronized(holdLock) { holds++ }
            touch()
        }

        fun unhold() {
            synchronized(holdLock) { if (holds > 0) holds-- }
            touch()
        }

        /** רץ ב-thread רקע: ה-lock עשוי להיות תפוס כמה שניות בתמלול שרץ עכשיו. */
        private fun releaseIfIdle() {
            synchronized(lock) {
                val whisper = sharedWhisper ?: return
                val held = synchronized(holdLock) { holds }
                val idleFor = android.os.SystemClock.elapsedRealtime() - lastUsedAt
                when (ModelIdle.decide(loaded = true, holds = held, idleForMs = idleFor, limitMs = IDLE_RELEASE_MS)) {
                    ModelIdle.Decision.RELEASE -> {
                        sharedWhisper = null
                        whisper.release()
                    }
                    ModelIdle.Decision.WAIT -> scheduleIdleCheck(IDLE_RELEASE_MS - idleFor)
                    // מוחזק: unhold יתזמן בדיקה חדשה
                    ModelIdle.Decision.KEEP -> Unit
                }
            }
        }

        /**
         * מתחיל לטעון את המודל ברקע ולא מחכה. נקרא ב-onCreate של העוזר, לפני
         * שהמסך בכלל מצויר - כך שהטעינה (קריאת 264MB) רצה במקביל לפתיחת
         * החלון ולהקלטה הראשונה, ולא אחריהן.
         */
        fun preloadAsync(context: Context, onDone: ((Boolean) -> Unit)? = null) {
            val app = context.applicationContext
            if (sharedWhisper != null) { onDone?.invoke(true); return }
            Thread {
                val ok = runCatching { preload(app) }.isSuccess
                onDone?.invoke(ok)
            }.apply { priority = Thread.MAX_PRIORITY }.start()
        }

        /** כמו loadModel, בלי ליצור Recorder (ר' AsrWarmupReceiver). */
        fun preload(context: Context) {
            touch()
            synchronized(lock) {
                if (sharedWhisper != null) return
                // מודל tiny ישן (מילת ההפעלה ניסתה אותו - חלש מדי בעברית) - לא ב-assets
                // יותר, אבל עותק שלו אולי נשאר באחסון הפנימי.
                File(context.filesDir, "ggml-tiny-q8_0.bin").delete()
                val modelFile = copyAssetIfNeeded(context, MODEL_FILE)
                val whisper = WhisperCpp()
                check(whisper.init(modelFile.absolutePath)) { "whisper_init_from_file_with_params failed" }
                sharedWhisper = whisper
            }
            // הספירה של זמן הבטלה מתחילה מסוף הטעינה (264MB, כמה שניות)
            touch()
        }

        private fun copyAssetIfNeeded(context: Context, name: String): File {
            val outFile = File(context.filesDir, name)
            if (!outFile.exists() || outFile.length() == 0L) {
                // העתקה לקובץ זמני ואז rename: אם התהליך נהרג באמצע ההעתקה (264MB),
                // לא נשאר קובץ חלקי שנראה תקין בהפעלה הבאה.
                val tmp = File(context.filesDir, "$name.tmp")
                context.assets.open(name).use { input ->
                    FileOutputStream(tmp).use { output ->
                        input.copyTo(output, 256 * 1024)
                        // על הדיסק לפני שינוי השם: כיבוי מיד אחרי ההעתקה השאיר מודל פגום לתמיד
                        output.fd.sync()
                    }
                }
                check(tmp.renameTo(outFile)) { "rename $tmp failed" }
            }
            return outFile
        }
    }
}
