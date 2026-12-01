# rom-repack: FutureOS כקושחה שאפשר לצרוב (בלי לבנות AOSP)

המחשב הזה (8GB RAM, כ-40GB פנויים) לא יכול לבנות AOSP/LineageOS, כי בנייה כזו צריכה כ-300GB ו-16-32GB RAM. לכן לוקחים את הקושחה שכבר רצה על הטלפון ואופים לתוכה את FutureOS:

- **הקרנל, הדרייברים, `vendor`, המודם ו-IMS נשארים בדיוק של היצרן**, ולכן מקלדת, מסך, מצלמה, רדיו ו-VoLTE ממשיכים לעבוד. דרייברים חדשים לא נכתבים כאן: אין קוד קרנל ואין תיעוד חומרה של MediaTek (ר' `docs/aosp-port-plan.md` 1ב).
- **משתנה רק `system_a`:** כל אפליקציות FutureOS, כמו שהן מותקנות היום בטלפון, נכנסות ל-`/system/priv-app/<Name>/`. שום חבילה של היצרן לא נמחקת.
- **v2 (15.11):**
  - `gen_privapp.py` כותב את `/system/etc/permissions/privapp-permissions-futureos.xml` עם כל הרשאה privileged שכל APK מבקש. במכשיר מוגדר `ro.control_privapp_permissions=enforce`, ולכן הרשאה שחסרה בקובץ = bootloop.
  - `/system/etc/excluded-input-devices.xml` מבטל את מסך המגע (`mtk-tpd`) ברמת InputManager. הדרייבר בקרנל נשאר. כדי להחזיר את המגע: מוחקים את הקובץ.

## SystemUI אמיתי: למה עדיין לא
- `framework-res.apk` ו-`MtkSystemUI` חתומים במפתח platform **פרטי של Duoqin** (`CN=Duoqin`, SHA-256 `55:B1:B4:16...`), ולא במפתחות הציבוריים של AOSP.
- כדי להיות SystemUI צריך הרשאות שהן signature בלבד: `STATUS_BAR_SERVICE`, `INTERNAL_SYSTEM_WINDOW`, `BIND_NOTIFICATION_LISTENER_SERVICE`, `CONTROL_KEYGUARD`, `DEVICE_POWER`. בלי המפתח של Duoqin אי אפשר לקבל אותן.
- הדרך היחידה בלי Duoqin: לחתום מחדש את כל ה-ROM במפתח שלנו (framework-res וכל APK שחתום ב-platform, ב-system/system_ext/product/vendor). זה מחייב factory reset, כי החתימות ב-`/data/system/packages.xml` לא יתאימו.
- בנוסף, FutureUI בנוי היום כ-AccessibilityService עם overlay. צריך לכתוב לו `SystemUIService` אמיתי: keyguard, התראות, עוצמה, כיבוי ועוד (ר' `docs/aosp-port-plan.md` 3ב).
- מה שכן אפשרי כ-priv-app: `STATUS_BAR` (signature|privileged) נותן ל-FutureUI את `StatusBarManager.disable()`, שמסתיר את שורת המצב של MTK וחוסם את המגירה שלה. זה דורש שינוי קוד ב-FutureUI.

## עובדות המכשיר (נמדדו ב-14.11.2026)
- `1244RO.A1.AND12...20220528`, Android 12, קרנל 4.14.186, A/B (סלוט a), dynamic partitions, Virtual A/B. super בגודל 8GB, ובשימוש כ-2.9GB.
- bootloader פתוח (orange), Magisk ב-`boot_a`.
- `vbmeta_a` עם `flags=2`: האימות כבר מבוטל, ולכן system ששונה עולה בלי לגעת ב-vbmeta.
- recovery ב-`boot_a` (header v2) כולל fastbootd. הצריבה עוברת ב-`fastboot flash system_a`, ו-fastbootd מגדיל את המחיצה הלוגית בעצמו.

## שלבים
| | סקריפט | טלפון? | מה |
|---|---|---|---|
| 1 | `01_dump.sh` (Git Bash) | ADB + root, **קריאה בלבד** | גיבוי nvram/nvdata/nvcfg/proinfo/protect/seccfg/md1img/lk/preloader, ותמונות boot/vendor_boot/dtbo/vbmeta/system/vendor/product. משיכת ה-APK-ים המותקנים. SHA256 בשני הצדדים |
| 2 | `02_build_system.sh` (WSL, root) | לא | מגדיל את system_a, מבטל shared_blocks, וכותב את האפליקציות עם debugfs (owner root, 0644/0755, `u:object_r:system_file:s0`) |
| 3 | `kit/flash.bat` | **כן: צריבה** | בודק SHA256, מבקש YES, `adb reboot fastboot`, בודק userspace + סלוט a, וצורב רק את system_a. `flash.bat restore` מחזיר את המקור |

הפלט נשמר ב-`D:\futureos-rom\` ולא ב-OneDrive ולא בגיט: יש שם IMEI, וגודל התמונות כ-3GB.

## GSI: בסיס AOSP בלי לבנות AOSP (1.12)
בנייה מלאה של AOSP דורשת 300GB ומעלה, ואין דרך חינמית לעשות אותה במחשב הזה. במקום זה לוקחים GSI מוכן של Android 12 (מבוסס AOSP) ומכניסים לתוכו את FutureOS באותו מסלול:
```
GSI=/d/futureos-rom/gsi/<system image>.img.xz bash aosp/rom-repack/update_rom.sh
```
- **למה זה פותר את מפתח Duoqin:** GSI כזה חתום במפתחות הבדיקה הציבוריים של AOSP. `gsi_prepare.sh` חותם את שש אפליקציות ה-platform שב-`aosp/tree/apps.tsv` באותו מפתח, ולכן FutureSystemUI מקבל את ההרשאות של SystemUI אמיתי (`STATUS_BAR_SERVICE`, `INTERNAL_SYSTEM_WINDOW`) בלי root. הסקריפט משווה את התעודה של `framework-res.apk` שב-GSI לתעודה של מפתח הבדיקה, ועוצר אם הן לא זהות.
- **מפתח הבדיקה:** `FETCH_TESTKEY=1` מוריד אותו מ-android.googlesource.com אל `D:\futureos-rom\keys\aosp-testkey`. המפתח ציבורי, ולכן "מערכת סגורה" לא נבנית כך. זה שלב בדיקה (M0) ולא מוצר.
- **שני שלבים:**
  1. `GSI_SYSTEMUI=aosp` (ברירת המחדל): ה-SystemUI של ה-GSI נשאר. בודקים שהמכשיר עולה, ושהמקלדת, הרדיו, **VoLTE**, המצלמה וה-Wi-Fi עובדים עם ה-vendor של היצרן.
  2. `GSI_SYSTEMUI=future OVERLAY_APK=<FutureOSSystemOverlay.apk>`: מוסיף ל-`/system/overlay` את ה-RRO שהופך את FutureSystemUI ל-SystemUI. את ה-APK בונה ה-CI (artifact בשם `gsi-overlay` ב-job "AOSP tree check").
- **הפלט** נשמר בערכה נפרדת, `D:\futureos-rom\FutureOS-gsi-flash`, ולא מחליף את ערכת הקושחה של היצרן.
- **איזה GSI:** אנדרואיד 12 בלבד (כדי להתאים ל-vendor של היצרן), arm64, A/B, ext4 (debugfs לא עובד על erofs), vanilla, test-keys. האפשרות המוכרת היא TrebleDroid v416 (AOSP 12.1) מ-phhusson/treble_experimentations, שכוללת תיקוני VoLTE ל-MediaTek מאז v400.f. לבדוק שהקובץ ext4 ושהוא test-keys: הסקריפט עוצר בשני המקרים.
- **צריבה: רק באישור.** מעבר מהקושחה של היצרן ל-GSI דורש מחיקת נתונים (factory reset). בדרך כלל צריך גם למחוק את `product_a` כדי לפנות מקום ב-super (`fastboot delete-logical-partition product_a`). דרך החזרה: `restore\system_a.img` ו-`product_a` מהגיבוי של `01_dump.sh`.
- **סיכונים:** (1) VoLTE על MediaTek ב-GSI ידוע כבעייתי, ובישראל בלי VoLTE אין שיחות. (2) ל-FutureSystemUI אין KeyguardService, ובשלב 2 ה-SystemUI של ה-GSI עלול לעלות בגלל ה-keyguard ולהתנגש בו. (3) `permissions.txt` נלקח מהקושחה של היצרן, ולכן הרשאות שמוגדרות רק ב-GSI לא ייכנסו ל-allowlist. אם הטלפון נתקע באתחול, לבדוק את ה-logcat.

## GSI בלי WSL: `gsi_kit.sh` (1.12)
במחשב הזה אין WSL ואין כונן D:, ולכן מצב ה-GSI שלמעלה (debugfs) לא רץ בו. `gsi_kit.sh` עושה את אותו הדבר ב-Git Bash בלבד, ולא נוגע בתוכן התמונה:
```
OUT=/c/futureos-rom/backup bash aosp/rom-repack/01_dump.sh        # גיבוי, קריאה בלבד
GSI=/c/futureos-rom/gsi/system-squeak-arm64-ab-vanilla.img.xz bash aosp/rom-repack/gsi_kit.sh
```
- **ה-GSI נצרב כמו שהוא.** האפליקציות מותקנות אחרי האתחול הראשון ב-adb. אפליקציה ב-`/data` שחתומה ב-platform key מקבלת כל הרשאת signature (`STATUS_BAR_SERVICE`, `INTERNAL_SYSTEM_WINDOW`) בדיוק כמו priv-app. רק הרשאות שהן privileged בלבד דורשות `/system/priv-app`.
- **בדיקת מפתח הבדיקה:** Windows לא קורא ext4. לכן הסקריפט דוחף את התמונה לטלפון ועושה לה loop mount לקריאה בלבד (root). משם הוא מושך את `framework-res.apk` ומשווה את התעודה שלו למפתח.
- **ברירות המחדל** (launcher, חייגן, SMS, מקלדת ושירותי הנגישות של FutureUI) נשמרות מהטלפון לקובץ `defaults.txt`, ו-`install_apps.bat` משחזר אותן אחרי המחיקה.
- **הערכה** נשמרת ב-`C:\futureos-rom\FutureOS-gsi-kit` (או ב-`D:` אם הוא קיים) וכוללת:
  - `flash_gsi.bat`: בודק SHA256, מבקש YES, צורב את system_a ומוחק את הנתונים. אם אין מספיק מקום ב-super, הוא מציע למחוק את product_a.
  - `install_apps.bat`: מתקין את האפליקציות ומשחזר את ברירות המחדל.
  - `restore_stock.bat`: מחזיר את system_a ואת product_a מ-`backup\images`.
- **שלב 2 (FutureSystemUI כ-SystemUI):** overlay סטטי לא מותקן מ-`/data`. Magisk נשאר ב-`boot_a` (הקרנל לא מוחלף), ולכן הדרך היא מודול Magisk שמוסיף את `FutureOSSystemOverlay.apk` ל-`/system/overlay` בלי לגעת בתמונה. זה עוד לא נכתב.

## מגבלות
- **לא נבדק שהמכשיר עולה עם התמונה.** זה ייבדק רק בצריבה הראשונה, שמחכה לאישור המשתמש.
- התמונה מניחה צריבה **בלי מחיקת נתונים**. אחרי factory reset לא יוגדרו ברירות מחדל (launcher, חייגן, SMS, נגישות של FutureUI, הרשאות).
- ה-APK-ים חתומים במפתח debug, ולא ב-platform key, ולכן אין להם הרשאות signature של המערכת. `su` עדיין נדרש למה שדורש root.
- slot b ריק, ולכן הדרך היחידה חזרה היא `restore\system_a.img`.
