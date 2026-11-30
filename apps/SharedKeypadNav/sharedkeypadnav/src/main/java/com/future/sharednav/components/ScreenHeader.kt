package com.future.sharednav.components

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import com.future.sharednav.theme.FutureDimens
import com.future.sharednav.theme.FutureTheme
import com.future.sharednav.theme.FutureTypography
import com.future.sharednav.theme.rememberFutureType

/**
 * השורה העליונה של מסך. בלי תוכן בצד השני היא [ScreenTopBar] עצמו; עם תוכן
 * חופשי (כפתורים) היא אותה שורה בדיוק - ריפוד 16/12dp וכותרת screenTitle, כך
 * שהכותרת לא "קופצת" בגודל בין מסכים. היה מועתק זהה בשעון ובכלים.
 */
@Composable
fun ScreenHeader(title: String, theme: FutureTheme, onBack: (() -> Unit)? = null, trailing: (@Composable () -> Unit)? = null) {
    if (trailing == null) {
        ScreenTopBar(title = title, textColor = theme.textColor, accentColor = theme.accentColor, onBack = onBack)
        return
    }
    val type = rememberFutureType()
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = FutureDimens.spacingLg, vertical = FutureDimens.spacingMd),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // אין כפתור חזור על המסך - מקש BACK הפיזי עושה את זה
        if (onBack != null) androidx.activity.compose.BackHandler(onBack = onBack)
        Text(
            title,
            color = theme.textColor,
            fontSize = type.screenTitle,
            fontWeight = FutureTypography.weightBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = true),
        )
        trailing.invoke()
    }
}
