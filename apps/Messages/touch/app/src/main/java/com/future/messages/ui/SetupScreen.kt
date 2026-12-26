package com.future.messages.ui

import android.Manifest
import android.app.Activity
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.future.messages.chat.FutureChat
import com.future.messages.chat.SmsOut

/** אימות המספר: SMS אחד שהטלפון שולח לעצמו. */
@Composable
fun SetupScreen(onSkip: () -> Unit) {
    val context = LocalContext.current
    var phone by rememberSaveable { mutableStateOf("") }
    var waiting by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val listener = remember {
        object : FutureChat.VerificationListener {
            override fun onCodeSent() = Unit
            override fun onVerified() { waiting = false }
            override fun onError(message: String) { waiting = false; error = message }
        }
    }
    val verify = {
        waiting = true; error = null
        FutureChat.startVerification(context as Activity, phone, listener)
    }
    // גם בלי האישור ממשיכים: אז ה-SMS נשלח ביד מאפליקציית ההודעות
    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { verify() }

    // היציאה מהמסך (לאפליקציית ההודעות) לא מבטלת את ההמתנה
    LaunchedEffect(Unit) { FutureChat.init(context) }

    Column(Modifier.fillMaxSize().padding(horizontal = 24.dp)) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Spacer(Modifier.height(40.dp))
            Text("הצ'אט של Future", style = Type.Title)
            Text("הודעות באינטרנט, מוצפנות מקצה לקצה, לכל מי שיש לו Future Phone או את האפליקציה הזו.", style = Type.Body.copy(color = Ink.Muted))
            Spacer(Modifier.height(6.dp))
            if (FutureChat.state.value == FutureChat.State.NOT_CONFIGURED) {
                Text("הצ'אט לא זמין בגרסה הזו.", style = Type.Body)
            } else {
                Text("המספר של הטלפון הזה", style = Type.Row)
                Field(
                    phone, { phone = it; error = null }, "למשל 050-1234567", Modifier.fillMaxWidth(), number = true,
                    keyboard = KeyboardOptions(keyboardType = KeyboardType.Phone),
                )
                Text("הטלפון ישלח SMS אחד לעצמו ויזהה אותו לבד. ההודעה תופיע גם באפליקציית ההודעות הרגילה, ואפשר למחוק אותה.", style = Type.Small)
                if (waiting) {
                    LinearProgressIndicator(Modifier.fillMaxWidth(), color = Ink.Red, trackColor = Ink.Raised)
                    Text("מחכים ל-SMS…", style = Type.Body)
                }
                error?.let { Text(it, style = Type.Body.copy(color = Ink.Red)) }
            }
        }
        Column(Modifier.padding(vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            BigButton("אימות המספר", enabled = !waiting && phone.count(Char::isDigit) >= 9 && FutureChat.state.value != FutureChat.State.NOT_CONFIGURED) {
                val wanted = buildList {
                    if (!SmsOut.allowed(context)) add(Manifest.permission.SEND_SMS)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !Alerts.allowed(context)) add(Manifest.permission.POST_NOTIFICATIONS)
                }
                if (wanted.isEmpty()) verify() else permissions.launch(wanted.toTypedArray())
            }
            BigButton("בינתיים בלי הצ'אט", quiet = true, onClick = onSkip)
        }
    }
}
