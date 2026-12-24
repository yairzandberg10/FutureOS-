package com.future.assistant.data

/**
 * האפליקציות שמותר לפתוח בקול: אותה רשימה כמו DefaultApps במסך הבית. בלי זה "תפתח דפדפן"
 * או "תפתח הגדרות" פתחו אפליקציות מערכת שמסך הבית מסתיר בכוונה.
 */
object AllowedApps {
    private val PACKAGES = setOf(
        "com.future.settings", "com.future.dialer", "com.future.messages", "com.future.notes", "com.future.tasks",
        "com.future.bluetooth", "com.future.calendar", "com.future.contact", "com.future.files", "com.future.keyboard",
        "com.future.gallery", "com.future.music", "com.future.sfarim", "com.future.tools", "com.future.guide",
        "com.future.fitness", "com.future.navigation", "com.future.calculator", "com.future.clock", "com.future.camera",
        "com.future.remote", "com.future.assistant", "com.future.flashlight", "com.future.translate", "com.future.recorder",
        // פיקוד העורף
        "com.alert.meserhadash",
    )

    /** כמו DeveloperApps במסך הבית: מוצגות רק במצב מפתח. */
    private val DEVELOPER_ONLY = setOf("com.future.terminal", "com.future.futureui")

    fun isAllowed(packageName: String, developerMode: Boolean): Boolean =
        packageName in PACKAGES || (developerMode && packageName in DEVELOPER_ONLY)
}
