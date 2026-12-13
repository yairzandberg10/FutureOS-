package com.future.settings.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import com.future.settings.backup.BackupCrypto
import com.future.settings.backup.BackupData
import com.future.settings.backup.BackupRepository
import com.future.settings.backup.BackupRepository.Result
import com.future.settings.ui.components.SettingDivider
import com.future.settings.ui.components.SettingHeader
import com.future.settings.ui.components.SettingItem
import com.future.settings.ui.components.SettingsCard
import com.future.settings.ui.theme.ThemeConfig
import com.future.sharednav.components.FutureButton
import com.future.sharednav.components.FutureButtonVariant
import com.future.sharednav.components.FutureSpinner
import com.future.sharednav.components.FutureTextField
import com.future.sharednav.focus.escapeTextFieldFocusTrap
import com.future.sharednav.icons.FutureIcons
import com.future.sharednav.theme.FutureDimens
import com.future.sharednav.theme.FutureTypography
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * "גיבוי Future+": גיבוי מוצפן של אנשי קשר, הודעות, שיחות, יומן והגדרות לשרת FutureOS.
 * ההצפנה בטלפון, בקוד שחזור שרק המשתמש מחזיק. בלי הקוד אף אחד לא יכול לקרוא את הגיבוי, גם לא אנחנו.
 */
@Composable
fun BackupScreen(navController: NavController, theme: ThemeConfig) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val configured = remember { BackupRepository.isConfigured() }
    var enabled by remember { mutableStateOf(BackupRepository.isEnabled(context)) }
    var lastOk by remember { mutableStateOf(BackupRepository.lastSuccess(context)) }
    var lastCounts by remember { mutableStateOf(BackupRepository.lastCounts(context)) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var shownCode by remember { mutableStateOf<String?>(null) }
    var restoreOpen by remember { mutableStateOf(false) }
    var restoreCode by remember { mutableStateOf("") }
    var versions by remember { mutableStateOf<List<BackupRepository.Version>>(emptyList()) }
    val fmt = remember { SimpleDateFormat("d.M.yyyy HH:mm", Locale.ROOT) }

    fun explain(r: Result): String = when (r) {
        is Result.Ok -> "הושלם"
        Result.NotConfigured -> "שרת FutureOS לא מוגדר בגרסה הזו"
        Result.NotRegistered -> "הטלפון עוד לא נרשם לשרת. נסה שוב בעוד כמה דקות"
        Result.NoCode -> "הגיבוי לא מופעל"
        Result.WrongCode -> "הקוד לא מתאים לגיבוי הזה"
        Result.NotFound -> "לא נמצא גיבוי לקוד הזה"
        Result.TooLarge -> "הגיבוי גדול מדי"
        Result.Failed -> "הפעולה נכשלה. בדוק חיבור לאינטרנט"
    }

    fun backupNow() {
        if (busy) return
        busy = true
        message = "מגבה..."
        scope.launch {
            val r = BackupRepository.backupNow(context)
            lastOk = BackupRepository.lastSuccess(context)
            lastCounts = BackupRepository.lastCounts(context)
            message = if (r is Result.Ok) {
                val skipped = r.counts.skipped
                "גובה: ${BackupRepository.describe(r.counts)}" + if (skipped.isEmpty()) "" else ". חסרה הרשאה לחלק מהנתונים"
            } else explain(r)
            busy = false
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (!BackupRepository.isEnabled(context)) {
            shownCode = BackupRepository.enable(context)
            enabled = true
        }
        backupNow()
    }

    fun findVersions() {
        if (busy) return
        val code = BackupCrypto.normalize(restoreCode)
        if (code == null) { message = "הקוד צריך להיות 26 אותיות ומספרים"; return }
        busy = true
        message = "מחפש גיבויים..."
        scope.launch {
            val (r, list) = BackupRepository.versions(context, code)
            versions = list
            message = if (r is Result.Ok) (if (list.isEmpty()) "לא נמצא גיבוי לקוד הזה" else null) else explain(r)
            busy = false
        }
    }

    fun restore(version: Int) {
        if (busy) return
        busy = true
        message = "משחזר..."
        scope.launch {
            val r = BackupRepository.restore(context, restoreCode, version)
            message = if (r is Result.Ok) "שוחזרו: ${BackupRepository.describe(r.counts).ifBlank { "הכול כבר היה בטלפון" }}" else explain(r)
            enabled = BackupRepository.isEnabled(context)
            busy = false
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(theme.backgroundColor)) {
        Column {
            SmallHeader("גיבוי Future+", theme) { navController.popBackStack() }
            LazyColumn {
                item {
                    SettingsCard(theme) {
                        val status = when {
                            !configured -> "שרת FutureOS לא מוגדר בגרסה הזו"
                            !enabled -> "כבוי"
                            lastOk == 0L -> "מופעל, עוד לא גובה"
                            BackupRepository.lastFailed(context) -> "הגיבוי האחרון נכשל. האחרון שהצליח: ${fmt.format(Date(lastOk))}"
                            else -> "גובה ${fmt.format(Date(lastOk))}" + if (lastCounts.isNotBlank()) " · $lastCounts" else ""
                        }
                        SettingItem("מצב", status, FutureIcons.Cloud, theme, showChevron = false, infoFocusable = true)
                    }
                }
                message?.let { msg ->
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = FutureDimens.spacingSm),
                            horizontalArrangement = Arrangement.Center,
                        ) {
                            if (busy) FutureSpinner(theme = theme.futureTheme)
                            else Text(msg, color = theme.textColor, fontSize = FutureTypography.label)
                        }
                    }
                }
                shownCode?.let { code ->
                    item { SettingHeader("קוד השחזור שלך", theme) }
                    item {
                        SettingsCard(theme) {
                            Text(
                                code,
                                color = theme.textColor,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                fontSize = 20.sp,
                                modifier = Modifier.padding(FutureDimens.spacingMd),
                            )
                            Text(
                                "רשום אותו על דף ושמור במקום בטוח. רק איתו אפשר לשחזר בטלפון חדש. אין לנו עותק שלו.",
                                color = theme.textColor.copy(alpha = 0.7f),
                                fontSize = FutureTypography.label,
                                modifier = Modifier.padding(horizontal = FutureDimens.spacingMd, vertical = 8.dp),
                            )
                            SettingItem("הסתר את הקוד", null, FutureIcons.VisibilityOff, theme, showChevron = false) { shownCode = null }
                        }
                    }
                }
                if (configured) {
                    item {
                        SettingsCard(theme) {
                            if (!enabled) {
                                SettingItem("הפעל גיבוי", "פעם ביום, כשהטלפון בטעינה ובוויי-פיי", FutureIcons.Cloud, theme) {
                                    permissionLauncher.launch(BackupData.PERMISSIONS)
                                }
                            } else {
                                SettingItem("גבה עכשיו", null, FutureIcons.Save, theme) {
                                    if (BackupData.missingPermissions(context).isNotEmpty()) permissionLauncher.launch(BackupData.PERMISSIONS)
                                    else backupNow()
                                }
                                SettingDivider(theme)
                                SettingItem("הצג את קוד השחזור", null, FutureIcons.VpnKey, theme) {
                                    shownCode = BackupRepository.currentCode(context)
                                }
                                SettingDivider(theme)
                                SettingItem("כבה גיבוי בטלפון הזה", "הגיבויים שכבר נשמרו נשארים", FutureIcons.Block, theme) {
                                    BackupRepository.disable(context)
                                    enabled = false
                                    shownCode = null
                                    lastOk = 0L
                                    lastCounts = ""
                                    message = "הגיבוי כבוי"
                                }
                            }
                        }
                    }
                    item { SettingHeader("שחזור", theme) }
                    item {
                        SettingsCard(theme) {
                            SettingItem("שחזר מגיבוי", "גם בטלפון חדש, עם קוד השחזור", FutureIcons.History, theme) {
                                restoreOpen = !restoreOpen
                                if (restoreOpen && restoreCode.isBlank()) restoreCode = BackupRepository.currentCode(context) ?: ""
                            }
                        }
                    }
                    if (restoreOpen) {
                        item {
                            FutureTextField(
                                value = restoreCode,
                                onValueChange = { restoreCode = it.take(40) },
                                theme = theme.futureTheme,
                                placeholder = "קוד השחזור",
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = FutureDimens.spacingMd)
                                    .escapeTextFieldFocusTrap(),
                            )
                        }
                        item {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = FutureDimens.spacingMd, vertical = FutureDimens.spacingSm),
                                horizontalArrangement = Arrangement.Center,
                            ) {
                                FutureButton("חפש גיבויים", theme.futureTheme, { findVersions() }, fillMaxWidth = true, variant = FutureButtonVariant.Secondary)
                            }
                        }
                        if (versions.isNotEmpty()) {
                            item {
                                SettingsCard(theme) {
                                    versions.forEachIndexed { index, v ->
                                        SettingItem(
                                            "גיבוי מ-${fmt.format(Date(v.createdAt))}",
                                            "${(v.size + 1023) / 1024} KB · לחץ לשחזור. רק מה שחסר יתווסף",
                                            FutureIcons.History,
                                            theme,
                                        ) { restore(v.version) }
                                        if (index < versions.lastIndex) SettingDivider(theme)
                                    }
                                }
                            }
                        }
                    }
                }
                item {
                    Text(
                        "הגיבוי מוצפן בטלפון לפני שהוא יוצא. השרת שומר רק קובץ נעול ושלוש גרסאות אחרונות. פתקים ומשימות עוד לא נכללים.",
                        color = theme.textColor.copy(alpha = 0.5f),
                        fontSize = FutureTypography.label,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                    )
                }
            }
        }
    }
}
