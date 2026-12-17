package com.future.tools.ui

import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import java.util.concurrent.Executors

/**
 * תצוגת מצלמה חיה (preview) עם ניתוח פריים-אחר-פריים דרך CameraX, משותפת בין
 * סורק הקודים (QR/ברקוד) לסורק הטקסט (OCR) - שני הכלים היחידים שבפועל צריכים
 * גישה חיה למצלמה, לא רק צילום בודד. onFrame אחראי לסגור כל ImageProxy
 * (proxy.close()) כשסיים לעבד אותו, אחרת הניתוח הבא ננעל.
 */
@Composable
fun CameraAnalyzerView(modifier: Modifier = Modifier, onFrame: (ImageProxy) -> Unit) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val currentOnFrame by rememberUpdatedState(onFrame)
    // המצלמה נקשרת לחיים של ה-Activity, לא של המסך: בלי unbind ביציאה מהמסך היא ממשיכה לרוץ
    val boundProvider = remember { arrayOfNulls<ProcessCameraProvider>(1) }
    val boundAnalysis = remember { arrayOfNulls<ImageAnalysis>(1) }
    // הפריימים מגיעים ל-thread רקע ייעודי ולא ל-main thread - כך הניתוח לא
    // מתחרה בציור ובמקשים. (המאזינים של ML Kit עדיין חוזרים ל-main.)
    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }
    DisposableEffect(Unit) {
        onDispose {
            runCatching { boundAnalysis[0]?.clearAnalyzer() }
            runCatching { boundProvider[0]?.unbindAll() }
            analysisExecutor.shutdown()
        }
    }

    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            val previewView = PreviewView(ctx)
            val cameraProviderFuture = ProcessCameraProvider.getInstance(ctx)
            cameraProviderFuture.addListener({
                // המסך כבר נסגר לפני שהמצלמה הייתה מוכנה - לא קושרים אותה.
                if (analysisExecutor.isShutdown) return@addListener
                val cameraProvider = cameraProviderFuture.get()
                boundProvider[0] = cameraProvider
                val preview = Preview.Builder().build().also {
                    it.surfaceProvider = previewView.surfaceProvider
                }
                val analysis = ImageAnalysis.Builder()
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()
                    .also { imageAnalysis ->
                        imageAnalysis.setAnalyzer(analysisExecutor) { proxy ->
                            currentOnFrame(proxy)
                        }
                        boundAnalysis[0] = imageAnalysis
                    }
                try {
                    cameraProvider.unbindAll()
                    cameraProvider.bindToLifecycle(lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis)
                } catch (e: Exception) {
                    // אין מצלמה אחורית זמינה - התצוגה תישאר ריקה
                }
            }, ContextCompat.getMainExecutor(ctx))
            previewView
        }
    )
}
