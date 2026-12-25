# rom-repack: FutureOS כקושחה שאפשר לצרוב (בלי לבנות AOSP)

המחשב הזה (8GB RAM, כ-40GB פנויים) לא יכול לבנות AOSP/LineageOS, כי בנייה כזו צריכה כ-300GB ו-16-32GB RAM. לכן לוקחים את הקושחה שכבר רצה על הטלפון ואופים לתוכה את FutureOS:

- **הקרנל, הדרייברים, `vendor`, המודם ו-IMS נשארים בדיוק של היצרן**, ולכן מקלדת, מסך, מצלמה, רדיו ו-VoLTE ממשיכים לעבוד. דרייברים חדשים לא נכתבים כאן: אין קוד קרנל ואין תיעוד חומרה של MediaTek (ר' `docs/aosp-port-plan.md` 1ב).
- **משתנה רק `system_a`:** הגרסה האחרונה של כל אפליקציות FutureOS נכנסת ל-`/system/priv-app/<Name>/`. שום חבילה של היצרן לא נמחקת.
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
- **החתימה:** האפליקציות נכנסות בדיוק כמו שפורסמו, חתומות במפתח השחרור, כדי שעדכונים ימשיכו להגיע. כ-priv-app הן מקבלות כל הרשאת privileged. הרשאות שהן signature בלבד מחכות למפתח פלטפורמה (`aosp/keys/README.md`).
- **ה-GSI עצמו** חתום במפתחות הבדיקה הציבוריים של AOSP, ולכן "מערכת סגורה" לא נבנית כך. זה שלב בדיקה (M0) ולא מוצר.
- **שני שלבים:**
  1. `GSI_SYSTEMUI=aosp` (ברירת המחדל): ה-SystemUI של ה-GSI נשאר. בודקים שהמכשיר עולה, ושהמקלדת, הרדיו, **VoLTE**, המצלמה וה-Wi-Fi עובדים עם ה-vendor של היצרן.
  2. `GSI_SYSTEMUI=future OVERLAY_APK=<FutureOSSystemOverlay.apk>`: מוסיף ל-`/system/overlay` את ה-RRO שהופך את FutureSystemUI ל-SystemUI. עוצר עם הודעה כל עוד מפתח הפלטפורמה של ה-GSI לא נמצא בהיסטוריית החתימה של FutureSystemUI. את ה-APK בונה ה-CI (artifact בשם `gsi-overlay` ב-job "AOSP tree check").
- **הפלט** נשמר בערכה נפרדת, `D:\futureos-rom\FutureOS-gsi-flash`, ולא מחליף את ערכת הקושחה של היצרן.
- **איזה GSI:** אנדרואיד 12 בלבד (כדי להתאים ל-vendor של היצרן), arm64, A/B, ext4 (debugfs לא עובד על erofs), vanilla, test-keys. האפשרות המוכרת היא TrebleDroid v416 (AOSP 12.1) מ-phhusson/treble_experimentations, שכוללת תיקוני VoLTE ל-MediaTek מאז v400.f. לבדוק שהקובץ ext4 ושהוא test-keys: הסקריפט עוצר בשני המקרים.
- **צריבה: רק באישור.** מעבר מהקושחה של היצרן ל-GSI דורש מחיקת נתונים (factory reset). בדרך כלל צריך גם למחוק את `product_a` כדי לפנות מקום ב-super (`fastboot delete-logical-partition product_a`). דרך החזרה: `restore\system_a.img` ו-`product_a` מהגיבוי של `01_dump.sh`.
- **סיכונים:** (1) VoLTE על MediaTek ב-GSI ידוע כבעייתי, ובישראל בלי VoLTE אין שיחות. (2) ל-FutureSystemUI אין KeyguardService, ובשלב 2 ה-SystemUI של ה-GSI עלול לעלות בגלל ה-keyguard ולהתנגש בו. (3) `permissions.txt` נלקח מהקושחה של היצרן, ולכן הרשאות שמוגדרות רק ב-GSI לא ייכנסו ל-allowlist. אם הטלפון נתקע באתחול, לבדוק את ה-logcat.

## GSI בלי WSL: `gsi_kit.sh`
במחשב הזה אין WSL ואין כונן D:, ולכן מצב ה-GSI שלמעלה (debugfs) לא רץ בו. `gsi_kit.sh` רץ ב-Git Bash בלבד ולא נוגע בתוכן התמונה. **ערכת בדיקה, לא למכירה.**

### בונים את הערכה
```
cd <תיקיית הריפו> && git pull --rebase origin main
OUT=/c/futureos-rom/backup bash aosp/rom-repack/01_dump.sh        # רק אם אין עדיין גיבוי. קריאה בלבד
GSI=/c/futureos-rom/gsi/system-squeak-arm64-ab-vanilla.img.xz bash aosp/rom-repack/gsi_kit.sh
```
- לא צריך טלפון מחובר ולא צריך מפתחות. צריך אינטרנט, Python, ו-build-tools של Android SDK.
- **`fetch_apps.py`** מוריד מהגרסה `apks` ב-GitHub את הגרסה האחרונה של כל אפליקציה ב-`aosp/tree/apps.tsv`, גם את העוזר, שגדול מדי לרשימת העדכונים. לכל קובץ הוא בודק גודל, SHA-256, חתימה במפתח השחרור, שם חבילה ומספר גרסה, ושאין קוד חדש שעוד לא נבנה. אפליקציה חסרה או לא תואמת עוצרת את הבנייה, עם הסבר.
- אין עותקים מהגיבוי של הטלפון ואין חתימה מחדש.

### מה יש בה
הערכה נשמרת ב-`C:\futureos-rom\FutureOS-gsi-kit` (או ב-`D:` אם הוא קיים). `VERSION.txt` מפרט את הגרסה של כל אפליקציה, ונכתב רק כשהכול עבר.
- `flash_gsi.bat`: בודק SHA256, מבקש YES, צורב את system_a **ומוחק את כל הנתונים בטלפון**. אם אין מספיק מקום ב-super, הוא מציע למחוק את product_a.
- `install_apps.bat`: רץ אחרי האתחול הראשון (צריך להפעיל ניפוי באגים ב-USB). בודק את הקבצים, מתקין את כולם, קובע את FutureOS כמסך הבית, החייגן, ההודעות, המקלדת ושורת המצב, ופותח את ההגדרה הראשונית.
- `restore_stock.bat`: מחזיר את system_a ואת product_a מ-`backup\images`. מוחק גם הוא את הנתונים.

### מה עובד בלי מפתח פלטפורמה
- **ההגדרה הראשונית** נפתחת בסוף `install_apps.bat`, פעם אחת. הוא מסמן `futureos_setup_done=0` רק בטלפון שעוד לא היה בו FutureOS, והלאנצ'ר פותח אז סטאפ שחתום כמוהו (`FirstSetup.kt`).
- **עדכונים** מגיעים כרגיל. אנדרואיד מבקש אישור לכל התקנה, כי Settings היא לא אפליקציית מערכת.
- **פעולות מערכת** (כיבוי, סגירת אפליקציות, מתגים) עוברות דרך `su` של Magisk, כמו בטלפון של היום. Magisk נשאר ב-`boot_a`, אבל המחיקה מאפסת את האישורים שלו, וצריך לאשר מחדש.
- **שלב 2 (FutureSystemUI כ-SystemUI)** צריך מפתח פלטפורמה, ועוד לא נכתב.

## מגבלות
- **לא נבדק שהמכשיר עולה עם התמונה.** זה ייבדק רק בצריבה הראשונה, שמחכה לאישור המשתמש.
- התמונה מניחה צריבה **בלי מחיקת נתונים**. אחרי factory reset לא יוגדרו ברירות מחדל (launcher, חייגן, SMS, נגישות של FutureUI, הרשאות).
- ה-APK-ים חתומים במפתח השחרור, ולא ב-platform key, ולכן אין להם הרשאות signature של המערכת. `su` עדיין נדרש למה שדורש root.
- slot b ריק, ולכן הדרך היחידה חזרה היא `restore\system_a.img`.
