package com.future.futureui.lockscreen

/**
 * חייגן החירום של אנדרואיד (שירות הטלפוניה). הוא מחייג רק למספרי חירום, ולכן מותר לו
 * לעלות גם כשהטלפון נעול. כל מסך אחר של אותה חבילה (הגדרות רשת, כרטיס SIM) נשאר חסום.
 */
internal object EmergencyWindow {
    /** הפעולה של אנדרואיד 10 ומעלה, ואחריה הישנה (יצרנים שהשאירו אותה). */
    val DIAL_ACTIONS = listOf("android.intent.action.DIAL_EMERGENCY", "com.android.phone.EmergencyDialer.DIAL")
    const val PHONE_PACKAGE = "com.android.phone"

    /** מסכי שיחה של המערכת, מותרים רק בזמן שיחה. */
    val CALL_UI_PACKAGES = setOf("com.android.server.telecom", "com.android.dialer", "com.android.incallui")

    /** המסך עצמו - רק הוא מפנה את מסך הנעילה. */
    fun isEmergencyDialer(pkg: String?, cls: String?): Boolean =
        pkg == PHONE_PACKAGE && cls?.substringAfterLast('.')?.startsWith("EmergencyDialer") == true

    /** מותר להישאר מעל הנעילה: המסך, או דיאלוג שלו (מחלקה של הפלטפורמה, לא Activity אחר של החבילה). */
    fun mayStay(pkg: String?, cls: String?): Boolean =
        isEmergencyDialer(pkg, cls) || (pkg == PHONE_PACKAGE && cls?.startsWith("android.app.") == true)
}
