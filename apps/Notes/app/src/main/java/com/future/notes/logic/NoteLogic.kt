package com.future.notes.logic

import com.future.notes.data.Checklist
import com.future.notes.data.ChecklistItem

/**
 * לוגיקה טהורה של הפתקים (בלי Compose ובלי android.*), כדי שתיבדק בבדיקות יחידה.
 * המסכים (EditorScreen / ListScreen), ה-ViewModel ו-VoiceNote קוראים לכאן.
 */
object NoteLogic {

    /** פתק "ריק": אין כותרת, אין תוכן ואין הקלטה. פתק כזה לא נשמר / נמחק ביציאה. */
    fun isEmpty(title: String, content: String, audioPath: String?): Boolean =
        title.isBlank() && content.isBlank() && audioPath == null

    /** תקציר לשורה/כרטיס ברשימה - ברשימת סימון עם ☐/☑, כך שרואים כמה סומן. */
    fun preview(content: String, isChecklist: Boolean): String =
        if (isChecklist) Checklist.display(content) else content

    /** רשימה ← טקסט: שורה לכל פריט, בלי סימון. */
    fun checklistToText(content: String): String =
        Checklist.parse(content).joinToString("\n") { it.text }

    /** טקסט ← רשימה: כל שורה לא-ריקה הופכת לפריט פתוח. */
    fun textToChecklist(content: String): String =
        Checklist.serialize(content.lines().filter { it.isNotBlank() }.map { ChecklistItem(it.trim(), false) })

    fun toggleItem(items: List<ChecklistItem>, index: Int): List<ChecklistItem> =
        items.mapIndexed { i, it -> if (i == index) it.copy(checked = !it.checked) else it }

    fun removeItem(items: List<ChecklistItem>, index: Int): List<ChecklistItem> =
        items.filterIndexed { i, _ -> i != index }

    fun renameItem(items: List<ChecklistItem>, index: Int, text: String): List<ChecklistItem> =
        items.mapIndexed { i, it -> if (i == index) it.copy(text = text.trim()) else it }

    /** פריט חדש בסוף הרשימה; טקסט ריק לא מוסיף כלום (null). */
    fun addItem(items: List<ChecklistItem>, text: String): List<ChecklistItem>? =
        if (text.isBlank()) null else items + ChecklistItem(text.trim(), false)

    /** m:ss להקלטה קולית. זמן שלילי (שעון שזז אחורה) מוצג כ-0:00. */
    fun formatDuration(ms: Long): String {
        val s = ms.coerceAtLeast(0L) / 1000
        return "%d:%02d".format(s / 60, s % 60)
    }

    /**
     * מבריח את התווים המיוחדים של LIKE ב-SQLite (% ו-_), כדי שחיפוש "50%" או "a_b"
     * יחפש את הטקסט עצמו ולא ישמש כתבנית. משמש עם ESCAPE '\' בשאילתה של NoteDao.
     */
    fun escapeLike(query: String): String = buildString(query.length) {
        for (c in query) {
            if (c == '\\' || c == '%' || c == '_') append('\\')
            append(c)
        }
    }
}
