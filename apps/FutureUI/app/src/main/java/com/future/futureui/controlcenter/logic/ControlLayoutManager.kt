package com.future.futureui.controlcenter.logic

import com.future.sharednav.icons.FutureIcons

import com.future.sharednav.i18n.tr

import android.content.Context
import android.content.SharedPreferences

class ControlLayoutManager(context: Context) {
    private val prefs: SharedPreferences = context.getSharedPreferences("control_center_layout", Context.MODE_PRIVATE)

    val allAvailableControls = listOf(
        ControlInfo("wifi", "Wi-Fi", FutureIcons.Wifi),
        ControlInfo("bluetooth", "Bluetooth", FutureIcons.Bluetooth),
        ControlInfo("flashlight", tr("פנס"), FutureIcons.FlashlightOn),
        ControlInfo("airplane", tr("מצב טיסה"), FutureIcons.AirplanemodeActive),
        ControlInfo("data", tr("נתונים"), FutureIcons.SignalCellularAlt),
        ControlInfo("dnd", tr("נא לא להפריע"), FutureIcons.DoNotDisturbOn),
        ControlInfo("location", tr("מיקום"), FutureIcons.LocationOn),
        ControlInfo("rotation", tr("סיבוב"), FutureIcons.ScreenRotation),
        ControlInfo("battery", tr("סוללה"), FutureIcons.BatterySaver),
        ControlInfo("night", tr("לילה"), FutureIcons.Nightlight),
        ControlInfo("settings", tr("הגדרות"), FutureIcons.Settings),
        ControlInfo("camera", tr("מצלמה"), FutureIcons.Camera),
        ControlInfo("search", tr("חיפוש"), FutureIcons.Search),
        ControlInfo("music", tr("מוזיקה"), FutureIcons.MusicNote),
        ControlInfo("account", tr("חשבון"), FutureIcons.Person),
        ControlInfo("calendar", tr("יומן"), FutureIcons.CalendarToday),
        ControlInfo("security", tr("אבטחה"), FutureIcons.Security),
        ControlInfo("predictive_text", tr("ניבוי טקסט"), FutureIcons.Spellcheck)
    )

    private val defaultSectionOrder = listOf("toggles", "media", "grid", "sliders", "bottom_toggles")

    /** פקדי הרשת (מתוך GridCatalog) - ריקה כברירת מחדל. הפריסה הישנה ("layout_ids",
     *  מתוך allAvailableControls) נמחקת בשמירה הראשונה. */
    fun getActiveLayout(): List<String> {
        val saved = prefs.getString("grid_ids", null) ?: return emptyList()
        return saved.split(",").filter { GridCatalog.get(it) != null }.distinct().take(GridCatalog.MAX_CONTROLS)
    }

    fun saveLayout(ids: List<String>) {
        prefs.edit().putString("grid_ids", ids.joinToString(",")).remove("layout_ids").apply()
    }

    /** גרסה קודמת (2c8a22f) שמרה "pills" במקום שתי שורות הגלולות - מחזירים אותן. */
    fun getSectionOrder(): List<String> {
        val saved = prefs.getString("section_order", null)?.split(",") ?: return defaultSectionOrder
        val migrated = saved.map { if (it == "pills") "toggles" else it }.distinct().toMutableList()
        if ("toggles" !in migrated) migrated.add(0, "toggles")
        if ("bottom_toggles" !in migrated) migrated.add("bottom_toggles")
        return migrated
    }

    fun saveSectionOrder(order: List<String>) {
        prefs.edit().putString("section_order", order.joinToString(",")).apply()
    }

    fun getTopToggleIds(): List<String> {
        val saved = prefs.getString("top_toggle_ids", "wifi,bluetooth")
        // בלי מזהים ריקים או כאלה שכבר לא קיימים (SU-29)
        return saved?.split(",")?.filter { getControlById(it) != null }?.distinct()?.takeIf { it.isNotEmpty() }
            ?: listOf("wifi", "bluetooth")
    }

    fun saveTopToggleIds(ids: List<String>) {
        prefs.edit().putString("top_toggle_ids", ids.joinToString(",")).apply()
    }

    fun getBottomToggleIds(): List<String> {
        val saved = prefs.getString("bottom_toggle_ids", "airplane,dnd")
        return saved?.split(",")?.filter { getControlById(it) != null }?.distinct()?.takeIf { it.isNotEmpty() }
            ?: listOf("airplane", "dnd")
    }

    fun saveBottomToggleIds(ids: List<String>) {
        prefs.edit().putString("bottom_toggle_ids", ids.joinToString(",")).apply()
    }

    fun getControlById(id: String): ControlInfo? {
        return allAvailableControls.find { it.id == id }
    }
}
