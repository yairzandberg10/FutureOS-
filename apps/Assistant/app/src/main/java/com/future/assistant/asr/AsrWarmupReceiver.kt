package com.future.assistant.asr

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log

/**
 * המקלדת שולחת את זה כשמתחילים להחזיק את 0 (תמלול): טוען את מודל Whisper
 * לזיכרון התהליך כבר עכשיו, כך שהוא נטען במקביל להחזקה ולהקלטה ולא מאפס
 * בסופה (264MB, כמה שניות). אם המודל כבר טעון - preload חוזר מיד. המודל
 * משתחרר שוב אחרי דקה בלי שימוש (ר' LocalSpeechEngine).
 */
class AsrWarmupReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        // הערוץ מיוצא - מתעלמים מכל פעולה חוץ מחימום המודל (בלי טעינה של 264MB סתם).
        if (intent.action != ACTION_WARM_UP) return
        val pending = goAsync()
        val app = context.applicationContext
        Thread {
            try {
                LocalSpeechEngine.preload(app)
            } catch (e: Exception) {
                Log.w("AsrWarmup", "warm-up failed", e)
            } finally {
                pending.finish()
            }
        }.start()
    }

    companion object {
        const val ACTION_WARM_UP = "com.future.assistant.action.WARM_UP_ASR"
    }
}
