package com.future.clock

import android.content.Context
import com.future.clock.logic.AlarmLogic
import com.future.sharednav.widget.FutureContentWidget
import com.future.sharednav.widget.WidgetContent
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** הטיימר: הזמן שנשאר (רץ או מושהה), ושעת הסיום כשהוא רץ. */
class TimerWidgetProvider : FutureContentWidget() {
    override fun content(context: Context): WidgetContent {
        AlarmLogic.runningTimer(context)?.let { (end, _) ->
            val endClock = SimpleDateFormat("HH:mm", Locale.US).format(Date(end))
            return WidgetContent(
                value = formatLeft(end - System.currentTimeMillis()),
                subtitle = "מסתיים ב-$endClock",
                title = "טיימר",
            )
        }
        AlarmLogic.pausedTimer(context)?.let { (left, _) ->
            return WidgetContent(value = formatLeft(left), subtitle = "מושהה", title = "טיימר")
        }
        return WidgetContent(value = "אין טיימר", subtitle = "פתח כדי להפעיל", title = "טיימר")
    }

    private fun formatLeft(millis: Long): String = com.future.clock.logic.ClockFormat.widgetTimeLeft(millis)
}
