package com.future.messages.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.future.messages.chat.FutureChat
import com.future.messages.chat.GooglePush
import com.future.messages.chat.SmsOut
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(onBack: () -> Unit, onSetup: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state by FutureChat.state.collectAsStateWithLifecycle()
    var leaving by remember { mutableStateOf(false) }
    // האישורים יכולים להשתנות במסך ההגדרות של אנדרואיד
    var visit by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) { visit++; onPauseOrDispose { } }
    val on = state == FutureChat.State.ACTIVE
    val wake = remember(visit, state) { GooglePush.saved(context) != null }
    val alerts = remember(visit) { Alerts.allowed(context) }
    val sms = remember(visit) { SmsOut.allowed(context) }

    Column(Modifier.fillMaxSize()) {
        TopBar("הגדרות", onBack = onBack)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            Line("הצ'אט", if (on) "פעיל עבור ${ltr(FutureChat.myPhone().orEmpty())}" else "כבוי. לחצו כדי לאמת את המספר.", if (on) null else onSetup)
            if (on) Line(
                "הודעות כשהאפליקציה סגורה",
                if (wake) "מגיעות מיד, בלי התראה קבועה" else "נבדקות בערך כל 15 דקות. בטלפון הזה אין חיבור לשירותי Google Play.", null,
            )
            Line("התראות", if (alerts) "מותרות" else "כבויות. לחצו כדי להפעיל.") {
                context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
            }
            Line("שליחת SMS", if (sms) "מותרת" else "חסומה. לחצו, ובמסך שנפתח אשרו הודעות SMS בתוך ההרשאות.") {
                context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)))
            }
            Line("הגרסה", "beta, לניסיון הצ'אט בלבד. היא לא חלק מה-Future Phone.", null)
        }
        if (on) Column(Modifier.padding(16.dp)) { BigButton("התנתקות מהצ'אט", quiet = true) { leaving = true } }
    }

    if (leaving) Ask(
        "להתנתק מהצ'אט?", "ההודעות יישארו בטלפון. כדי לחזור לצ'אט צריך לאמת את המספר מחדש.", yes = "התנתקות", onNo = { leaving = false },
    ) {
        leaving = false
        scope.launch(Dispatchers.IO) { FutureChat.signOut(context) }
    }
}

@Composable
private fun Line(title: String, text: String, onClick: (() -> Unit)?) {
    Column(
        Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).heightIn(min = 72.dp).padding(horizontal = 20.dp, vertical = 14.dp),
    ) {
        Text(title, style = Type.Row)
        Text(text, style = Type.Small)
    }
    HorizontalDivider(color = Ink.Line)
}
