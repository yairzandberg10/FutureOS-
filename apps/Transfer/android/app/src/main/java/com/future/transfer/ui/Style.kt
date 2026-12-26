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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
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
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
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

/** Heebo's own lines are tall. Here a line is as high as it says. */
private val Exact = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)
private fun style(weight: FontWeight, size: Int, line: Int, spacing: Float = 0f, color: Color = Ink.Text) = TextStyle(
    fontFamily = Heebo, fontWeight = weight, fontSize = size.sp, lineHeight = line.sp, letterSpacing = spacing.em, color = color,
    platformStyle = PlatformTextStyle(includeFontPadding = false), lineHeightStyle = Exact,
)

object Type {
    val Percent = style(FontWeight.ExtraBold, 112, 104, -0.05f)
    val Huge = style(FontWeight.ExtraBold, 68, 70, -0.03f)
    val Title = style(FontWeight.ExtraBold, 44, 48, -0.02f)
    val Number = style(FontWeight.ExtraBold, 34, 38, -0.02f)
    val Body = style(FontWeight.Medium, 19, 26, color = Ink.Muted)
    val Row = style(FontWeight.Bold, 19, 24)
    val Small = style(FontWeight.Medium, 15, 20, color = Ink.Muted)
    val Button = style(FontWeight.Bold, 20, 26)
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
        Column(Modifier.weight(1f).fillMaxWidth().fadeAtTheEnd().verticalScroll(rememberScrollState())) {
            if (title != null) Text(title, style = titleStyle, modifier = Modifier.arrive().semantics { heading() }.padding(top = 36.dp, bottom = 18.dp))
            content()
            Spacer(Modifier.height(28.dp))
        }
        Column(Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 16.dp)) { actions() }
    }
}

/** What goes on below the buttons fades out instead of being cut. */
private fun Modifier.fadeAtTheEnd() = graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
    drawContent()
    val h = 28.dp.toPx()
    drawRect(Brush.verticalGradient(listOf(Color.Black, Color.Transparent), size.height - h, size.height), Offset(0f, size.height - h), Size(size.width, h), blendMode = BlendMode.DstIn)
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
