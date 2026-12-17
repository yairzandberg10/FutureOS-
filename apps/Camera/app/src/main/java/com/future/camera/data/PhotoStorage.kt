package com.future.camera.data

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.core.content.ContextCompat
import java.text.SimpleDateFormat
import java.util.Locale

/**
 * שמירת תמונה שצולמה ל-MediaStore (DCIM/Camera) - ללא צורך בהרשאת
 * אחסון מפורשת כי אנחנו רק כותבים לפריט שאנחנו עצמנו יצרנו (Scoped Storage,
 * minSdk 31 תמיד תחת המדיניות הזו).
 */
object PhotoStorage {
    // עיבוד התמונה (פענוח, סיבוב, פילטר, JPEG) - מחוץ ל-thread הראשי.
    private val worker = java.util.concurrent.Executors.newSingleThreadExecutor()

    fun capture(
        context: Context,
        imageCapture: ImageCapture,
        onSaved: (Uri) -> Unit,
        onError: (Exception) -> Unit
    ) {
        val name = newPhotoName()
        val contentValues = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
            put(MediaStore.MediaColumns.RELATIVE_PATH, CAMERA_DIR)
        }
        val outputOptions = ImageCapture.OutputFileOptions.Builder(
            context.contentResolver,
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            contentValues
        ).build()

        imageCapture.takePicture(
            outputOptions,
            ContextCompat.getMainExecutor(context),
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                    // בלי URI ה-callback לא היה נקרא, ומצב הרצף נתקע על "עסוק".
                    val uri = output.savedUri
                    if (uri != null) onSaved(uri)
                    else onError(ImageCaptureException(ImageCapture.ERROR_UNKNOWN, "no saved uri", null))
                }

                override fun onError(exception: ImageCaptureException) {
                    onError(exception)
                }
            }
        )
    }

    /**
     * צילום לזיכרון, עיבוד (סיבוב לפי החיישן, חיתוך ריבועי, פילטר) ושמירה
     * כ-JPEG. איטי מעט מהשמירה הישירה, ולכן משמש רק כשיש מה לעבד.
     */
    fun captureProcessed(
        context: Context,
        imageCapture: ImageCapture,
        square: Boolean,
        matrix: android.graphics.ColorMatrix?,
        onSaved: (Uri) -> Unit,
        onError: (Exception) -> Unit,
    ) {
        val main = ContextCompat.getMainExecutor(context)
        imageCapture.takePicture(worker, object : ImageCapture.OnImageCapturedCallback() {
            override fun onCaptureSuccess(image: androidx.camera.core.ImageProxy) {
                try {
                    val rotation = image.imageInfo.rotationDegrees
                    val src = image.toBitmap()
                    image.close()
                    // סיבוב וחיתוך בפעולה אחת (CropMath): בלי ביטמפ מלא מסובב באמצע.
                    // כל ביטמפ ביניים משוחרר מיד - בזיכרון לכל היותר שניים בבת אחת.
                    val m = if (rotation != 0) android.graphics.Matrix().apply { postRotate(rotation.toFloat()) } else null
                    val rect = if (square) CropMath.squareSourceRect(src.width, src.height, rotation) else null
                    var bmp = when {
                        rect != null -> android.graphics.Bitmap.createBitmap(src, rect[0], rect[1], rect[2], rect[3], m, m != null)
                        m != null -> android.graphics.Bitmap.createBitmap(src, 0, 0, src.width, src.height, m, true)
                        else -> src
                    }
                    if (bmp !== src) src.recycle()
                    if (square && rect == null) {
                        // סיבוב שאינו כפולה של 90 (לא אמור לקרות) - הדרך הישנה.
                        val side = minOf(bmp.width, bmp.height)
                        val cropped = android.graphics.Bitmap.createBitmap(bmp, (bmp.width - side) / 2, (bmp.height - side) / 2, side, side)
                        if (cropped !== bmp) bmp.recycle()
                        bmp = cropped
                    }
                    if (matrix != null) {
                        val filtered = com.future.camera.data.CameraFilter.apply(bmp, matrix)
                        if (filtered !== bmp) bmp.recycle()
                        bmp = filtered
                    }
                    val uri = try { saveJpeg(context, bmp) } finally { bmp.recycle() }
                    main.execute { if (uri != null) onSaved(uri) else onError(IllegalStateException("save failed")) }
                } catch (e: Throwable) {
                    // OutOfMemoryError לא Exception: בלי לתפוס אותו onError לא נקרא, ו-busy נתקע במצב רצף
                    runCatching { image.close() }
                    main.execute { onError(e as? Exception ?: IllegalStateException("capture failed", e)) }
                }
            }

            override fun onError(exception: ImageCaptureException) {
                main.execute { onError(exception) }
            }
        })
    }

    // CAM-29: שם הקובץ נבנה במקום אחד, גם לצילום רגיל וגם למעובד
    private fun newPhotoName(): String =
        "IMG_" + SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(System.currentTimeMillis())

    private fun saveJpeg(context: Context, bmp: android.graphics.Bitmap): Uri? {
        val name = newPhotoName()
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
            put(MediaStore.MediaColumns.RELATIVE_PATH, CAMERA_DIR)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val resolver = context.contentResolver
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return null
        return try {
            // בלי stream (או כשהכתיבה נכשלה) אסור לדווח "נשמר" על קובץ ריק
            val written = resolver.openOutputStream(uri)?.use {
                bmp.compress(android.graphics.Bitmap.CompressFormat.JPEG, 92, it)
            } == true
            if (!written) {
                resolver.delete(uri, null, null)
                return null
            }
            // CAM-36: אם שחרור IS_PENDING נכשל הקובץ נשאר "בתהליך" - מוחקים ולא מדווחים "נשמר"
            val rows = resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
            if (rows <= 0) {
                resolver.delete(uri, null, null)
                return null
            }
            uri
        } catch (e: Exception) {
            resolver.delete(uri, null, null)
            null
        }
    }
}
