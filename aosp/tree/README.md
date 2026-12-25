# aosp/tree: עץ אחד ל-LineageOS 19.1

עד עכשיו ההגדרות של המערכת היו מפוזרות בארבע תיקיות עבודה (platform-core, security-privacy, ui-a11y-l10n, updates-dev-docs), כל אחת עם נתיבים משלה ובלי `BoardConfig.mk`, `device.mk` או מוצר שאפשר לבחור ב-`lunch`. התיקייה הזו מחברת אותן לעץ אחד שמעתיקים לתוך checkout של LineageOS 19.1 ובונים. התוכנית המלאה נמצאת ב-[docs/aosp-port-plan.md](../../docs/aosp-port-plan.md).

**לא נבנה ולא נבדק.** אין כאן עץ AOSP, והמחשב הזה לא יכול לבנות אותו (16GB RAM, כמעט בלי מקום פנוי ב-C). CI רק מרכיב את העץ ובודק אותו (`assemble.sh --check`), בלי בנייה של אנדרואיד.

## מה יש כאן
| קובץ | מה |
|-|-|
| `device/qin/f22pro/AndroidProducts.mk`, `lineage_f22pro.mk` | המוצר: `lunch lineage_f22pro-userdebug` |
| `device/qin/f22pro/device.mk` | מחבר את כל תיקיות העבודה ואת `vendor/futureos` |
| `device/qin/f22pro/BoardConfig.mk` | MT6768, קרנל prebuilt, A/B + Virtual A/B, super, vendor כתמונה מוכנה של היצרן. כל ערך שמסומן `TODO(M0)` חייב לבוא מה-dump |
| `vendor/futureos/config/futureos.mk` | נקודת הכניסה של FutureOS: כל קובצי ה-mk, האפליקציות, ה-allowlist וה-overlay של התפקידים |
| `vendor/futureos/overlay/FutureOSSystemOverlay` | FutureSystemUI הוא ה-SystemUI, והחייגן וה-SMS של FutureOS הם ברירת המחדל |
| `apps.tsv` | כל אפליקציה: שם מודול, חבילה, האם היא צריכה הרשאות platform, ואילו אפליקציות של Lineage היא מחליפה (`overrides`) |
| `tree.py` | מייצר את `apps/Android.bp` מ-`apps.tsv`, מעתיק APK-ים, כותב את ה-allowlist של priv-app ובודק את העץ |
| `assemble.sh` | מרכיב את הכול לתוך checkout של Lineage, או לתיקייה זמנית עם `--check` |

## איך משתמשים (במחשב הבנייה בלבד)
```
repo init -u https://github.com/LineageOS/android.git -b lineage-19.1 --git-lfs
repo sync -c -j8
bash aosp/tree/assemble.sh ~/lineage --apks <APK dir> --perms <pm list permissions -f>
cd ~/lineage && source build/envsetup.sh && lunch lineage_f22pro-userdebug && m
```
- `--apks`: APK אחד לכל אפליקציה, בשם `<dir>.apk` או `<package>.apk`, למשל מה-artifacts של GitHub Actions.
- `--perms`: הפלט של `adb shell pm list permissions -f` מהטלפון. בלעדיו אין allowlist, ובלי allowlist הטלפון נתקע באתחול (`ro.control_privapp_permissions=enforce`).
- חוץ מזה צריך שתי תיקיות פרטיות שלא נכנסות לריפו: `vendor/qin/f22pro` (ה-blobs ו-`images/vendor.img` מ-`aosp/tools/03_extract_blobs.sh`) ו-`device/qin/f22pro-kernel` (`Image.gz`, ‏`dtb/` ו-`dtbo.img` מתוך `boot_a` ו-`dtbo_a` של היצרן).

## החלטות בעץ
- **vendor נשאר תמונה של היצרן** (`BOARD_PREBUILT_VENDORIMAGE`). כך המקלדת, הפאנל, המצלמה, המודם ו-VoLTE עובדים בלי לבנות HAL מחדש (סיכונים 1 ו-3 בתוכנית).
- **אפליקציות FutureOS הן priv-app ב-`system_ext`.** כולן נכנסות חתומות כמו שפורסמו (`presigned`), כי אחרת הטלפון היה דוחה כל עדכון שלהן. שבע אפליקציות צריכות הרשאות platform (FutureSystemUI, ‏FutureUI, ‏FutureLauncher, ‏Settings, ‏Dialer, ‏Messages ו-Setup), ומקבלות אותן מהיסטוריית החתימה (`aosp/keys/README.md`). בלי מפתח פלטפורמה FutureSystemUI לא תעלה.
- **החלפת אפליקציות של Lineage נעשית ב-`overrides`** ולא רק ב-filter-out של `futureos_lifecycle.mk`, כי filter-out על `PRODUCT_PACKAGES` לא תמיד תופס חבילות שנכנסו דרך inherit-product.
- **בהירות אוטומטית מוגדרת במקום אחד** (ui-a11y-l10n) וכבויה עד הכיול. היא הייתה מוגדרת פעמיים, פעם `true` ופעם `false`. הבדיקה של העץ נכשלת אם משאב מוגדר פעמיים עם ערכים שונים.

## בעיות ידועות (לפני M1)
1. **אין KeyguardService ב-FutureSystemUI.** `config_keyguardComponent` עדיין מצביע על `com.android.systemui`, שמוסר מהבנייה, ולכן לא יהיה keyguard ברמת ה-framework. צריך לממש `IKeyguardService` ב-FutureSystemUI, או להשאיר את SystemUI של AOSP רק בשביל ה-keyguard (תוכנית 3ב(2)).
2. **קבצים שנכתבו ל-vendor לא ייכנסו.** כש-vendor הוא תמונה מוכנה, `PRODUCT_COPY_FILES` ו-`BOARD_VENDOR_SEPOLICY_DIRS` אל vendor לא נכנסים לתמונה. ב-`platform_core.mk` זה פוגע ב-`init.futureos_core.vendor.rc`, ב-XML של ה-features ובמדיניות ה-SELinux של vendor. צריך להעביר אותם ל-`odm` או ל-`system_ext`, או לבנות vendor מה-blobs.
3. **שמות המודולים ב-`overrides`** (Trebuchet, Aperture, Etar ועוד) נכתבו מהזיכרון של עץ 19.1, ויש לאמת אותם מול העץ.
4. **כל ערכי `TODO(M0)`** ב-`BoardConfig.mk`: היסטים של הקרנל, גודלי מחיצות, סוג מערכת הקבצים ושם הדגם.
