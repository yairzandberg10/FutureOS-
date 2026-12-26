package com.future.setup

import android.app.ActivityOptions
import android.content.Intent
import android.os.Bundle
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.core.view.WindowCompat
import androidx.lifecycle.lifecycleScope
import com.future.setup.receive.Receiver
import com.future.setup.ui.FILM
import com.future.setup.ui.Film
import com.future.setup.ui.Hello
import com.future.setup.ui.Keys
import com.future.setup.ui.LANGUAGES
import com.future.setup.ui.LanguageScene
import com.future.setup.ui.LookScene
import com.future.setup.ui.NameScene
import com.future.setup.ui.ReadyScene
import com.future.setup.ui.Scenes
import com.future.setup.ui.SizeScene
import com.future.setup.ui.Stage
import com.future.setup.ui.Studio
import com.future.setup.ui.TransferFlow
import com.future.sharednav.i18n.Tr
import com.future.sharednav.theme.ThemeClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The first minutes with the phone: hello, language, name, what to bring from the old phone, and how it looks. */
class SetupActivity : ComponentActivity() {
    private val permissions = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { }
    private val keys = Keys()

    // Keys only, like the whole suite.
    override fun dispatchTouchEvent(ev: MotionEvent): Boolean = true
    override fun dispatchKeyEvent(event: KeyEvent): Boolean = keys.dispatch(event) || super.dispatchKeyEvent(event)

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
        val studio = Studio(applicationContext)
        // From Settings the room has the light of the phone's own look. The first setup starts in the dark.
        if (!first) studio.set(if (ThemeClient.getTheme(this).isDarkMode) Studio.Still.DARK else Studio.Still.LIGHT)
        else if (SetupState.step(this) > HELLO) studio.set(Studio.Still.LIGHT)
        setContent {
            // The status bar's icons follow the light in the room.
            LaunchedEffect(studio.dark) { WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars = !studio.dark }
            // A new language changes the words and the direction in place, without starting the screen again.
            val locale = LocalConfiguration.current.locales[0]
            CompositionLocalProvider(LocalLayoutDirection provides Tr.layoutDirection) {
                Stage(studio, keys) {
                    key(locale) {
                        if (first) Wizard(studio, ::finishSetup, ::openHome)
                        else TransferFlow(first = false, onDone = { finish() }, onBack = ::finish)
                    }
                }
            }
        }
    }

    /** Marks the phone as ready while the last picture still moves, so the home screen is there right after it. */
    private fun finishSetup() { lifecycleScope.launch(Dispatchers.IO) { SetupState.finish(applicationContext) } }

    private fun openHome() {
        startActivity(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).putExtra("com.future.setup.FINISHED", true),
            // The last picture is the home screen already.
            ActivityOptions.makeCustomAnimation(this, android.R.anim.fade_in, android.R.anim.fade_out).toBundle(),
        )
        finish()
    }

    override fun onDestroy() {
        // Waiting for a phone ends with the screen; a move that is under way goes on in the service.
        if (isFinishing && !Receiver.busy) Receiver.cancel()
        super.onDestroy()
    }

    companion object { const val ACTION_TRANSFER = "com.future.setup.action.TRANSFER" }
}

private const val HELLO = 0
private const val LANGUAGE = 1
private const val NAME = 2
private const val TRANSFER = 3
private const val LOOK = 4
private const val SIZE = 5
private const val READY = 6
/** Between two languages. Never kept. */
private const val CHANGING = -1

@Composable
private fun Wizard(studio: Studio, onLast: () -> Unit, onFinished: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var step by rememberSaveable { mutableIntStateOf(SetupState.step(context)) }
    fun go(to: Int) { step = to; SetupState.setStep(context, to) }
    val hello = remember { Film(studio.context, "macro", FILM) }
    Scenes(step) { at ->
        when (at) {
            HELLO -> Hello(hello) { go(LANGUAGE) }
            LANGUAGE -> {
                BackHandler { }
                LanguageScene(LANGUAGES.indexOfFirst { it.tag.startsWith(Tr.language) }) { l ->
                    if (l.tag.startsWith(Tr.language)) go(NAME) else {
                        // The next question comes in the new language: Android changes it, and this screen is built again.
                        SetupState.setStep(context, NAME)
                        step = CHANGING
                        scope.launch { withContext(Dispatchers.IO) { SetupState.setLanguage(l.tag) }; delay(2500); step = NAME }
                    }
                }
            }
            NAME -> {
                BackHandler { go(LANGUAGE) }
                NameScene(SetupState.name(context)) { name ->
                    scope.launch(Dispatchers.IO) { SetupState.setName(context, name) }
                    go(TRANSFER)
                }
            }
            TRANSFER -> TransferFlow(first = true, onDone = { look -> SetupState.setLookMoved(context, look); go(LOOK) }, onBack = { go(NAME) })
            LOOK -> LookScene(
                // The old phone's look, if it came along. Otherwise the room as it is.
                before = remember { SetupState.lookMoved(context) && ThemeClient.getTheme(context).isDarkMode },
                onPick = { dark -> scope.launch(Dispatchers.IO) { ThemeClient.setDarkMode(context, dark) }; go(SIZE) },
                onBack = { go(TRANSFER) },
            )
            SIZE -> SizeScene(
                before = remember { ThemeClient.getTheme(context).fontSizeMultiplier },
                onChange = { scope.launch(Dispatchers.IO) { ThemeClient.setFontSizeMultiplier(context, it) } },
                onNext = { go(READY) }, onBack = { go(LOOK) },
            )
            CHANGING -> BackHandler { }
            else -> ReadyScene(SetupState.name(context), onLast, onFinished) { go(SIZE) }
        }
    }
}
