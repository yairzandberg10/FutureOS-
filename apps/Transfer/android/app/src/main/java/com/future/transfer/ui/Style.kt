package com.future.transfer.ui

import android.provider.Settings
import androidx.annotation.DrawableRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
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
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.future.transfer.R

/** The studio of the new phone's first setup, on a touch phone: a bright room, black words, and red only for light and progress. */
object Ink {
    val Room = Color(0xFFE4E5E8)
    val Text = Color(0xFF121214)
    val Muted = Color(0xFF121214).copy(alpha = 0.6f)
    val Tile = Color.White.copy(alpha = 0.72f)
    val Red = Color(0xFFFF3434)
    /** Red for words: the brand red alone is too pale to read on the bright room. */
    val RedText = Color(0xFFC81E1E)
}

val Heebo = FontFamily(
    Font(R.font.heebo_regular, FontWeight.Normal),
    Font(R.font.heebo_medium, FontWeight.Medium),
    Font(R.font.heebo_bold, FontWeight.Bold),
    Font(R.font.heebo_extrabold, FontWeight.ExtraBold),
)

object Type {
    val Huge = TextStyle(fontFamily = Heebo, fontWeight = FontWeight.ExtraBold, fontSize = 68.sp, lineHeight = 66.sp, letterSpacing = (-0.03).em, color = Ink.Text)
    val Title = TextStyle(fontFamily = Heebo, fontWeight = FontWeight.ExtraBold, fontSize = 44.sp, lineHeight = 47.sp, letterSpacing = (-0.02).em, color = Ink.Text)
    val Number = TextStyle(fontFamily = Heebo, fontWeight = FontWeight.ExtraBold, fontSize = 34.sp, lineHeight = 36.sp, letterSpacing = (-0.02).em, color = Ink.Text)
    val Body = TextStyle(fontFamily = Heebo, fontWeight = FontWeight.Medium, fontSize = 19.sp, lineHeight = 26.sp, color = Ink.Muted)
    val Row = TextStyle(fontFamily = Heebo, fontWeight = FontWeight.Bold, fontSize = 19.sp, lineHeight = 24.sp, color = Ink.Text)
    val Small = TextStyle(fontFamily = Heebo, fontWeight = FontWeight.Medium, fontSize = 15.sp, lineHeight = 20.sp, color = Ink.Muted)
    val Button = TextStyle(fontFamily = Heebo, fontWeight = FontWeight.Bold, fontSize = 20.sp)
}

@Composable
fun TransferTheme(content: @Composable () -> Unit) = MaterialTheme(
    colorScheme = lightColorScheme(primary = Ink.Text, background = Ink.Room, surface = Ink.Room, onSurface = Ink.Text),
    content = content,
)

/** With the system's animations off, everything is in its place at once. */
@Composable
fun still(): Boolean {
    val context = LocalContext.current
    return remember { Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }
}

/** Comes up into place, a moment after the one before it. */
@Composable
fun Modifier.arrive(order: Int = 0): Modifier {
    val still = still()
    val at = remember { Animatable(if (still) 1f else 0f) }
    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(order * 45L)
        at.animateTo(1f, spring(dampingRatio = 0.86f, stiffness = Spring.StiffnessMediumLow))
    }
    return graphicsLayer { alpha = at.value.coerceIn(0f, 1f); translationY = (1f - at.value) * 36.dp.toPx() }
}

/** The empty room behind every screen. */
@Composable
fun Studio(@DrawableRes picture: Int = R.drawable.studio_bg, content: @Composable BoxScope.() -> Unit) {
    Box(Modifier.fillMaxSize().background(Ink.Room)) {
        Image(painterResource(picture), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        content()
    }
}

/** One big line at the top, what belongs to it, and the actions always in reach at the bottom. */
@Composable
fun Page(
    title: String?,
    @DrawableRes picture: Int = R.drawable.studio_bg,
    titleStyle: TextStyle = Type.Title,
    actions: @Composable ColumnScope.() -> Unit,
    content: @Composable ColumnScope.() -> Unit = {},
) = Studio(picture) {
    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 24.dp)) {
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())) {
            if (title != null) Text(title, style = titleStyle, modifier = Modifier.arrive().semantics { heading() }.padding(top = 36.dp, bottom = 18.dp))
            content()
        }
        Column(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 16.dp)) { actions() }
    }
}

@Composable
fun PrimaryButton(text: String, enabled: Boolean = true, onClick: () -> Unit) = Pill(text, Ink.Text, Color.White, enabled, onClick)

@Composable
fun LightButton(text: String, onClick: () -> Unit) = Pill(text, Color.White, Ink.Text, true, onClick)

@Composable
fun QuietButton(text: String, onClick: () -> Unit) = Pill(text, Color.Transparent, Ink.Text, true, onClick)

/** Sinks a little under the finger. */
@Composable
fun pressScale(source: MutableInteractionSource): Float {
    val down by source.collectIsPressedAsState()
    val s by animateFloatAsState(if (down) 0.96f else 1f, spring(dampingRatio = 0.7f, stiffness = 900f), label = "press")
    return s
}

@Composable
private fun Pill(text: String, fill: Color, ink: Color, enabled: Boolean, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val scale = pressScale(source)
    Box(
        Modifier.fillMaxWidth().padding(top = 8.dp).graphicsLayer { scaleX = scale; scaleY = scale }.clip(RoundedCornerShape(50))
            .background(if (enabled) fill else fill.copy(alpha = fill.alpha * 0.3f))
            .clickable(source, null, enabled, role = Role.Button, onClick = onClick).heightIn(min = 60.dp).padding(horizontal = 24.dp, vertical = 14.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, style = Type.Button.copy(color = ink), textAlign = TextAlign.Center) }
}
