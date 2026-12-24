package com.future.transfer.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.future.transfer.R

/** The FutureOS tokens (SharedKeypadNav theme/), for a touch phone: black, one surface step, red for the one action. */
object Ink {
    val Background = Color.Black
    val Surface = Color(0xFF1C1C1E)
    val Text = Color.White
    val Muted = Color.White.copy(alpha = 0.6f)
    val Line = Color.White.copy(alpha = 0.12f)
    val Red = Color(0xFFFF3434)
    val Green = Color(0xFF32D74B)
}

val Heebo = FontFamily(
    Font(R.font.heebo_regular, FontWeight.Normal),
    Font(R.font.heebo_medium, FontWeight.Medium),
    Font(R.font.heebo_bold, FontWeight.Bold),
)

object Type {
    val Title = TextStyle(fontFamily = Heebo, fontWeight = FontWeight.Bold, fontSize = 34.sp, lineHeight = 40.sp, color = Ink.Text)
    val Body = TextStyle(fontFamily = Heebo, fontSize = 17.sp, lineHeight = 25.sp, color = Ink.Muted)
    val Row = TextStyle(fontFamily = Heebo, fontWeight = FontWeight.Medium, fontSize = 18.sp, color = Ink.Text)
    val Small = TextStyle(fontFamily = Heebo, fontSize = 14.sp, lineHeight = 20.sp, color = Ink.Muted)
    val Button = TextStyle(fontFamily = Heebo, fontWeight = FontWeight.Bold, fontSize = 18.sp)
}

@Composable
fun TransferTheme(content: @Composable () -> Unit) = MaterialTheme(
    colorScheme = darkColorScheme(primary = Ink.Red, background = Ink.Background, surface = Ink.Surface, onSurface = Ink.Text),
    content = content,
)

/** Title at the top, content that scrolls, and the actions always in reach at the bottom. */
@Composable
fun Page(title: String?, actions: @Composable ColumnScope.() -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Box(Modifier.fillMaxSize().background(Ink.Background)) {
        Column(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 24.dp)) {
            Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())) {
                if (title != null) Text(title, style = Type.Title, modifier = Modifier.padding(top = 40.dp, bottom = 12.dp))
                content()
            }
            Column(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 16.dp)) { actions() }
        }
    }
}

@Composable
fun PrimaryButton(text: String, enabled: Boolean = true, onClick: () -> Unit) = Pill(text, Ink.Red, Color.White, enabled, onClick)

@Composable
fun QuietButton(text: String, onClick: () -> Unit) = Pill(text, Color.Transparent, Ink.Text, true, onClick)

@Composable
private fun Pill(text: String, fill: Color, ink: Color, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.fillMaxWidth().padding(top = 8.dp).clip(RoundedCornerShape(50)).background(if (enabled) fill else fill.copy(alpha = 0.35f))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick).heightIn(min = 56.dp).padding(horizontal = 24.dp, vertical = 14.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, style = Type.Button.copy(color = if (enabled) ink else ink.copy(alpha = 0.6f)), textAlign = TextAlign.Center) }
}
