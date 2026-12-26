package com.future.messages.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.future.messages.R

/** הצבעים והגופן של FutureOS, בגדלים של טלפון מגע: שחור, מדרגת משטח אחת, ואדום לפעולה הראשית. */
object Ink {
    val Background = Color.Black
    val Surface = Color(0xFF1C1C1E)
    val Raised = Color(0xFF2C2C2E)
    val Text = Color.White
    val Muted = Color.White.copy(alpha = 0.64f)
    val Line = Color.White.copy(alpha = 0.12f)
    val Red = Color(0xFFFF3434)
    /** בועה שלי בצ'אט: האדום של המותג, כהה מספיק לטקסט לבן. */
    val Mine = Color(0xFFB3161B)
}

val Heebo = FontFamily(
    Font(R.font.heebo_regular, FontWeight.Normal),
    Font(R.font.heebo_medium, FontWeight.Medium),
    Font(R.font.heebo_bold, FontWeight.Bold),
)

object Type {
    val Title = TextStyle(fontFamily = Heebo, fontWeight = FontWeight.Bold, fontSize = 30.sp, lineHeight = 36.sp, color = Ink.Text)
    val Bar = TextStyle(fontFamily = Heebo, fontWeight = FontWeight.Bold, fontSize = 20.sp, lineHeight = 24.sp, color = Ink.Text)
    val Row = TextStyle(fontFamily = Heebo, fontWeight = FontWeight.Medium, fontSize = 17.sp, lineHeight = 23.sp, color = Ink.Text)
    val Body = TextStyle(fontFamily = Heebo, fontSize = 16.sp, lineHeight = 23.sp, color = Ink.Text)
    val Small = TextStyle(fontFamily = Heebo, fontSize = 14.sp, lineHeight = 20.sp, color = Ink.Muted)
    val Tiny = TextStyle(fontFamily = Heebo, fontSize = 12.sp, lineHeight = 16.sp, color = Ink.Muted)
    val Button = TextStyle(fontFamily = Heebo, fontWeight = FontWeight.Bold, fontSize = 17.sp, lineHeight = 22.sp)
}

@Composable
fun MessagesTheme(content: @Composable () -> Unit) = MaterialTheme(
    colorScheme = darkColorScheme(
        primary = Ink.Red, background = Ink.Background, surface = Ink.Surface, onSurface = Ink.Text, surfaceContainerHigh = Ink.Surface,
    ),
) { CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl, content = content) }

/** מספר טלפון בתוך עברית: ה-+ נשאר משמאל. */
fun ltr(text: String): String = if (text.all { it.isDigit() || it in "+-() *#" }) "\u2066$text\u2069" else text

@Composable
fun IconAction(icon: ImageVector, label: String, tint: Color = Ink.Text, background: Color = Color.Transparent, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        Modifier.size(48.dp).clip(CircleShape).background(if (enabled) background else background.copy(alpha = background.alpha * 0.4f))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick).semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) { Icon(icon, null, tint = if (enabled) tint else tint.copy(alpha = 0.5f), modifier = Modifier.size(24.dp)) }
}

@Composable
fun TopBar(title: String, subtitle: String? = null, onBack: (() -> Unit)? = null, actions: @Composable RowScope.() -> Unit = {}) {
    Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        if (onBack != null) IconAction(Icons.AutoMirrored.Rounded.ArrowBack, "חזרה", onClick = onBack)
        Column(Modifier.weight(1f).padding(horizontal = if (onBack == null) 16.dp else 4.dp)) {
            Text(ltr(title), style = Type.Bar, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle != null) Text(subtitle, style = Type.Tiny, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        actions()
    }
}

@Composable
fun BigButton(text: String, enabled: Boolean = true, quiet: Boolean = false, onClick: () -> Unit) {
    val fill = if (quiet) Ink.Raised else Ink.Mine
    Box(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(50)).background(if (enabled) fill else fill.copy(alpha = 0.4f))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick).heightIn(min = 54.dp).padding(horizontal = 24.dp, vertical = 14.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, style = Type.Button.copy(color = if (enabled) Color.White else Color.White.copy(alpha = 0.6f)), textAlign = TextAlign.Center) }
}

@Composable
fun Field(
    value: String, onChange: (String) -> Unit, hint: String, modifier: Modifier = Modifier, lines: Int = 1,
    keyboard: KeyboardOptions = KeyboardOptions.Default, actions: KeyboardActions = KeyboardActions.Default, number: Boolean = false,
) {
    BasicTextField(
        value, onChange, modifier.semantics { contentDescription = hint },
        // מספר (וגם אנגלית) נכתב משמאל לימין, אבל יושב בצד ימין כמו שאר השורה
        textStyle = Type.Body.copy(
            textDirection = if (number) TextDirection.Ltr else TextDirection.Content, textAlign = TextAlign.Right,
        ),
        cursorBrush = SolidColor(Ink.Red), keyboardOptions = keyboard, keyboardActions = actions, maxLines = lines, singleLine = lines == 1,
    ) { inner ->
        Box(
            Modifier.clip(RoundedCornerShape(24.dp)).background(Ink.Surface).heightIn(min = 48.dp).padding(horizontal = 18.dp, vertical = 12.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            if (value.isEmpty()) Text(hint, style = Type.Body.copy(color = Ink.Muted), maxLines = 1)
            Box(Modifier.fillMaxWidth(), propagateMinConstraints = true) { inner() }
        }
    }
}

@Composable
fun Avatar(name: String) {
    val letter = name.firstOrNull { it.isLetter() }
    Box(Modifier.size(48.dp).clip(CircleShape).background(Ink.Raised), contentAlignment = Alignment.Center) {
        if (letter != null) Text(letter.uppercase(), style = Type.Bar)
        else Icon(Icons.Rounded.Person, null, tint = Ink.Muted, modifier = Modifier.size(26.dp))
    }
}

@Composable
fun Ask(title: String, text: String, yes: String, no: String = "ביטול", onNo: () -> Unit, onYes: () -> Unit) {
    AlertDialog(
        onDismissRequest = onNo, containerColor = Ink.Surface,
        title = { Text(title, style = Type.Bar) }, text = { Text(text, style = Type.Body.copy(color = Ink.Muted)) },
        confirmButton = { TextButton(onClick = onYes) { Text(yes, style = Type.Button.copy(color = Ink.Red)) } },
        dismissButton = { TextButton(onClick = onNo) { Text(no, style = Type.Button.copy(color = Ink.Text)) } },
    )
}
