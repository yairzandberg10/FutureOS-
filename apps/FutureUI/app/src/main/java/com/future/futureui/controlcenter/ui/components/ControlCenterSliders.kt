package com.future.futureui.controlcenter.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.*
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.future.sharednav.theme.FutureTypography

/**
 * פס בהירות/עוצמה של מרכז הבקרה: גלולת זכוכית מלאה, באותו סגנון כמו שאר
 * הפקדים (SystemGlass, פינות 28dp, גובה 55dp כמו הגלולות). המילוי יושב בתוך
 * הזכוכית ונחתך בצורה שלה, כך שהקצה שלו ישר ולא "בועה" מעוגלת נפרדת.
 *
 * - צעד של 5% (היה 10%), והמילוי זז בתנועה רכה במקום לקפוץ.
 * - שמאל מגביר, ימין מחליש - המילוי גדל מימין (RTL), כמו Slider במערכת העיצוב.
 * - אייקון ושם במקום אחוז. הדיו מתחלף בדיוק בגבול המילוי: כהה על המילוי,
 *   צבע הטקסט של השכבה על הזכוכית.
 */
@Composable
fun SliderBar(
    icon: ImageVector,
    label: String,
    value: Float,
    onValueChange: (Float) -> Unit,
    labelColor: Color = Color.Black,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val shape = SystemGlass.shape
    val fill = rememberSystemAccent()
    val inkOnFill = if (fill.luminance() > 0.5f) Color(0xFF1C1C1E) else Color.White

    val shown by animateFloatAsState(
        targetValue = value.coerceIn(0f, 1f),
        // בלי קפיצה: קפיץ ללא ריבאונד, כך שלחיצות מהירות מתחברות לתנועה אחת רציפה.
        animationSpec = androidx.compose.animation.core.spring(
            dampingRatio = androidx.compose.animation.core.Spring.DampingRatioNoBouncy,
            stiffness = androidx.compose.animation.core.Spring.StiffnessMediumLow,
        ),
        label = "sliderFill",
    )
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(55.dp)
            .focusEffect(isFocused, shape)
            .clip(shape)
            .background(SystemGlass.panel)
            .border(SystemGlass.hairlineWidth, SystemGlass.hairline, shape)
            .onKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown) {
                    when (event.key) {
                        Key.DirectionLeft -> {
                            onValueChange(step(value, 1))
                            true
                        }
                        Key.DirectionRight -> {
                            onValueChange(step(value, -1))
                            true
                        }
                        else -> false
                    }
                } else false
            }
            .focusable(interactionSource = interactionSource),
        contentAlignment = Alignment.CenterStart
    ) {
        // המילוי - מתחיל בצד ההתחלה (ימין ב-RTL), נחתך ע"י הגלולה.
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .fillMaxWidth(shown)
                .background(fill.copy(alpha = 0.92f))
        )

        // אותה שורה פעמיים: פעם בדיו של הזכוכית מחוץ למילוי, פעם בדיו של המילוי
        // בתוכו. כך האייקון והשם קריאים בכל ערך, גם כשהמילוי עובר באמצע אות.
        SliderLabelRow(icon, label, labelColor, Modifier.drawWithContent {
            val edge = size.width * shown
            if (rtl) clipRect(right = size.width - edge) { this@drawWithContent.drawContent() }
            else clipRect(left = edge) { this@drawWithContent.drawContent() }
        })
        SliderLabelRow(icon, label, inkOnFill, Modifier.drawWithContent {
            val edge = size.width * shown
            if (rtl) clipRect(left = size.width - edge) { this@drawWithContent.drawContent() }
            else clipRect(right = edge) { this@drawWithContent.drawContent() }
        })
    }
}

@Composable
private fun SliderLabelRow(icon: ImageVector, label: String, ink: Color, modifier: Modifier) {
    Row(
        modifier = modifier.fillMaxSize().padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = ink,
            modifier = Modifier.size(22.dp)
        )
        Spacer(Modifier.width(10.dp))
        Text(
            text = label,
            color = ink,
            fontSize = FutureTypography.label,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
        )
    }
}

/** צעד של 5%, מיושר לרשת של 5% כדי שערך שהגיע מבחוץ (למשל 0.37) לא יישאר "עקום". */
private fun step(value: Float, dir: Int): Float {
    val ticks = kotlin.math.round(value.coerceIn(0f, 1f) * 20f).toInt()
    return ((ticks + dir).coerceIn(0, 20) / 20f)
}
