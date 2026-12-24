package com.future.tools.ui

import com.future.sharednav.i18n.tr
import com.future.sharednav.components.FutureButton
import com.future.sharednav.components.FutureButtonVariant
import com.future.sharednav.theme.subtleTextColor
import com.future.sharednav.theme.mutedTextColor

import com.future.sharednav.theme.FutureTypography
import com.future.sharednav.theme.FutureShapes
import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.camera.core.ExperimentalGetImage
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.future.sharednav.theme.FutureTheme
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.common.InputImage

@OptIn(ExperimentalGetImage::class)
@Composable
fun QrScannerScreen(theme: FutureTheme, onBack: () -> Unit) {
    val context = LocalContext.current
    val hasPermission by rememberRuntimePermission(Manifest.permission.CAMERA)
    val scanner = remember { BarcodeScanning.getClient() }
    var scannedValue by remember { mutableStateOf<String?>(null) }
    var isProcessing by remember { mutableStateOf(false) }

    DisposableEffect(Unit) { onDispose { scanner.close() } }

    CompositionLocalProvider(LocalLayoutDirection provides com.future.sharednav.i18n.Tr.layoutDirection) {
        Box(modifier = Modifier.fillMaxSize().background(theme.backgroundColor)) {
            Column(modifier = Modifier.fillMaxSize()) {
                ToolsHeader(title = tr("סורק קודים"), theme = theme, onBack = onBack)

                if (!hasPermission) {
                    Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Text(tr("נדרשת הרשאת מצלמה כדי לסרוק קודים"), color = theme.mutedTextColor, fontSize = FutureTypography.body, modifier = Modifier.padding(horizontal = 32.dp))
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(16.dp)
                            .clip(FutureShapes.xl)
                    ) {
                        if (scannedValue == null) {
                            CameraAnalyzerView(modifier = Modifier.fillMaxSize()) { proxy ->
                                val mediaImage = proxy.image
                                if (mediaImage != null && !isProcessing) {
                                    isProcessing = true
                                    val image = InputImage.fromMediaImage(mediaImage, proxy.imageInfo.rotationDegrees)
                                    scanner.process(image)
                                        .addOnSuccessListener { barcodes ->
                                            val value = barcodes.firstOrNull { !it.rawValue.isNullOrBlank() }?.rawValue
                                            if (value != null) scannedValue = value
                                        }
                                        .addOnCompleteListener {
                                            isProcessing = false
                                            proxy.close()
                                        }
                                } else {
                                    proxy.close()
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .align(Alignment.Center)
                                    .size(200.dp)
                                    .border(width = 2.dp, color = theme.accentColor.copy(alpha = 0.7f), shape = FutureShapes.lg)
                            )
                        } else {
                            QrResultView(value = scannedValue!!, theme = theme, onScanAgain = { scannedValue = null })
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun QrResultView(value: String, theme: FutureTheme, onScanAgain: () -> Unit) {
    val context = LocalContext.current
    val isUrl = value.startsWith("http://") || value.startsWith("https://")
    // פוקוס התחלתי על "העתק" - הכפתור הראשון אחרי הסריקה, כדי ש-OK לא יפתח קישור בטעות
    val copyFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { copyFocus.requestFocus() } }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(theme.surfaceColor)
            .padding(20.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(tr("נסרק בהצלחה"), color = theme.accentColor, fontSize = FutureTypography.body, fontWeight = FontWeight.Bold)
        Spacer(modifier = Modifier.height(8.dp))
        // טקסט ארוך (כתובת/vCard/WiFi) לא דוחף את הכפתורים מחוץ למסך - נחתך, והכפתורים נשארים
        Text(
            value,
            color = theme.textColor,
            fontSize = FutureTypography.title,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            maxLines = 5,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
        )
        if (isUrl) {
            // הדומיין מוצג לפני פתיחת הקישור, כדי לדעת לאן הוא מוביל
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                "אתר: ⁦${Uri.parse(value).host.orEmpty()}⁩",
                color = theme.mutedTextColor,
                fontSize = FutureTypography.caption,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            )
        }
        Spacer(modifier = Modifier.height(20.dp))

        QrActionButton(tr("העתק"), theme = theme, focusRequester = copyFocus) {
            val clipboard = context.getSystemService(ClipboardManager::class.java)
            clipboard.setPrimaryClip(ClipData.newPlainText("qr", value))
            Toast.makeText(context, tr("הועתק"), Toast.LENGTH_SHORT).show()
        }
        Spacer(modifier = Modifier.height(10.dp))
        // בטלפון שנמכר אין דפדפן: הכתובת מוצגת ואפשר להעתיק אותה, אבל לא לפתוח
        if (isUrl && !com.future.tools.logic.SoldPhone.isLocked()) {
            QrActionButton(tr("פתח קישור"), theme = theme) {
                try {
                    // BROWSABLE: קישור מקוד QR זר נפתח רק במה שמוכן לקבל קישורים מהרשת,
                    // לא בכל Activity שבמקרה רשום לסכמה.
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(value)).addCategory(Intent.CATEGORY_BROWSABLE))
                } catch (e: Exception) {
                    android.util.Log.w("QrScannerScreen", "QrResultView failed", e)
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
        }
        QrActionButton(tr("סרוק שוב"), theme = theme, isPrimary = false, onClick = onScanAgain)
    }
}

@Composable
private fun QrActionButton(
    label: String,
    theme: FutureTheme,
    isPrimary: Boolean = true,
    focusRequester: FocusRequester? = null,
    onClick: () -> Unit,
) {
    FutureButton(
        label, theme, onClick, Modifier.fillMaxWidth(0.8f),
        variant = if (isPrimary) FutureButtonVariant.Primary else FutureButtonVariant.Secondary,
        focusRequester = focusRequester,
    )
}
