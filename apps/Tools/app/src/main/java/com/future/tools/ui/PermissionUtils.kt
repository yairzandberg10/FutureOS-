package com.future.tools.ui

import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.core.content.ContextCompat

/** מבקש הרשאת runtime בודדת (מיקרופון/מצלמה) ומחזיר האם היא מאושרת כרגע -
 * משותף לכל הכלים שתלויים בחומרה שדורשת אישור מפורש מהמשתמש. */
@Composable
fun rememberRuntimePermission(permission: String): MutableState<Boolean> {
    val context = LocalContext.current
    val granted = remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED)
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { result ->
        granted.value = result
    }
    LaunchedEffect(Unit) {
        if (!granted.value) launcher.launch(permission)
    }
    return granted
}

/** כמו rememberRuntimePermission, לכמה הרשאות שצריך לבקש יחד (מיקום מדויק ומקורב). */
@Composable
fun rememberRuntimePermissions(permissions: Array<String>): MutableState<Map<String, Boolean>> {
    val context = LocalContext.current
    val granted = remember {
        mutableStateOf(permissions.associateWith {
            ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
        })
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        granted.value = granted.value + result
    }
    LaunchedEffect(Unit) {
        if (granted.value.values.any { !it }) launcher.launch(permissions)
    }
    return granted
}

/**
 * האם המסך בחזית (RESUMED). חיישנים, מיקרופון ומיקום נרשמים רק כשזה true -
 * ה-composition נשאר חי כשהאפליקציה ברקע, וקודם המיקרופון של המכוון/מד הרעש
 * והחיישנים המשיכו לעבוד (וסמל המיקרופון דלק) גם אחרי לחיצה על בית.
 */
@Composable
fun rememberIsResumed(): State<Boolean> {
    val owner = androidx.compose.ui.platform.LocalLifecycleOwner.current
    val resumed = remember {
        mutableStateOf(owner.lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED))
    }
    DisposableEffect(owner) {
        val obs = androidx.lifecycle.LifecycleEventObserver { _, _ ->
            resumed.value = owner.lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)
        }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }
    return resumed
}
