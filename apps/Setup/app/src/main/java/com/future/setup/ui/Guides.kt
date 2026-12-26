package com.future.setup.ui

import com.future.setup.s

/** What the picture beside a step shows. */
sealed interface Shown {
    /** The two phones, and what is on their displays. */
    class Phones(val link: Link = Link.NONE, val old: Display = Display.WALL, val new: Display = Display.WALL) : Shown
    /** The old keypad phone from close, with the menu to look for in it. */
    class Menu(val title: String, val rows: List<String>, val at: Int) : Shown
    /** The SIM card goes from one phone to the other. */
    data object Sim : Shown
}

/** One thing to do on the old phone: a few words, and the picture of it. */
class Step(val text: String, val note: String?, val shown: Shown)

/** A way to bring things from an old phone: its name, what it brings, and what to do on the old phone first. */
class Route(val kind: Kind, val title: String, val note: String, val link: Link, val steps: List<Step>) {
    enum class Kind { APP, APP_CABLE, FILES_CABLE, BLUETOOTH, SIM, CARDS }
}

class Source(val id: String, val title: String, val note: String, val routes: List<Route>)

/**
 * The four kinds of old phones the setup asks about, and only ways that were found to exist on them (apps/Transfer/README.md).
 * The fullest way is first.
 */
object Guides {
    /** What the old phone calls this one. A phone that was in use before the setup keeps the name it has. */
    private var here = PHONE
    private const val PHONE = "Future Phone"
    private fun named(text: String) = text.replace(PHONE, here)

    fun all(name: String = PHONE): List<Source> { here = name; return sources() }

    private fun sources(): List<Source> = listOf(
        Source("android", s("אנדרואיד"), s("כמעט הכול עובר"), listOf(androidApp(), androidAppCable(), bluetooth(androidBluetooth()), androidFiles())),
        Source("iphone", s("אייפון"), s("אנשי קשר, תמונות, יומן וקבצים"), listOf(iphoneApp(), bluetooth(iphoneBluetooth()), iphoneCable())),
        Source("nokia", s("נוקיה"), s("אנשי קשר"), listOf(bluetooth(keypadBluetooth()), sim(), cards(), keypadCable())),
        Source("navi", s("נבי C1"), s("אנשי קשר"), listOf(bluetooth(keypadBluetooth()), cards(), keypadCable())),
    )

    // ---------- with the app ----------

    private fun install(store: String) = Step(s("התקינו בו את Future Transfer"), store, Shown.Phones(old = Display.STORE))

    private fun androidApp() = Route(
        Route.Kind.APP, "Wi-Fi", s("עם האפליקציה. הכול עובר"), Link.WIFI,
        listOf(
            install(s("מ-Google Play")),
            Step(s("פתחו ובחרו מה להעביר"), s("ואשרו את ההרשאות שהיא מבקשת"), Shown.Phones(old = Display.CHOICES)),
        ),
    )

    private fun androidAppCable() = Route(
        Route.Kind.APP_CABLE, s("כבל USB-C"), s("עם האפליקציה. הדרך המהירה"), Link.CABLE, listOf(install(s("מ-Google Play"))),
    )

    private fun iphoneApp() = Route(
        Route.Kind.APP, "Wi-Fi", s("עם האפליקציה לאייפון"), Link.WIFI,
        listOf(
            install(s("מ-App Store")),
            Step(s("פתחו ובחרו מה להעביר"), s("השאירו אותה פתוחה עד הסוף"), Shown.Phones(old = Display.CHOICES)),
        ),
    )

    // ---------- cable only ----------

    private fun androidFiles() = Route(
        Route.Kind.FILES_CABLE, s("רק כבל"), s("תמונות, מוזיקה ומסמכים"), Link.CABLE,
        listOf(Step(s("פתחו את הנעילה שלו"), s("בהתראה על ה-USB בחרו העברת קבצים"), Shown.Phones(Link.CABLE))),
    )

    private fun iphoneCable() = Route(
        Route.Kind.FILES_CABLE, s("רק כבל"), s("תמונות וסרטונים"), Link.CABLE,
        listOf(
            Step(s("פתחו את נעילת האייפון"), s("לאייפון 14 ומטה צריך כבל Lightning ל-USB-C"), Shown.Phones(Link.CABLE)),
            Step(s("אשרו לסמוך על המכשיר"), s("אם כלום לא קורה, עברו לאפליקציה"), Shown.Phones(Link.CABLE)),
        ),
    )

    private fun keypadCable() = Route(
        Route.Kind.FILES_CABLE, s("כבל USB"), s("תמונות ומוזיקה"), Link.CABLE,
        listOf(Step(s("בחרו בו העברת קבצים"), s("או MTP. בתור כונן אחסון זה לא יעבוד"), Shown.Phones(Link.CABLE))),
    )

    // ---------- Bluetooth ----------

    private fun bluetooth(steps: List<Step>) = Route(Route.Kind.BLUETOOTH, s("בלוטות'"), s("בלי אפליקציה, גם שיחות והודעות"), Link.DOTS, steps)

    private fun number(note: String) = Step(s("אשרו את אותו המספר"), note, Shown.Phones(Link.DOTS, new = Display.NUMBER))

    private fun androidBluetooth() = listOf(
        Step(s("הפעילו בו בלוטות'"), s("והשאירו את המסך הזה פתוח"), Shown.Phones(Link.DOTS)),
        number(s("בשני הטלפונים, וגם את השיתוף")),
    )

    private fun iphoneBluetooth() = listOf(
        Step(s("פתחו בו הגדרות, Bluetooth"), s("והישארו במסך הזה"), Shown.Phones(Link.DOTS)),
        number(s("בשני הטלפונים")),
        Step(named(s("לחצו על ה-i ליד Future Phone")), s("והפעילו סנכרון אנשי קשר והצגת התראות"), Shown.Phones(Link.DOTS)),
    )

    private fun keypadBluetooth() = listOf(
        Step(s("הפעילו בו בלוטות'"), null, Shown.Menu(s("הגדרות"), listOf(s("תצוגה"), s("צלילים"), s("בלוטות'")), 2)),
        number(s("אם הוא לא שואל כלום, חזרו ובחרו דרך אחרת")),
    )

    // ---------- keypad phones ----------

    private fun sim() = Route(
        Route.Kind.SIM, s("כרטיס SIM"), s("שמות ומספרים"), Link.NONE,
        listOf(
            Step(s("פתחו אנשי קשר"), null, Shown.Menu(s("תפריט"), listOf(s("הודעות"), s("יומן שיחות"), s("אנשי קשר"), s("גלריה")), 2)),
            Step(s("אפשרויות, העתקה"), null, Shown.Menu(s("אפשרויות"), listOf(s("הוספת איש קשר"), s("מחיקה"), s("העתקת אנשי קשר")), 2)),
            Step(s("מהטלפון ל-SIM"), s("נכנסים בו בערך 250 אנשי קשר"), Shown.Menu(s("העתקה"), listOf(s("מ-SIM לטלפון"), s("מהטלפון ל-SIM")), 1)),
            Step(s("העבירו את ה-SIM לכאן"), s("כבו קודם את שני הטלפונים"), Shown.Sim),
        ),
    )

    private fun cards() = Route(
        Route.Kind.CARDS, s("שליחת אנשי קשר"), s("אחד אחד, בבלוטות'"), Link.DOTS,
        listOf(
            Step(s("פתחו איש קשר"), null, Shown.Menu(s("אנשי קשר"), listOf(s("אבא"), s("דוד המלך"), s("משה כהן")), 1)),
            Step(s("שלחו בבלוטות'"), null, Shown.Menu(s("אפשרויות"), listOf(s("התקשרות"), s("עריכה"), s("שליחה בבלוטות'")), 2)),
            Step(named(s("בחרו Future Phone")), null, Shown.Menu(s("מכשירים"), listOf(here, s("רכב")), 0)),
            Step(s("אשרו כאן את הקובץ"), s("סיימתם לשלוח? לחצו על המקש האמצעי"), Shown.Phones(Link.DOTS, new = Display.ACCEPT)),
        ),
    )
}
