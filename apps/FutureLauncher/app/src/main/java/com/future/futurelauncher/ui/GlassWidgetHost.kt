package com.future.futurelauncher.ui

import android.app.UiModeManager
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetProviderInfo
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.view.View
import android.view.ViewGroup
import android.widget.RemoteViews
import androidx.core.content.ContextCompat

/**
 * מארח ווידג'טים שמלביש כל ווידג'ט - גם של אפליקציות שאינן FutureOS (שעון,
 * Keep ואנשי הקשר של Google) - בזכוכית של הדיזיין סיסטם (future_widget_background).
 *
 * בלי זה ווידג'ט של צד שלישי מצייר את הרקע שלו בעצמו לפי מצב המערכת: לבן במצב
 * בהיר ושחור במצב כהה, ליד ווידג'טי הזכוכית של FutureOS.
 */
class GlassWidgetHost(context: Context, hostId: Int) : AppWidgetHost(context, hostId) {
    override fun onCreateView(context: Context, appWidgetId: Int, appWidget: AppWidgetProviderInfo?): AppWidgetHostView =
        GlassWidgetHostView(context)

    companion object {
        /**
         * הזכוכית כהה, אז הטקסט שעליה חייב להיות בהיר: הלאנצ'ר רץ תמיד במצב לילה
         * (רק לעצמו - API 31), והווידג'טים שהוא מארח נפרסים בתצורה הזו ובוחרים
         * את הצבעים הכהים שלהם. העיצוב של הלאנצ'ר עצמו לא תלוי במצב המערכת
         * (FutureTheme מגיע מההגדרות), כך ששום דבר אחר במסך לא משתנה.
         */
        fun forceNightForWidgets(context: Context) {
            if (Build.VERSION.SDK_INT < 31) return
            val night = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
            if (night == Configuration.UI_MODE_NIGHT_YES) return
            runCatching {
                context.getSystemService(UiModeManager::class.java)?.setApplicationNightMode(UiModeManager.MODE_NIGHT_YES)
            }
        }
    }
}

private class GlassWidgetHostView(context: Context) : AppWidgetHostView(context) {
    override fun updateAppWidget(remoteViews: RemoteViews?) {
        super.updateAppWidget(remoteViews)
        applyGlass()
    }

    /**
     * הרקע של ווידג'ט נמצא לפי ההנחיה של אנדרואיד 12 ב-android:id/background, ואם
     * אין כזה - בשורש הפריסה. הוא מוחלף בזכוכית; ווידג'ט בלי רקע בכלל (שעון
     * שקוף) נשאר שקוף. ה-RemoteViews נפרס מחדש בכל עדכון, ולכן זה רץ בכל עדכון.
     */
    private fun applyGlass() {
        val root = getChildAt(0) ?: return
        val target = root.findViewById<View>(android.R.id.background) ?: root
        if (target.background == null) return
        target.background = ContextCompat.getDrawable(context, com.future.sharednav.R.drawable.future_widget_background)
        target.backgroundTintList = null
        target.clipToOutline = true
        if (target !== root && root.background != null) root.background = null
        if (root is ViewGroup) root.clipToPadding = true
    }
}
