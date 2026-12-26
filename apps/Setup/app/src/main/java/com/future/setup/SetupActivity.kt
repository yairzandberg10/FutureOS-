package com.future.setup

import android.app.ActivityOptions
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.content.res.Resources
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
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
import androidx.compose.runtime.mutableStateOf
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
import com.future.setup.ui.Route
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
import java.util.Locale

/** The first minutes with the phone: hello, language, name, what to bring from the old phone, and how it looks. */
class SetupActivity : ComponentActivity() {
    private enum class Mode {
        /** A new phone. */
        FIRST,
        /** The same screens on a phone that is already in use, from its icon (FutureLauncher FirstSetup.kt). Changes nothing. */
        TRY,
        /** Only the part that brings things from the old phone, from Settings. */
        TRANSFER,
    }

    private val permissions = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { goOn() }
    private val allFiles = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { goOn() }
    /** What waits for the person's answer to Android's questions. */
    private var next: (() -> Unit)? = null
    private val keys = Keys()
    private lateinit var studio: Studio
    private var mode by mutableStateOf(Mode.FIRST)
    private var answers by mutableStateOf<Answers?>(null)
    /** Another walk through the setup starts from the first picture. */
    private var round by mutableIntStateOf(0)
    /** The language that was picked in [Mode.TRY]. Android itself keeps its own. */
    private var language by mutableStateOf<String?>(null)

    // Keys only, like the whole suite.
    override fun dispatchTouchEvent(ev: MotionEvent): Boolean = true
    override fun dispatchKeyEvent(event: KeyEvent): Boolean = keys.dispatch(event) || super.dispatchKeyEvent(event)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        Strings.init(this)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val now = modeNow() ?: run { finish(); return }
        // On someone's phone nothing is asked for before they choose a real transfer.
        if (!SetupState.guest(this) && now != Mode.TRY) lifecycleScope.launch {
            val missing = withContext(Dispatchers.IO) { SetupState.ensurePermissions(applicationContext) }
            if (missing.isNotEmpty() && savedInstanceState == null) permissions.launch(missing.toTypedArray())
        }
        studio = Studio(applicationContext)
        lifecycleScope.launch(Dispatchers.Default) { studio.warmUp() }
        begin(now)
        setContent {
            // The status bar's icons follow the light in the room.
            LaunchedEffect(studio.dark) { WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars = !studio.dark }
            // A new language changes the words and the direction in place, without starting the screen again.
            val locale = LocalConfiguration.current.locales[0]
            val picked = language
            CompositionLocalProvider(LocalLayoutDirection provides Tr.layoutDirection) {
                Stage(studio, keys) {
                    key(locale, picked, round) {
                        val a = answers
                        if (mode == Mode.TRANSFER || a == null) TransferFlow(first = false, onDone = { finish() }, onBack = ::finish, prepare = ::prepare)
                        else Wizard(studio, a, onLeave = if (mode == Mode.TRY) ::finish else null, onLast = ::finishSetup, onFinished = ::openHome, prepare = ::prepare)
                    }
                }
            }
        }
    }

    /** Null when there's nothing to open: the first setup is behind this phone. */
    private fun modeNow(): Mode? {
        val done = SetupState.isDone(this)
        val guest = SetupState.guest(this)
        return when {
            intent?.action == ACTION_TRANSFER -> Mode.TRANSFER
            // From the notification of a move that is under way.
            (done || guest) && Receiver.state.value !is Receiver.State.Idle -> Mode.TRANSFER
            guest -> Mode.TRY
            done -> if (intent?.action == Intent.ACTION_MAIN) Mode.TRY else null
            else -> Mode.FIRST
        }
    }

    private fun begin(now: Mode) {
        mode = now
        answers = when (now) {
            Mode.FIRST -> Kept(applicationContext)
            Mode.TRY -> Tried(applicationContext) { tag -> runOnUiThread { Locale.setDefault(Locale.forLanguageTag(tag)); language = tag } }
            Mode.TRANSFER -> null
        }
        // From Settings the room has the light of the phone's own look. The first setup starts in the dark.
        if (now == Mode.TRANSFER) studio.set(if (ThemeClient.getTheme(this).isDarkMode) Studio.Still.DARK else Studio.Still.LIGHT)
        else if (now == Mode.FIRST && SetupState.step(this) > HELLO) studio.set(Studio.Still.LIGHT)
    }

    /** Opened again while it's still here: from the start, unless it's a new phone or something is moving. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (!::studio.isInitialized || mode == Mode.FIRST || Receiver.state.value !is Receiver.State.Idle) return
        setIntent(intent)
        val now = modeNow() ?: return
        ownLanguage()
        begin(now)
        round++
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        language?.let { Locale.setDefault(Locale.forLanguageTag(it)) }
    }

    /** Back to the language of the phone, after a walk through the setup in another one. */
    private fun ownLanguage() {
        if (language == null) return
        language = null
        Locale.setDefault(Resources.getSystem().configuration.locales[0])
    }

    /**
     * Before a real transfer. A phone from the box has everything it needs. On a phone that is already in use
     * Android asks its owner, and only about what this way of moving writes or reads.
     */
    private fun prepare(kind: Route.Kind, go: () -> Unit) {
        if (!SetupState.guest(this)) { go(); return }
        if (next != null) return
        next = {
            if (kind == Route.Kind.CARDS && !Environment.isExternalStorageManager()) {
                next = go
                runCatching { allFiles.launch(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:$packageName"))) }.onFailure { goOn() }
            } else go()
        }
        val missing = SetupState.needed(kind).filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isEmpty()) goOn() else permissions.launch(missing.toTypedArray())
    }

    private fun goOn() { val n = next; next = null; n?.invoke() }

    /** Marks the phone as ready while the last picture still moves, so the home screen is there right after it. */
    private fun finishSetup() { val a = answers ?: return; lifecycleScope.launch(Dispatchers.IO) { a.finish() } }

    private fun openHome() {
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (mode == Mode.FIRST) home.putExtra("com.future.setup.FINISHED", true)
        // The last picture is the home screen already.
        startActivity(home, ActivityOptions.makeCustomAnimation(this, android.R.anim.fade_in, android.R.anim.fade_out).toBundle())
        finish()
    }

    override fun onStop() {
        super.onStop()
        if (SetupState.guest(this) && !isChangingConfigurations) SelfCompile.once(applicationContext)
    }

    override fun onDestroy() {
        // Waiting for a phone ends with the screen; a move that is under way goes on in the service.
        if (isFinishing && !Receiver.busy) Receiver.cancel()
        if (isFinishing) ownLanguage()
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
private fun Wizard(
    studio: Studio, answers: Answers, onLeave: (() -> Unit)?, onLast: () -> Unit, onFinished: () -> Unit, prepare: (Route.Kind, () -> Unit) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var step by rememberSaveable { mutableIntStateOf(answers.step()) }
    fun go(to: Int) { step = to; answers.setStep(to) }
    Scenes(step) { at ->
        when (at) {
            HELLO -> Hello(remember { Film(studio.context, "macro", FILM) }, onLeave) { go(LANGUAGE) }
            LANGUAGE -> {
                BackHandler { if (onLeave != null) go(HELLO) }
                LanguageScene(LANGUAGES.indexOfFirst { it.tag.startsWith(Tr.language) }) { l ->
                    if (l.tag.startsWith(Tr.language)) go(NAME) else {
                        // The next question comes in the new language: Android changes it, and this screen is built again.
                        answers.setStep(NAME)
                        step = CHANGING
                        scope.launch { withContext(Dispatchers.IO) { answers.setLanguage(l.tag) }; delay(2500); step = NAME }
                    }
                }
            }
            NAME -> {
                BackHandler { go(LANGUAGE) }
                NameScene(remember { answers.name() }) { name ->
                    scope.launch(Dispatchers.IO) { answers.setName(name) }
                    go(TRANSFER)
                }
            }
            TRANSFER -> TransferFlow(first = true, onDone = { look -> answers.setLookMoved(look); go(LOOK) }, onBack = { go(NAME) }, prepare = prepare)
            LOOK -> LookScene(
                // The old phone's look, if it came along. Otherwise the room as it is.
                before = remember { answers.lookMoved() && ThemeClient.getTheme(context).isDarkMode },
                onPick = { dark -> scope.launch(Dispatchers.IO) { answers.setDark(dark) }; go(SIZE) },
                onBack = { go(TRANSFER) },
            )
            SIZE -> SizeScene(
                before = remember { answers.size() },
                onChange = { scope.launch(Dispatchers.IO) { answers.setSize(it) } },
                onNext = { go(READY) }, onBack = { go(LOOK) },
            )
            CHANGING -> BackHandler { }
            else -> ReadyScene(remember { answers.name() }, onLast, onFinished) { go(SIZE) }
        }
    }
}
