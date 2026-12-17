package com.future.gallery.logic

import com.future.gallery.data.SortOption
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GalleryLogicTest {

    private data class Pic(val name: String, val date: Long = 0, val size: Long = 0, val bucket: String = "")

    private fun sort(option: SortOption, vararg pics: Pic): List<String> =
        GalleryLogic.sortMedia(pics.toList(), option, date = { it.date }, name = { it.name }, size = { it.size }).map { it.name }

    // ---- מיון ----

    @Test
    fun naturalCompareEdgeCases() {
        assertEquals(0, GalleryLogic.naturalCompare("", ""))
        assertTrue(GalleryLogic.naturalCompare("", "a") < 0)
        assertTrue(GalleryLogic.naturalCompare("a", "a1") < 0)
        assertTrue(GalleryLogic.naturalCompare("IMG_9", "IMG_10") < 0)
        assertTrue(GalleryLogic.naturalCompare("IMG_100", "IMG_99") > 0)
        assertTrue(GalleryLogic.naturalCompare("x01a", "x1b") < 0)
        // מספר ארוך מ-Long לא קורס
        assertTrue(GalleryLogic.naturalCompare("a99999999999999999999", "a100000000000000000000") < 0)
    }

    @Test
    fun naturalCompareHebrewNames() {
        assertTrue(GalleryLogic.naturalCompare("תמונה 2", "תמונה 10") < 0)
        assertTrue(GalleryLogic.naturalCompare("אלבום", "בית") < 0)
    }

    @Test
    fun sortByDate() {
        assertEquals(listOf("c", "b", "a"), sort(SortOption.DATE_NEWEST, Pic("a", date = 1), Pic("c", date = 3), Pic("b", date = 2)))
        assertEquals(listOf("a", "b", "c"), sort(SortOption.DATE_OLDEST, Pic("c", date = 3), Pic("a", date = 1), Pic("b", date = 2)))
    }

    @Test
    fun sortByNameNatural() {
        val pics = arrayOf(Pic("IMG_10.jpg"), Pic("img_2.jpg"), Pic("IMG_1.jpg"))
        assertEquals(listOf("IMG_1.jpg", "img_2.jpg", "IMG_10.jpg"), sort(SortOption.NAME_AZ, *pics))
        assertEquals(listOf("IMG_10.jpg", "img_2.jpg", "IMG_1.jpg"), sort(SortOption.NAME_ZA, *pics))
    }

    @Test
    fun sortBySize() {
        assertEquals(listOf("big", "mid", "small"), sort(SortOption.SIZE_LARGEST, Pic("small", size = 1), Pic("big", size = 100), Pic("mid", size = 10)))
        assertEquals(listOf("small", "mid", "big"), sort(SortOption.SIZE_SMALLEST, Pic("big", size = 100), Pic("small", size = 1), Pic("mid", size = 10)))
    }

    @Test
    fun sortEmptyList() {
        for (option in SortOption.values()) assertEquals(emptyList<String>(), sort(option))
    }

    // ---- אלבומים ----

    @Test
    fun albumsGroupedByBucketBiggestFirstWithoutBlank() {
        val pics = listOf(
            Pic("1", bucket = "cam"), Pic("2", bucket = "shots"), Pic("3", bucket = "cam"),
            Pic("4", bucket = ""), Pic("5", bucket = "  "), Pic("6", bucket = "wa"),
        )
        val albums = GalleryLogic.groupAlbums(pics) { it.bucket }
        assertEquals(listOf("cam", "shots", "wa"), albums.map { it.bucketId })
        // הכריכה היא הראשונה ברשימה (החדשה ביותר)
        assertEquals("1", albums.first().items.first().name)
        assertEquals(2, albums.first().items.size)
    }

    @Test
    fun albumsOfEmptyList() {
        assertTrue(GalleryLogic.groupAlbums(emptyList<Pic>()) { it.bucket }.isEmpty())
    }

    @Test
    fun duplicateAlbumNamesShowPath() {
        assertEquals(setOf("Camera"), GalleryLogic.duplicateNames(listOf("Camera", "WhatsApp", "Camera")))
        assertTrue(GalleryLogic.duplicateNames(listOf("a", "b")).isEmpty())
        assertEquals("Camera · DCIM/Camera", GalleryLogic.albumLabel("Camera", "DCIM/Camera/", showPath = true))
        assertEquals("Camera", GalleryLogic.albumLabel("Camera", "DCIM/Camera/", showPath = false))
        assertEquals("Camera", GalleryLogic.albumLabel("Camera", "", showPath = true))
    }

    // ---- צפייה ----

    @Test
    fun zoomIsClampedAndSnapsToOne() {
        assertEquals(1f, GalleryLogic.clampZoom(0.5f), 0f)
        assertEquals(1f, GalleryLogic.clampZoom(1.0005f), 0f)
        assertEquals(2f, GalleryLogic.clampZoom(2f), 0f)
        assertEquals(GalleryLogic.ZOOM_MAX, GalleryLogic.clampZoom(100f), 0f)
        // זום פנימה ואז החוצה באותו מספר צעדים חוזר ל-1
        var z = 1f
        repeat(4) { z = GalleryLogic.clampZoom(z * GalleryLogic.ZOOM_STEP) }
        repeat(4) { z = GalleryLogic.clampZoom(z / GalleryLogic.ZOOM_STEP) }
        assertEquals(1f, z, 0f)
    }

    @Test
    fun okCyclesZoomPresets() {
        assertEquals(2f, GalleryLogic.nextZoomPreset(1f), 0f)
        assertEquals(4f, GalleryLogic.nextZoomPreset(2f), 0f)
        assertEquals(1f, GalleryLogic.nextZoomPreset(4f), 0f)
        assertEquals(4f, GalleryLogic.nextZoomPreset(3.05f), 0f)
        assertEquals(1f, GalleryLogic.nextZoomPreset(8f), 0f)
    }

    @Test
    fun panStaysInsideTheImage() {
        // 400px מוצגים בזום 2: אפשר להזיז עד 200 לכל צד
        assertEquals(200f, GalleryLogic.maxPan(400f, 2f), 0f)
        assertEquals(200f, GalleryLogic.clampPan(999f, 400f, 2f), 0f)
        assertEquals(-200f, GalleryLogic.clampPan(-999f, 400f, 2f), 0f)
        assertEquals(50f, GalleryLogic.clampPan(50f, 400f, 2f), 0f)
        assertEquals(0f, GalleryLogic.clampPan(50f, 400f, 1f), 0f)
        // זום קטן מ-1 לא זורק חריגה (טווח הפוך)
        assertEquals(0f, GalleryLogic.clampPan(50f, 400f, 0.5f), 0f)
    }

    @Test
    fun fitSizeKeepsAspect() {
        // תמונה רחבה במסך 640x960: הרוחב מלא
        assertEquals(640f to 320f, GalleryLogic.fitSize(2000, 1000, 640, 960))
        // תמונה גבוהה: הגובה מלא
        assertEquals(480f to 960f, GalleryLogic.fitSize(1000, 2000, 640, 960))
        // בלי תמונה או בלי מסגרת
        assertEquals(640f to 960f, GalleryLogic.fitSize(0, 0, 640, 960))
        assertEquals(0f to 0f, GalleryLogic.fitSize(100, 100, 0, 0))
    }

    @Test
    fun navigationStopsAtEdgesAndWhileZoomed() {
        assertEquals(1, GalleryLogic.navigateIndex(0, 1, 3, zoomed = false))
        assertEquals(1, GalleryLogic.navigateIndex(2, -1, 3, zoomed = false))
        assertNull(GalleryLogic.navigateIndex(2, 1, 3, zoomed = false))
        assertNull(GalleryLogic.navigateIndex(0, -1, 3, zoomed = false))
        assertNull(GalleryLogic.navigateIndex(1, 1, 3, zoomed = true))
        assertNull(GalleryLogic.navigateIndex(-1, 1, 3, zoomed = false))
        assertNull(GalleryLogic.navigateIndex(0, 1, 0, zoomed = false))
    }

    @Test
    fun positionLabel() {
        assertEquals("⁦3 / 20⁩", GalleryLogic.positionLabel(2, 20))
        assertNull(GalleryLogic.positionLabel(0, 1))
        assertNull(GalleryLogic.positionLabel(-1, 5))
    }

    // ---- עורך ----

    @Test
    fun rotationStaysInRange() {
        assertEquals(270, GalleryLogic.rotate(0, -90))
        assertEquals(0, GalleryLogic.rotate(270, 90))
        assertEquals(90, GalleryLogic.rotate(270, 180))
        assertEquals(180, GalleryLogic.rotate(-180, 0))
        var r = 0
        repeat(4) { r = GalleryLogic.rotate(r, 90) }
        assertEquals(0, r)
    }

    @Test
    fun cropZoomStepsReturnExactlyToOne() {
        var z = 1f
        repeat(15) { z = GalleryLogic.stepCropZoom(z, 0.1f) }
        assertEquals(2.5f, z, 0f)
        repeat(15) { z = GalleryLogic.stepCropZoom(z, -0.1f) }
        assertEquals(1f, z, 0f)
        assertEquals(4f, GalleryLogic.stepCropZoom(3.95f, 0.1f), 0f)
        assertEquals(1f, GalleryLogic.stepCropZoom(1f, -0.1f), 0f)
    }

    @Test
    fun cropBoxFreeIsWholeImage() {
        assertEquals(GalleryLogic.CropBox(0f, 0f, 4000f, 3000f), GalleryLogic.cropBox(4000f, 3000f, null, 1f, 0.5f, 0.5f))
    }

    @Test
    fun cropBoxSquareIsCentered() {
        val b = GalleryLogic.cropBox(4000f, 3000f, 1f, 1f, 0.5f, 0.5f)
        assertEquals(GalleryLogic.CropBox(500f, 0f, 3500f, 3000f), b)
        assertEquals(b.width, b.height, 0f)
    }

    @Test
    fun cropBoxStaysInsideWhenCenterAtEdge() {
        val b = GalleryLogic.cropBox(1000f, 1000f, 1f, 2f, 0f, 1f)
        assertEquals(GalleryLogic.CropBox(0f, 500f, 500f, 1000f), b)
    }

    @Test
    fun cropBoxWideRatioOnTallImage() {
        // 16:9 על תמונה 900x1600: כל הרוחב, גובה 506.25
        val b = GalleryLogic.cropBox(900f, 1600f, 16f / 9f, 1f, 0.5f, 0.5f)
        assertEquals(900f, b.width, 0.01f)
        assertEquals(506.25f, b.height, 0.01f)
        assertEquals(546.875f, b.top, 0.01f)
    }

    @Test
    fun editedBaseName() {
        assertEquals("IMG_1", GalleryLogic.editedBaseName("IMG_1.jpg"))
        assertEquals("a.b", GalleryLogic.editedBaseName("a.b.png"))
        assertEquals("photo", GalleryLogic.editedBaseName("photo"))
        assertEquals("IMG", GalleryLogic.editedBaseName(".jpg"))
        assertEquals("IMG", GalleryLogic.editedBaseName(""))
    }

    @Test fun decodeTargetSizeKeepsOldMathAndCaps() {
        // אותו חישוב שהיה בקוד הצפייה (2560)
        assertEquals(2560 to 1920, GalleryLogic.decodeTargetSize(4000, 3000, 2560))
        assertEquals(1280 to 960, GalleryLogic.decodeTargetSize(4000, 3000, 1280))
        assertEquals(960 to 1280, GalleryLogic.decodeTargetSize(3000, 4000, 1280))
        assertEquals(null, GalleryLogic.decodeTargetSize(1000, 800, 1280))
        assertEquals(null, GalleryLogic.decodeTargetSize(0, 0, 1280))
        assertEquals(1280 to 1, GalleryLogic.decodeTargetSize(10000, 2, 1280))
    }

    @Test fun zoomDecodeOnlyWhenZoomedAndLarge() {
        assertEquals(false, GalleryLogic.needsZoomDecode(1f, 4000, 3000))
        assertEquals(true, GalleryLogic.needsZoomDecode(1.5f, 4000, 3000))
        assertEquals(false, GalleryLogic.needsZoomDecode(4f, 1200, 900))
    }
}
