package com.future.assistant.asr

import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionService
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log

/**
 * חושף את מנוע התמלול המקומי (Whisper.cpp, ר' LocalSpeechEngine) כשירות
 * זיהוי-דיבור אמיתי של אנדרואיד (RecognitionService) - נקודת ההרחבה
 * הרשמית שהמערכת מספקת בדיוק למקרה הזה: אפליקציה אחרת (כאן: המקלדת T9,
 * ר' KeyboardService.startVoiceTranscription) יכולה לבקש תמלול ממנה
 * דרך ה-API הרגיל של SpeechRecognizer, פשוט על ידי מיקוד ComponentName
 * ספציפי במקום ברירת המחדל של המערכת - בלי צורך ב-IPC מותאם-אישית.
 *
 * שימושי כי שירות זיהוי הדיבור של המערכת (למשל של גוגל) עשוי להיות חסום/לא
 * זמין במכשיר הזה (ר' ההערה המקבילה ב-LocalSpeechEngine), בעוד שהמנוע
 * המקומי הזה תמיד עובד כי הוא לא תלוי ברשת/שירות חיצוני.
 */
class AssistantRecognitionService : RecognitionService() {

    private lateinit var speechEngine: LocalSpeechEngine
    @Volatile private var modelReady = false
    /** נפתח כשהטעינה נגמרה - בהצלחה או בכישלון, כך שכישלון לא מחכה דקה שלמה. */
    private val modelLoaded = java.util.concurrent.CountDownLatch(1)
    private val workerThread = java.util.concurrent.Executors.newSingleThreadExecutor()
    // נכתב מ-workerThread ונקרא מה-callback של ההקלטה - חייב להיות volatile
    @Volatile private var isRecording = false

    // נשמר מ-onStartListening כדי ש-onStopListening (שמקבל רק Callback, בלי ה-Intent
    // המקורי) עדיין ידע לאיזו שפה לתמלל.
    @Volatile private var currentLanguage: String = "he"

    override fun onCreate() {
        super.onCreate()
        speechEngine = LocalSpeechEngine(this)
        // טעינת המודל לוקחת זמן (העתקה מ-assets בפעם הראשונה) - עושים את זה
        // מראש ברקע כדי שהיא כבר תהיה מוכנה עד שבקשת תמלול ראשונה תגיע.
        // thread נפרד ולא workerThread: אחרת ההקלטה של הבקשה הראשונה הייתה
        // מחכה בתור עד סוף הטעינה (שניות), והמילים הראשונות היו הולכות לאיבוד.
        Thread {
            try {
                speechEngine.loadModel()
                modelReady = true
            } catch (e: Exception) {
                Log.e(TAG, "Failed to load Whisper model", e)
            } finally {
                modelLoaded.countDown()
            }
        }.start()
    }

    override fun onStartListening(recognizerIntent: Intent?, listener: Callback) {
        // קוד השפה (ISO 639-1 דו-אותי, כמו "he"/"en"/"es") שהלקוח (המקלדת) ביקש -
        // ר' KeyboardService.localeFor, ששולח שם locale מלא (he-IL) ש-Keyboard
        // עצמו חותך לקידומת לפני השליחה (ר' startVoiceTranscription).
        // מגיע מכל אפליקציה שמתחברת לשירות ועובר לקוד native של Whisper - רק קוד שפה תקין.
        currentLanguage = recognizerIntent?.getStringExtra(RecognizerIntent.EXTRA_LANGUAGE)?.substringBefore('-')
            ?.lowercase()?.takeIf { it.matches(Regex("[a-z]{2,3}")) } ?: "he"
        // המודל אולי שוחרר בזמן בטלה (ר' LocalSpeechEngine) - נטען שוב במקביל להקלטה,
        // כך שהתמלול בסופה לא מתחיל מטעינה. כשהוא כבר טעון זה חוזר מיד.
        LocalSpeechEngine.preloadAsync(this)
        try {
            listener.readyForSpeech(Bundle())
        } catch (e: Exception) {
            Log.w(TAG, "readyForSpeech callback failed", e)
        }
        workerThread.execute {
            try {
                // מקליטים מיד, גם אם המודל עוד נטען: הטעינה רצה במקביל לדיבור,
                // ומחכים לה רק ב-onStopListening, לפני התמלול עצמו.
                // עוצמת הקול האמיתית -> onRmsChanged אצל הלקוח (גלי הקול במקלדת).
                speechEngine.startRecording { rms ->
                    if (isRecording) try { listener.rmsChanged(rms) } catch (e: Exception) { /* הלקוח נסגר */ }
                }
                isRecording = true
                listener.beginningOfSpeech()
            } catch (e: Exception) {
                Log.e(TAG, "Failed to start recording", e)
                safeError(listener, SpeechRecognizer.ERROR_AUDIO)
            }
        }
    }

    override fun onStopListening(listener: Callback) {
        workerThread.execute {
            if (!isRecording) {
                safeError(listener, SpeechRecognizer.ERROR_CLIENT)
                return@execute
            }
            isRecording = false
            try {
                listener.endOfSpeech()
                // אם טעינת המודל נכשלה - לא מחכים לנצח (המקלדת הייתה נתקעת על "מתמלל…").
                modelLoaded.await(MODEL_WAIT_MS, java.util.concurrent.TimeUnit.MILLISECONDS)
                if (!modelReady) {
                    speechEngine.cancelRecording()
                    safeError(listener, SpeechRecognizer.ERROR_SERVER)
                    return@execute
                }
                val language = currentLanguage
                val text = speechEngine.stopRecordingAndTranscribe(language)
                if (text.isBlank()) {
                    safeError(listener, SpeechRecognizer.ERROR_NO_MATCH)
                    return@execute
                }
                val bundle = Bundle().apply {
                    putStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION, arrayListOf(text))
                }
                listener.results(bundle)
            } catch (e: Exception) {
                // תקלה בתמלול היא תקלת שרת מקומי, לא "המזהה עסוק" (שגוי למשתמש/לקלינט)
                Log.e(TAG, "Failed to transcribe", e)
                safeError(listener, SpeechRecognizer.ERROR_SERVER)
            }
        }
    }

    override fun onCancel(listener: Callback) {
        workerThread.execute {
            if (isRecording) {
                isRecording = false
                // רק עוצרים את ההקלטה - בלי להריץ תמלול שלם שהתוצאה שלו נזרקת.
                try { speechEngine.cancelRecording() } catch (e: Exception) { /* מבטלים */ }
            }
        }
    }

    private fun safeError(listener: Callback, code: Int) {
        try { listener.error(code) } catch (e: Exception) { Log.w(TAG, "error callback failed", e) }
    }

    override fun onDestroy() {
        super.onDestroy()
        // הלקוח ניתק באמצע הקלטה (המקלדת נסגרה): סוגרים את המיקרופון ואז את ה-thread. shutdownNow
        // היה זורק מהתור את הביטול שחיכה בו, והמיקרופון והמודל (264MB) נשארו תפוסים.
        workerThread.execute {
            if (isRecording) {
                isRecording = false
                runCatching { speechEngine.cancelRecording() }
            }
        }
        workerThread.shutdown()
    }

    companion object {
        private const val TAG = "AssistantRecognition"
        private const val MODEL_WAIT_MS = 60_000L
    }
}
