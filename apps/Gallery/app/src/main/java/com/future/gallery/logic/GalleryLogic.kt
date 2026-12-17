package com.future.gallery.logic

import com.future.gallery.data.SortOption
import kotlin.math.roundToInt

/**
 * לוגיקה טהורה של הגלריה (בלי Compose ובלי android.*): מיון, אלבומים, זום
 * וניווט בצפייה, וחישובי העורך. המסכים, MainActivity ו-ImageEditor קוראים לכאן.
 */
object GalleryLogic {

    // ---- מיון ----

    /**
     * השוואת שמות "טבעית": רצפי ספרות מושוונים כמספרים, כך ש-IMG_2 לפני IMG_10.
     * בלי זה המיון הלקסיקוגרפי שם 10 לפני 2. בלי תלות באותיות גדולות.
     */
    fun naturalCompare(a: String, b: String): Int {
        var i = 0
        var j = 0
        while (i < a.length && j < b.length) {
            if (a[i].isDigit() && b[j].isDigit()) {
                val startA = i
                while (i < a.length && a[i].isDigit()) i++
                val startB = j
                while (j < b.length && b[j].isDigit()) j++
                val numA = a.substring(startA, i).trimStart('0')
                val numB = b.substring(startB, j).trimStart('0')
                if (numA.length != numB.length) return numA.length.compareTo(numB.length)
                val byValue = numA.compareTo(numB)
                if (byValue != 0) return byValue
            } else {
                val charA = a[i].lowercaseChar()
                val charB = b[j].lowercaseChar()
                if (charA != charB) return charA.compareTo(charB)
                i++
                j++
            }
        }
        return (a.length - i).compareTo(b.length - j)
    }

    fun <T> sortMedia(
        items: List<T>,
        option: SortOption,
        date: (T) -> Long,
        name: (T) -> String,
        size: (T) -> Long,
    ): List<T> = when (option) {
        SortOption.DATE_NEWEST -> items.sortedByDescending(date)
        SortOption.DATE_OLDEST -> items.sortedBy(date)
        SortOption.NAME_AZ -> items.sortedWith { a, b -> naturalCompare(name(a), name(b)) }
        SortOption.NAME_ZA -> items.sortedWith { a, b -> naturalCompare(name(b), name(a)) }
        SortOption.SIZE_LARGEST -> items.sortedByDescending(size)
        SortOption.SIZE_SMALLEST -> items.sortedBy(size)
    }

    // ---- אלבומים ----

    /** אלבום = כל התמונות עם אותו bucketId; הראשונה (החדשה ביותר) היא הכריכה. */
    data class AlbumGroup<T>(val bucketId: String, val items: List<T>)

    /** קיבוץ לאלבומים: בלי bucket ריק, הגדול ראשון (בשוויון - לפי סדר ההופעה). */
    fun <T> groupAlbums(items: List<T>, bucketId: (T) -> String): List<AlbumGroup<T>> =
        items.groupBy(bucketId)
            .filterKeys { it.isNotBlank() }
            .map { (id, its) -> AlbumGroup(id, its) }
            .sortedByDescending { it.items.size }

    /** שמות אלבום שחוזרים (למשל שני "Camera") - אצלם מוצג גם הנתיב. */
    fun duplicateNames(names: List<String>): Set<String> =
        names.groupingBy { it }.eachCount().filterValues { it > 1 }.keys

    fun albumLabel(name: String, path: String, showPath: Boolean): String =
        if (showPath && path.isNotBlank()) "$name · ${path.trimEnd('/')}" else name

    // ---- צפייה: זום, הזזה וניווט ----

    const val ZOOM_MAX = 8f
    const val ZOOM_STEP = 1.25f
    val ZOOM_PRESETS = listOf(1f, 2f, 4f)

    /** זום חוקי: 1..ZOOM_MAX, וקרוב ל-1 נצמד ל-1 בדיוק (ואז ההזזה מתאפסת). */
    fun clampZoom(z: Float): Float {
        val c = z.coerceIn(1f, ZOOM_MAX)
        return if (c <= 1.001f) 1f else c
    }

    /** OK בצפייה: הזום הקבוע הבא (1 ← 2 ← 4 ← 1). */
    fun nextZoomPreset(current: Float): Float = ZOOM_PRESETS.firstOrNull { it > current + 0.01f } ?: 1f

    /** כמה אפשר להזיז לכל צד בזום [zoom] כשהתמונה מוצגת בגודל [rendered]. */
    fun maxPan(rendered: Float, zoom: Float): Float = (rendered * (zoom - 1f) / 2f).coerceAtLeast(0f)

    fun clampPan(pan: Float, rendered: Float, zoom: Float): Float {
        val max = maxPan(rendered, zoom)
        return pan.coerceIn(-max, max)
    }

    /** גודל התמונה המוצגת ב-Fit בתוך המסגרת. בלי מידות - המסגרת עצמה. */
    fun fitSize(imageW: Int, imageH: Int, boxW: Int, boxH: Int): Pair<Float, Float> {
        if (imageW <= 0 || imageH <= 0 || boxW == 0 || boxH == 0) return boxW.toFloat() to boxH.toFloat()
        val imageAspect = imageW.toFloat() / imageH.toFloat()
        val boxAspect = boxW.toFloat() / boxH.toFloat()
        return if (imageAspect > boxAspect) boxW.toFloat() to (boxW.toFloat() / imageAspect)
        else (boxH.toFloat() * imageAspect) to boxH.toFloat()
    }

    /** האינדקס של התמונה הבאה/הקודמת, או null (קצה הרשימה, בזום, או תמונה לא ברשימה). */
    fun navigateIndex(currentIndex: Int, delta: Int, size: Int, zoomed: Boolean): Int? {
        if (currentIndex < 0 || zoomed) return null
        val next = currentIndex + delta
        return if (next in 0 until size) next else null
    }

    /** "3 / 20" בבידוד LTR, או null לתמונה יחידה / תמונה שלא ברשימה. */
    fun positionLabel(currentIndex: Int, size: Int): String? =
        if (size > 1 && currentIndex >= 0) "${Char(0x2066)}${currentIndex + 1} / $size${Char(0x2069)}" else null

    // ---- עורך ----

    /** סיבוב ב-[delta] מעלות, תמיד בטווח 0..359. */
    fun rotate(degrees: Int, delta: Int): Int = ((degrees + delta) % 360 + 360) % 360

    /**
     * זום החיתוך בצעדים של 0.1, בין 1 ל-4. מעוגל לעשירית, כדי שזום פנימה והחוצה
     * יחזיר בדיוק 1 (בלי שארית float שמשאירה את התמונה "ערוכה").
     */
    fun stepCropZoom(current: Float, delta: Float): Float =
        (((current + delta) * 10f).roundToInt() / 10f).coerceIn(1f, 4f)

    /** מלבן החיתוך בפיקסלים של התמונה המסובבת. */
    data class CropBox(val left: Float, val top: Float, val right: Float, val bottom: Float) {
        val width: Float get() = right - left
        val height: Float get() = bottom - top
    }

    /**
     * חלון החיתוך: לפי יחס [ratio] (null = כל התמונה), מוקטן פי [zoom], וממורכז
     * סביב [centerX]/[centerY] (יחסי 0..1) בלי לצאת מהתמונה.
     */
    fun cropBox(fullW: Float, fullH: Float, ratio: Float?, zoom: Float, centerX: Float, centerY: Float): CropBox {
        var cropW: Float
        var cropH: Float
        if (ratio == null) {
            cropW = fullW
            cropH = fullH
        } else if (fullW / fullH > ratio) {
            cropH = fullH
            cropW = fullH * ratio
        } else {
            cropW = fullW
            cropH = fullW / ratio
        }
        cropW /= zoom
        cropH /= zoom

        var left = centerX * fullW - cropW / 2f
        var top = centerY * fullH - cropH / 2f
        left = left.coerceIn(0f, (fullW - cropW).coerceAtLeast(0f))
        top = top.coerceIn(0f, (fullH - cropH).coerceAtLeast(0f))
        return CropBox(left, top, (left + cropW).coerceAtMost(fullW), (top + cropH).coerceAtMost(fullH))
    }

    /** שם הבסיס לתמונה ערוכה: השם בלי הסיומת, או "IMG" כשאין שם. */
    fun editedBaseName(displayName: String): String = displayName.substringBeforeLast('.').ifBlank { "IMG" }

    /** פענוח לצפייה רגילה (זום 1x): המסך 640×960, אז 1280 בצלע הארוכה מספיק. */
    const val VIEW_DECODE_MAX = 1280

    /** פענוח לזום: פרטים לזום עד ZOOM_MAX (כמו שהיה תמיד). */
    const val ZOOM_DECODE_MAX = 2560

    /**
     * גודל היעד לפענוח תמונה [w]×[h] כך שהצלע הארוכה לא תעבור [maxDim];
     * null אם התמונה כבר קטנה מספיק (מפענחים בגודל המקורי).
     */
    fun decodeTargetSize(w: Int, h: Int, maxDim: Int): Pair<Int, Int>? {
        if (w <= 0 || h <= 0) return null
        val scale = maxDim.toFloat() / maxOf(w, h)
        if (scale >= 1f) return null
        return (w * scale).toInt().coerceAtLeast(1) to (h * scale).toInt().coerceAtLeast(1)
    }

    /** האם כדאי לפענח שוב ברזולוציית זום: רק כשיש זום והמקור גדול מהפענוח הרגיל. */
    fun needsZoomDecode(zoom: Float, imageW: Int, imageH: Int): Boolean =
        zoom > 1f && maxOf(imageW, imageH) > VIEW_DECODE_MAX
}
