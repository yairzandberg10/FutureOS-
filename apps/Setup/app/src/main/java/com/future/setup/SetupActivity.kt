package com.future.setup

import android.os.Bundle
import android.view.MotionEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.core.view.WindowCompat
import androidx.lifecycle.lifecycleScope
import com.future.setup.receive.Receiver
import com.future.setup.ui.Button
import com.future.setup.ui.Choice
import com.future.setup.ui.ChoicePage
import com.future.setup.ui.ReadPage
import com.future.setup.ui.StepBar
import com.future.setup.ui.TransferFlow
import com.future.sharednav.components.FutureTextField
import com.future.sharednav.i18n.Tr
import com.future.sharednav.icons.FutureIcons
import com.future.sharednav.theme.FutureDimens
import com.future.sharednav.theme.FutureTheme
import com.future.sharednav.theme.ThemeClient
import com.future.sharednav.theme.rememberFutureTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs

/** The first minutes with the phone: language, name, what to bring from the old phone, and how it looks. */
class SetupActivity : ComponentActivity() {
    private val permissions = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { }

    // Keys only, like the whole suite.
    override fun dispatchTouchEvent(ev: MotionEvent): Boolean = true

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        Strings.init(this)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val first = intent?.action != ACTION_TRANSFER
        if (first && SetupState.isDone(this)) { finish(); return }
        lifecycleScope.launch {
            val missing = withContext(Dispatchers.IO) { SetupState.ensurePermissions(applicationContext) }
            if (missing.isNotEmpty() && savedInstanceState == null) permissions.launch(missing.toTypedArray())
        }
        setContent {
            val theme = rememberFutureTheme()
            // The status bar's icons follow our own look, also when it changes on the last page:
            // enableEdgeToEdge() follows the system's night mode, and left black icons on black.
            LaunchedEffect(theme.isDarkMode) {
                WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars = !theme.isDarkMode
            }
            if (first) Wizard(theme, onFinished = ::leave)
            else TransferFlow(theme, first = false, top = {}, onDone = ::finish, onBack = ::finish)
        }
    }

    private fun leave() {
        lifecycleScope.launch {
            withContext(Dispatchers.IO) { SetupState.finish(applicationContext) }
            startActivity(android.content.Intent(android.content.Intent.ACTION_MAIN).addCategory(android.content.Intent.CATEGORY_HOME)
                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK).putExtra("com.future.setup.FINISHED", true))
            finish()
        }
    }

    override fun onDestroy() {
        // Waiting for a phone ends with the screen; a move that is under way goes on in the service.
        if (isFinishing && !Receiver.busy) Receiver.cancel()
        super.onDestroy()
    }

    companion object { const val ACTION_TRANSFER = "com.future.setup.action.TRANSFER" }
}

private const val LANGUAGE = 0
private const val NAME = 1
private const val TRANSFER = 2
private const val LOOK = 3
private const val READY = 4

@Composable
private fun Wizard(theme: FutureTheme, onFinished: () -> Unit) {
    val context = LocalContext.current
    var step by rememberSaveable { mutableIntStateOf(SetupState.step(context)) }
    fun go(to: Int) { step = to; SetupState.setStep(context, to) }
    val bar: @Composable () -> Unit = { StepBar(theme, step + 1, READY + 1) }
    when (step) {
        LANGUAGE -> { BackHandler { }; Language(theme, bar) { go(NAME) } }
        NAME -> { BackHandler { go(LANGUAGE) }; Name(theme, bar) { go(TRANSFER) } }
        TRANSFER -> TransferFlow(theme, first = true, top = bar, onDone = { go(LOOK) }, onBack = { go(NAME) })
        LOOK -> { BackHandler { go(TRANSFER) }; Look(theme, bar) { go(READY) } }
        else -> { BackHandler { go(LOOK) }; Ready(theme, bar, onFinished) }
    }
}

/** Each language in its own words: whoever needs it can't read the others. */
private val LANGUAGES = listOf("he-IL" to "עברית", "en-US" to "English", "ar-SA" to "العربية", "ru-RU" to "Русский")

@Composable
private fun Language(theme: FutureTheme, bar: @Composable () -> Unit, onNext: () -> Unit) {
    val scope = rememberCoroutineScope()
    ChoicePage(
        theme, "בחרו שפה", "Language  ·  اللغة  ·  Язык", top = bar,
        selected = LANGUAGES.indexOfFirst { it.first.startsWith(Tr.language) },
        choices = LANGUAGES.map { (tag, name) ->
            Choice(name) {
                // The step is saved first: changing the language rebuilds this screen.
                onNext()
                if (!tag.startsWith(Tr.language)) scope.launch(Dispatchers.IO) { SetupState.setLanguage(tag) }
            }
        },
    )
}

@Composable
private fun Name(theme: FutureTheme, bar: @Composable () -> Unit, onNext: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var name by rememberSaveable { mutableStateOf(SetupState.name(context)) }
    fun save() {
        val clean = name.trim().take(30)
        scope.launch(Dispatchers.IO) { SetupState.setName(context, clean) }
        onNext()
    }
    ReadPage(
        theme, s("איך קוראים לכם?"), s("כך תזהו את הטלפון במכשירים שמתחברים אליו."), top = bar,
        buttons = listOf(Button(if (name.isBlank()) s("בלי שם") else s("המשך"), primary = name.isNotBlank()) { save() }),
        focusButtons = false,
    ) {
        Column(Modifier.padding(horizontal = FutureDimens.spacingLg)) {
            FutureTextField(
                name, { name = it.take(30) }, theme, Modifier.fillMaxWidth(), placeholder = s("השם שלכם"), autoFocus = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { save() }),
            )
        }
    }
}

@Composable
private fun Look(theme: FutureTheme, bar: @Composable () -> Unit, onNext: () -> Unit) {
    val context = LocalContext.current
    val sizes = listOf(0.9f to s("קטן"), 1.0f to s("רגיל"), 1.15f to s("גדול"), 1.3f to s("גדול מאוד"))
    var size by remember { mutableFloatStateOf(1f) }
    var changed by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { size = withContext(Dispatchers.IO) { ThemeClient.getTheme(context).fontSizeMultiplier } }
    val at = sizes.indices.minBy { abs(sizes[it].first - size) }
    // A new text size is read when a screen is built, so this one is rebuilt with it.
    androidx.compose.runtime.key(size) {
        ChoicePage(
            theme, s("איך זה ייראה?"), s("אפשר לשנות הכול אחר כך בהגדרות."), top = bar, selected = if (changed) 1 else 2,
            choices = listOf(
                Choice(s("מראה"), if (theme.isDarkMode) s("כהה") else s("בהיר"), FutureIcons.DarkMode) { ThemeClient.setDarkMode(context, !theme.isDarkMode) },
                Choice(s("גודל הטקסט"), sizes[at].second, FutureIcons.FormatSize) {
                    val next = sizes[(at + 1) % sizes.size].first
                    ThemeClient.setFontSizeMultiplier(context, next)
                    size = next
                    changed = true
                },
                Choice(s("המשך"), null, FutureIcons.Check, onNext),
            ),
        )
    }
}

@Composable
private fun Ready(theme: FutureTheme, bar: @Composable () -> Unit, onFinished: () -> Unit) {
    val name = SetupState.name(LocalContext.current)
    ReadPage(
        theme, if (name.isBlank()) s("הכול מוכן") else s("הכול מוכן, {0}", name),
        s("אם נשאר משהו בטלפון הישן, אפשר להעביר אותו בכל זמן: הגדרות > העברה מטלפון ישן."), top = bar,
        buttons = listOf(Button(s("להתחיל"), onClick = onFinished)),
    )
}
