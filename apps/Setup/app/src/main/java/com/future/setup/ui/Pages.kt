package com.future.setup.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.future.sharednav.components.FutureButton
import com.future.sharednav.components.FutureButtonVariant
import com.future.sharednav.components.FutureCard
import com.future.sharednav.components.FutureProgressBar
import com.future.sharednav.components.FutureSettingItem
import com.future.sharednav.components.ScreenScaffold
import com.future.sharednav.systemui.StatusBarInset
import com.future.sharednav.theme.FutureDimens
import com.future.sharednav.theme.FutureShapes
import com.future.sharednav.theme.FutureTheme
import com.future.sharednav.theme.FutureTypography
import com.future.sharednav.theme.mutedTextColor
import com.future.sharednav.theme.rememberFutureType
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** The phone's status bar lies over every app (sharednav StatusBarInset). */
private val UnderStatusBar = (StatusBarInset.HEIGHT_DP + 4).dp

class Button(val text: String, val primary: Boolean = true, val onClick: () -> Unit)

/** The title at the top of every setup screen, the same size and place on all of them. */
@Composable
private fun Heading(theme: FutureTheme, title: String, subtitle: String?) {
    val type = rememberFutureType()
    Column(Modifier.fillMaxWidth().padding(horizontal = FutureDimens.spacingXl).padding(top = FutureDimens.spacingMd, bottom = FutureDimens.spacingMd)) {
        Text(title, color = theme.textColor, fontSize = type.headline, lineHeight = type.headline * 1.2f, fontWeight = FutureTypography.weightBold)
        if (subtitle != null) Text(
            subtitle, color = theme.mutedTextColor, fontSize = type.dialog, lineHeight = type.dialog * 1.35f,
            modifier = Modifier.padding(top = FutureDimens.spacingXs),
        )
    }
}

/** Where the person is in the setup. Not on the screens that open later from Settings. */
@Composable
fun StepBar(theme: FutureTheme, step: Int, of: Int) {
    FutureProgressBar(
        progress = step.toFloat() / of, theme = theme, mini = true,
        modifier = Modifier.padding(horizontal = FutureDimens.spacingXl).padding(top = FutureDimens.spacingXs),
    )
}

/**
 * A screen to read and answer: the text scrolls with up and down, and the buttons stay in view, side by
 * side, so left and right are only for them.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ReadPage(
    theme: FutureTheme,
    title: String,
    subtitle: String? = null,
    buttons: List<Button>,
    /** False when a field on the page takes the focus. */
    focusButtons: Boolean = true,
    top: @Composable () -> Unit = {},
    content: @Composable ColumnScope.() -> Unit = {},
) {
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    val step = with(LocalDensity.current) { 120.dp.toPx() }
    val first = remember { FocusRequester() }
    ScreenScaffold(backgroundColor = theme.backgroundColor, textColor = theme.textColor, accentColor = theme.accentColor) {
        Column(
            Modifier.fillMaxSize().padding(top = UnderStatusBar).imePadding().onPreviewKeyEvent { e ->
                val by = when (e.key) { Key.DirectionDown -> step; Key.DirectionUp -> -step; else -> return@onPreviewKeyEvent false }
                val can = focusButtons && if (by > 0) scroll.canScrollForward else scroll.canScrollBackward
                if (can && e.type == KeyEventType.KeyDown) scope.launch { scroll.animateScrollBy(by) }
                can
            },
        ) {
            top()
            // With the keyboard open there's room for the question and the field, not for the explanation.
            if (!focusButtons) Heading(theme, title, if (WindowInsets.isImeVisible) null else subtitle)
            Column(Modifier.weight(1f).verticalScroll(scroll)) {
                if (focusButtons) Heading(theme, title, subtitle)
                content()
                Spacer(Modifier.height(FutureDimens.spacingMd))
            }
            if (buttons.isNotEmpty()) Row(
                Modifier.fillMaxWidth().padding(horizontal = FutureDimens.spacingLg, vertical = FutureDimens.spacingMd),
                horizontalArrangement = Arrangement.spacedBy(FutureDimens.spacingMd),
            ) {
                buttons.forEachIndexed { i, b ->
                    FutureButton(
                        b.text, theme, b.onClick, Modifier.weight(1f), fillMaxWidth = true,
                        variant = if (b.primary) FutureButtonVariant.Primary else FutureButtonVariant.Secondary,
                        focusRequester = if (i == 0) first else null,
                    )
                }
            }
        }
    }
    LaunchedEffect(title, buttons.size) { runCatching { if (focusButtons && buttons.isNotEmpty()) first.requestFocus() } }
}

class Choice(val title: String, val summary: String? = null, val icon: ImageVector? = null, val onClick: () -> Unit)

/** A screen with a list to pick from. [apart] is the quiet way out, in a card of its own. */
@Composable
fun ChoicePage(
    theme: FutureTheme,
    title: String,
    subtitle: String? = null,
    choices: List<Choice>,
    apart: Choice? = null,
    selected: Int = 0,
    top: @Composable () -> Unit = {},
    after: @Composable ColumnScope.() -> Unit = {},
) {
    val first = remember { FocusRequester() }
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    ScreenScaffold(backgroundColor = theme.backgroundColor, textColor = theme.textColor, accentColor = theme.accentColor) {
        Column(Modifier.fillMaxSize().padding(top = UnderStatusBar)) {
            top()
            Column(Modifier.weight(1f).verticalScroll(scroll)) {
                Heading(theme, title, subtitle)
                if (choices.isNotEmpty()) FutureCard(theme) {
                    choices.forEachIndexed { i, c ->
                        // Back on the first row, the title comes back too: it can't take the focus itself.
                        val top = if (i > 0) Modifier else Modifier.onFocusChanged { if (it.hasFocus) scope.launch { delay(80); scroll.animateScrollTo(0) } }
                        ChoiceRow(theme, c, if (i == selected.coerceIn(choices.indices)) first else null, top)
                    }
                }
                after()
                if (apart != null) FutureCard(theme) { ChoiceRow(theme, apart, if (choices.isEmpty()) first else null) }
                Spacer(Modifier.height(FutureDimens.spacingLg))
            }
        }
    }
    LaunchedEffect(title, choices.isEmpty()) { runCatching { first.requestFocus() } }
}

@Composable
private fun ChoiceRow(theme: FutureTheme, c: Choice, focus: FocusRequester?, modifier: Modifier = Modifier) =
    FutureSettingItem(c.title, theme, c.onClick, modifier, summary = c.summary, icon = c.icon, showChevron = false, focusRequester = focus)

/** Numbered instructions. */
@Composable
fun Steps(theme: FutureTheme, steps: List<String>) {
    val type = rememberFutureType()
    Column(Modifier.padding(horizontal = FutureDimens.spacingXl), verticalArrangement = Arrangement.spacedBy(FutureDimens.spacingMd)) {
        steps.forEachIndexed { i, text ->
            Row(horizontalArrangement = Arrangement.spacedBy(FutureDimens.spacingMd)) {
                Text("${i + 1}", color = theme.mutedTextColor, fontSize = type.bodyLarge, lineHeight = type.bodyLarge * 1.4f, fontWeight = FutureTypography.weightBold, modifier = Modifier.widthIn(min = 14.dp))
                Text(text, color = theme.textColor, fontSize = type.bodyLarge, lineHeight = type.bodyLarge * 1.4f)
            }
        }
    }
}

@Composable
fun Note(theme: FutureTheme, text: String, center: Boolean = false, color: Color = theme.mutedTextColor) {
    val type = rememberFutureType()
    Text(
        text, color = color, fontSize = type.dialog, lineHeight = type.dialog * 1.35f, textAlign = if (center) TextAlign.Center else TextAlign.Start,
        modifier = Modifier.fillMaxWidth().padding(horizontal = FutureDimens.spacingXl, vertical = FutureDimens.spacingXs),
    )
}

/** Always dark on white, in both themes: a camera needs it that way. */
@Composable
fun Qr(text: String, size: Dp) {
    val m = remember(text) {
        QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 0, 0, mapOf(EncodeHintType.MARGIN to 0, EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.L))
    }
    Box(Modifier.size(size).clip(FutureShapes.lg).background(Color.White).padding(12.dp)) {
        Canvas(Modifier.fillMaxSize()) {
            // Whole pixels, so the squares don't blur into each other.
            val cell = kotlin.math.floor(this.size.width / m.width).coerceAtLeast(1f)
            val start = kotlin.math.floor((this.size.width - cell * m.width) / 2)
            for (y in 0 until m.height) for (x in 0 until m.width) if (m.get(x, y)) drawRect(Color.Black, Offset(start + x * cell, start + y * cell), Size(cell, cell))
        }
    }
}

@Composable
fun Centered(content: @Composable ColumnScope.() -> Unit) =
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, content = content)
