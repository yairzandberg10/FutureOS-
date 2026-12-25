package com.future.setup.ui

import androidx.compose.ui.graphics.vector.ImageVector
import com.future.setup.s
import com.future.sharednav.icons.FutureIcons

/** A way to bring things from an old phone: what it brings, and what to do on the old phone first. */
class Route(val kind: Kind, val icon: ImageVector, val title: String, val brings: String, val steps: List<String>) {
    enum class Kind { APP, APP_CABLE, FILES_CABLE, BLUETOOTH, SIM, CARDS }
}

class Source(val id: String, val title: String, val icon: ImageVector, val routes: List<Route>)

/** Only ways that were found to exist on that phone (docs in apps/Transfer/README.md). The fullest one is first. */
object Guides {
    private const val APP = "Future Transfer"

    fun all(): List<Source> = listOf(
        Source("iphone", s("אייפון"), FutureIcons.Smartphone, listOf(iphoneApp(), bluetooth(iphoneBluetooth()), iphoneCable())),
        android("galaxy", s("סמסונג גלקסי"), s("בסמסונג: הגדרות > חיבורים > בלוטות'.")),
        android("xiaomi", s("שיאומי, רדמי או POCO"), s("בשיאומי: הגדרות > בלוטות'.")),
        android("android", s("טלפון אנדרואיד אחר"), null),
        keypad("nokia", s("נוקיה"), nokiaSim(), nokiaCards()),
        keypad("navi", s("נבי C1"), null, naviCards()),
        keypad("keypad", s("טלפון מקשים אחר"), keypadSim(), keypadCards()),
    )

    // ---------- Android ----------

    private fun android(id: String, title: String, where: String?) = Source(
        id, title, FutureIcons.Smartphone,
        listOf(
            Route(
                Route.Kind.APP, FutureIcons.Wifi, s("עם האפליקציה, בלי כבל"),
                s("אנשי קשר, שיחות, הודעות, יומן, הגדרות, תמונות, סרטונים, מוזיקה ומסמכים"),
                listOf(
                    s("התקינו בטלפון הישן את {0} מ-Google Play.", APP),
                    s("פתחו אותה ובחרו מה להעביר."),
                    s("אשרו את ההרשאות שהיא מבקשת. בלעדיהן אי אפשר לקרוא את הנתונים."),
                    s("לחצו כאן על התחלה וסרקו את הקוד שיופיע."),
                ),
            ),
            Route(
                Route.Kind.APP_CABLE, FutureIcons.Link, s("עם האפליקציה וכבל USB-C"),
                s("הכול, כמו בלי כבל, ובדרך כלל מהר יותר"),
                listOf(
                    s("התקינו בטלפון הישן את {0} מ-Google Play.", APP),
                    s("לחצו כאן על התחלה, ואז חברו את שני הטלפונים בכבל USB-C."),
                    s("בטלפון הישן תופיע שאלה אם לפתוח את {0}. אשרו.", APP),
                    s("אם כלום לא קורה, נתקו את הכבל וחברו שוב."),
                ),
            ),
            Route(
                Route.Kind.FILES_CABLE, FutureIcons.Folder, s("רק כבל, בלי אפליקציה"),
                s("תמונות, סרטונים, מוזיקה ומסמכים"),
                listOf(
                    s("לחצו כאן על התחלה, ואז חברו את שני הטלפונים בכבל USB-C."),
                    s("בטלפון הישן פתחו את ההתראה על חיבור ה-USB ובחרו העברת קבצים."),
                    s("אם יש שם בחירה מי שולט בחיבור, בחרו במכשיר המחובר."),
                    s("אנשי קשר עוברים אם ייצאתם אותם קודם לקובץ באפליקציית אנשי הקשר."),
                ),
            ),
            bluetooth(listOfNotNull(where) + commonBluetooth()),
        ),
    )

    private fun bluetooth(steps: List<String>) = Route(
        Route.Kind.BLUETOOTH, FutureIcons.Bluetooth, s("בלוטות', בלי אפליקציה"), s("אנשי קשר, יומן שיחות והודעות שהטלפון משתף"), steps,
    )

    private fun commonBluetooth() = listOf(
        s("הפעילו בלוטות' בטלפון הישן והשאירו את המסך שלו פתוח."),
        s("לחצו כאן על התחלה ובחרו את הטלפון הישן ברשימה."),
        s("אותו מספר יופיע בשני הטלפונים. אשרו בשניהם."),
        s("הטלפון הישן ישאל אם לשתף אנשי קשר והודעות. אשרו."),
    )

    // ---------- iPhone ----------

    private fun iphoneApp() = Route(
        Route.Kind.APP, FutureIcons.Wifi, s("עם האפליקציה לאייפון"), s("אנשי קשר, יומן, תמונות, סרטונים, מוזיקה וקבצים שתבחרו"),
        listOf(
            s("התקינו באייפון את {0} מ-App Store.", APP),
            s("פתחו אותה, בחרו מה להעביר ואשרו גישה."),
            s("לחצו כאן על התחלה וסרקו את הקוד שיופיע."),
            s("השאירו את האפליקציה פתוחה עד הסוף. אפל עוצרת אותה כשיוצאים ממנה."),
            s("שיחות והודעות אפל לא נותנת לאפליקציות. אותן מעבירים אחר כך בבלוטות'."),
        ),
    )

    private fun iphoneBluetooth() = listOf(
        s("באייפון פתחו הגדרות > Bluetooth והישארו במסך הזה."),
        s("לחצו כאן על התחלה ובחרו את האייפון ברשימה."),
        s("אותו מספר יופיע בשני הטלפונים. אשרו בשניהם."),
        s("באייפון לחצו על ה-i ליד Future Phone, והפעילו סנכרון אנשי קשר והצגת התראות."),
        s("אם לא הגיעו הודעות או שיחות, הפעילו את שתי האפשרויות ונסו שוב."),
    )

    private fun iphoneCable() = Route(
        Route.Kind.FILES_CABLE, FutureIcons.Image, s("רק כבל, בלי אפליקציה"), s("תמונות וסרטונים"),
        listOf(
            s("אייפון 15 ומעלה: כבל USB-C. אייפון ישן יותר: כבל Lightning ל-USB-C."),
            s("פתחו את נעילת האייפון, לחצו כאן על התחלה וחברו את הכבל."),
            s("באייפון אשרו לסמוך על המכשיר המחובר."),
            s("אם כלום לא קורה, השתמשו באפליקציה. לא כל אייפון נפתח בכבל לטלפון אחר."),
        ),
    )

    // ---------- keypad phones ----------

    private fun keypad(id: String, title: String, sim: List<String>?, cards: List<String>) = Source(
        id, title, FutureIcons.Dialpad,
        listOfNotNull(
            bluetooth(commonBluetooth() + s("אם הטלפון הישן לא שאל כלום או שלא עבר דבר, חזרו ובחרו דרך אחרת.")),
            sim?.let { Route(Route.Kind.SIM, FutureIcons.SimCard, s("דרך כרטיס ה-SIM"), s("שמות ומספרים"), it) },
            Route(Route.Kind.CARDS, FutureIcons.Contacts, s("שליחת אנשי קשר"), s("אנשי הקשר ששלחתם בבלוטות'"), cards),
            Route(
                Route.Kind.FILES_CABLE, FutureIcons.Link, s("כבל USB"), s("תמונות ומוזיקה, אם הטלפון משתף קבצים בכבל"),
                listOf(
                    s("לחצו כאן על התחלה, ואז חברו את שני הטלפונים בכבל."),
                    s("אם הטלפון הישן שואל, בחרו העברת קבצים או MTP."),
                    s("טלפונים שמתחברים רק ככונן אחסון לא יעברו כאן."),
                ),
            ),
        ),
    )

    private fun nokiaSim() = listOf(
        s("בנוקיה פתחו אנשי קשר > אפשרויות > העתקת אנשי קשר."),
        s("בחרו להעתיק מהטלפון ל-SIM."),
        s("כבו את שני הטלפונים והעבירו את ה-SIM לטלפון הזה."),
        s("הדליקו, חזרו לכאן ולחצו על התחלה."),
        s("ב-SIM נכנסים כ-250 אנשי קשר, עם מספר אחד לכל אחד."),
    )

    private fun keypadSim() = listOf(
        s("בטלפון הישן פתחו אנשי קשר > אפשרויות, וחפשו העתקה ל-SIM."),
        s("כבו את שני הטלפונים והעבירו את ה-SIM לטלפון הזה."),
        s("הדליקו, חזרו לכאן ולחצו על התחלה."),
        s("ב-SIM נכנסים כ-250 אנשי קשר, עם מספר אחד לכל אחד."),
    )

    private fun nokiaCards() = listOf(
        s("בנוקיה עמדו על איש קשר ובחרו אפשרויות > שיתוף > Bluetooth."),
        s("בחרו ב-Future Phone, ואשרו כאן את הקובץ שמתקבל."),
        s("כשסיימתם לשלוח, לחצו כאן על התחלה. כל הכרטיסים ייכנסו יחד."),
    )

    private fun naviCards() = listOf(
        s("בנבי C1 פתחו איש קשר ובחרו באפשרויות שליחה בבלוטות'."),
        s("בחרו ב-Future Phone, ואשרו כאן את הקובץ שמתקבל."),
        s("כשסיימתם לשלוח, לחצו כאן על התחלה. כל הכרטיסים ייכנסו יחד."),
        s("הודעות: בנבי אפשר לייצא אותן לקובץ טקסט, מהגדרות ההודעות. הקובץ נקרא, אבל לא נכנס לשיחות כאן."),
    )

    private fun keypadCards() = listOf(
        s("בטלפון הישן עמדו על איש קשר, וחפשו באפשרויות שיתוף או שליחה בבלוטות'."),
        s("בחרו ב-Future Phone, ואשרו כאן את הקובץ שמתקבל."),
        s("כשסיימתם לשלוח, לחצו כאן על התחלה. כל הכרטיסים ייכנסו יחד."),
    )
}
