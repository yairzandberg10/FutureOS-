# =====================================================================
#  גוף חלופי ל-Qin F22 Pro - גרסה 3: "גרפיט"
#
#  v2 נראה כמו אב-טיפוס: מקשים קטנים שמפוזרים על משטח שחור גדול, פסים שנראים
#  כמו שריטות, חור ריק במקום #, ותמונות Workbench אפורות. v3 בונה שפה אחת:
#    - גוש מקשים אחד: כל המקשים באותו גודל (15.8 × 7.9) ובאותו רדיוס, רווח קבוע
#      1.6 מ"מ ביניהם, והמקלדת ברוחב המסך בדיוק. כמו Nokia 8000 / Punkt.
#    - שני בלוקים: אשכול הניווט (2 שורות + טבעת חצים) ובלוק המספרים, עם רווח
#      קצת גדול יותר ביניהם. אין פסים ואין "חורים" בגריד.
#    - #: אריח זכוכית שחור קבוע עם חלון עגול לסלפי, כדי שהגריד יישאר שלם.
#    - קצה יהלום: שיפוע 45° של 0.7 מ"מ בחזית שתופס אור, צד שטוח, גב R3.2.
#    - צבע: גוף גרפיט סאטן, מקשים שחורים, ספרות לבנות (Bahnschrift), כתום רק
#      על OK ועל מקש העוצמה.
#    - רינדור Cycles עם תאורת סטודיו ומסך דלוק (צילום מסך אמיתי של FutureOS).
#
#  לא השתנו: המידות החיצוניות (147 × 57.5 × 9), כל הפתחים, התקע ההיקפי וכל
#  הערכים ש"לאמת בפירוק". מרכזי המקשים זזים עד ~1.1 מ"מ מהכיפות כדי ליישר את
#  הגריד; הפין של כל מקש נשאר בדיוק מעל הכיפה (NUB offset).
#
#  הרצה:  blender -b -P qin_f22_pro_case_v3.py      פלט: out/body_v3/
#
#  חלקים להדפסה:
#    back_housing   - אמבט אחורי: גב + דפנות, כל הפתחים, מצלמה, לוגו, שקע לאצבע.
#    front_housing  - חזית: חלון מסך עם מדף לזכוכית, חריץ אוזנייה, חלון לכל
#                     מקש ולאריח, ותקע היקפי שנכנס לאמבט.
#    keycaps        - 14 מקשים, טבעת חצים, OK, אריח # ומקש עוצמה. הספרות
#                     חרוטות 0.4 מ"מ - ממלאים בצבע לבן (או החלפת פילמנט).
#
#  !!! לאמת בפירוק (כמו ב-v2): עובי הלוח/מסך/סוללה, KEY_NUB_H, נקודות עיגון,
#      רמקול/חיישנים. ובנוסף: שדה הראייה של הסלפי דרך האריח (חלון Ø6.9,
#      ~2.6 מ"מ מעל העדשה).
#  צירים: X = רוחב (ימין +), Y = אורך (למעלה +), Z = עובי (0 = גב). מ"מ.
# =====================================================================

import bpy
import bmesh
import json
import math
import os
from mathutils import Matrix, Vector
from mathutils.bvhtree import BVHTree

# ---------------------------------------------------------------------
# 1. הגוף המקורי (נמדד)
# ---------------------------------------------------------------------
BODY_L = 147.0
BODY_W = 59.5         # 24.12 (3.4, המשתמש: "תוסיף 2 מילימטר ... מרוחב"). המקור 57.5. התוספת כולה בדפנות הצד
BODY_T = 9.0
BODY_R = 7.5          # פינות עגולות יותר (במקור ~5)
BACK_EDGE_R = 3.5     # (ישן, עד 1.12) קצה הגב: רבע עיגול. ב-A1 mini חציו היה שיפוע 45°
# 23.12 (המשתמש, אחרי הדפסה: "העיגוליות בצד השני היא לא משהו"): עקומה חלקה אחת (סופר-אליפסה) בלי קו שבירה,
# שהעקמומיות שלה מתחילה ונגמרת באפס, כך שאין פס במקום שבו העיגול פוגש את הגב ואת הדופן.
BACK_EDGE_A = 4.4     # כמה העקומה נכנסת לגב ולדופן
BACK_EDGE_N = 2.5     # 2 = עיגול רגיל, יותר = מעבר רך יותר
BACK_EDGE_MIN_WALL = 1.0   # עובי הדופן בקצה (היה 0.39: פינת החלל הפנימי הייתה חדה)
BACK_FLAT = os.environ.get("V3_BACK_FLAT") == "1"   # גב בלי תמיכות: שוכב על הגב, עם שיפוע 45° בקצה
FRONT_EDGE_R = 0.6    # קצה החזית. 24.12 (3.3): היה 1.5. הדופן סביב הזכוכית 0.9 מ"מ, ועיגול של 1.5 היה מוחק אותה

SCREEN_W = 49.9
SCREEN_H = 74.8
SCREEN_FROM_TOP = 9.2
SCREEN_GAP_TO_KEYS = 1.9

KEY_ROW_H = [8.8, 10.0, 9.9, 9.6, 9.6, 8.9]   # תאי הכיפות המקוריים, מלמעלה למטה
KEY_COL_W = [18.8, 17.7, 19.2]
KEY_LABELS = [
    ["\ue700", "DPAD", "\ue72b"],   # תפריט | D-pad | חזור   (Segoe Fluent Icons)
    ["\ue717", "DPAD", "\ue778"],   # חיוג  | D-pad | ניתוק
    ["1", "2", "3"],
    ["4", "5", "6"],
    ["7", "8", "9"],
    ["*", "0", "#"],
]
SELFIE = dict(x=21.85, from_top=138.0, d=6.5)     # x ממרכז הטלפון. 24.12 (3.4): היה 21.05, 0.8 פנימה מדי
HASH_WRAP_X = 21.05         # מרכז הקשת של מקש #. נשאר, כדי שהמקשים לא ישתנו
# 18.11 (המשתמש, תמונה של ערכת ההתאמה על הטלפון): המקשים וחור הסלפי יצאו גבוהים בכ-2 מ"מ מהמקשים
# והעדשה האמיתיים. כל המקלדת (מקשים, כיפות, טבעת החצים) והסלפי יורדים יחד; המסך לא זז.
KEYPAD_DROP = 2.0

# ---------------------------------------------------------------------
# 2. מבנה הגוף
# ---------------------------------------------------------------------
WALL = 1.4
BACK = 1.2
FRONT = 1.2
SKIRT_H = 1.5
SKIRT_T = 0.8
SKIRT_GAP = float(os.environ.get("V3_SKIRT_GAP", "0.15"))   # #44: גרסאות סובלנות 0.10/0.15/0.20
SKIRT_GAP_NOMINAL = 0.15

EARPIECE = dict(from_top=4.6, w=12.0, h=1.2)

# מקשי גלולה לפי הסקיצה של המשתמש (Frame 1.png, 6.10): גלולות ~2:1, רווח 2 מ"מ בין העמודות
KEY_GAP_X = 2.8             # 25.10 ערב: ריווח גדול יותר בשני הצירים (אופקי 2.8, אנכי ~2.3)
NAV_W, NAV_H, NAV_R = 12.4, 7.4, 1.2   # 30.10 (המשתמש): מקשי הניווט מלבנים, לא ריבועים
KEY_H = 7.2
HASH_WEB = 1.2              # גשר החזית בין חלון # לחלון הסלפי
HASH_NUB_D = 2.4            # המקש # צר: פין קטן יותר כדי שייכנס לחלל שלו
KEY_TOP_CHAMFER = 0.8       # רדיוס הקצה העליון: המקש מעוגל ורך, לא "קופסה"
OK_SIZE = 9.4               # OK עגול
SELFIE_HOLE = 6.9           # (לא בשימוש: האריח הוסר)
SELFIE_WIN = 7.3            # 22.10: אין מקש # בחומרה. במקומו רק חלון עגול לעדשת הסלפי (Ø6.5 + 0.4 מכל צד)
KEY_WINDOW_CLEAR = 0.4     # TPU: מרווח קצת גדול יותר מ-PLA
FLANGE_H = 0.8
FLANGE_MARGIN = 1.2
KEY_PROTRUDE = 1.2          # 23.12 (המשתמש): היה 0.6, "לא כל כך לחיץ". רק הגובה, הצורה לא השתנתה
KEY_NUB_H = 0.8             # לאמת בפירוק
# 24.12 (3.4): מרכזי הכיפות שעל לוח המקשים המקורי, נמדדו מתמונה (0.5±), יחסית ל-OK, מבט מהחזית
DOME_X = (-19.6, 0.0, 19.6)
DOME_Y = (4.1, -4.6, -13.95, -23.75, -33.5, -42.7)
DOME_STAR_X, DOME_HASH_X, DOME_ARROW = -15.6, 14.1, 5.4
KEY_PIN_Z = float(os.environ.get("V3_KEY_PIN_Z", "6.2"))   # גובה קצה הפין מהגב. נקבע אחרי בדיקת המקשים (key-test: 7.0 / 6.6 / 6.2)
KEY_RIM_Z = 7.4             # תחתית המקש עצמו: רק הפין יורד מתחתיה
LABEL_DEPTH = 0.6          # חריטה עמוקה: ב-TPU שקוף למחצה הספרה דקה יותר ולכן מוארת יותר
KEY_TOP_SKIN = 1.0          # המקש חלול מלמטה: נשאר 1.0 מ"מ למעלה (0.4 מתחת לספרה) - לתאורה האחורית

SCREEN_MODULE_T = 2.4       # עובי מודול המסך (זכוכית + LCD) - לאמת בפירוק
SCREEN_RECESS = 0.8         # 30.10 (המשתמש): המסך שקוע - הזכוכית 0.8 מ"מ מתחת לפני החזית
# ---- 24.12 (3.3, המשתמש: "המסך אמור להיות בחזית", "כן, כמו שלהם"): כמו במקור, החזית היא השלד.
# הזכוכית נכנסת מלפנים למושב בחזית ונדבקת לשפה. מאחוריה לוחית שהיא חלק מהחזית, ועליה תושבות הברגים.
# מידות הזכוכית וה-LCD נמדדו מתמונות של מסך חלופי ומסרטון פירוק (0.7±), לא מהטלפון.
GLASS = dict(w=float(os.environ.get("V3_GLASS_W", "55.4")), h=float(os.environ.get("V3_GLASS_H", "86.4")),
             t=0.7, top=1.05, r_top=6.2, r_bot=0.5)     # top = מרחק מהקצה העליון של הטלפון
GLASS_GAP = 0.25            # מרווח סביב הזכוכית (0.15 עד 3.3): הרוחב הנוסף נותן מקום לטעות במדידה
GLASS_TAPE = 0.1            # דבק בין הזכוכית לשפה
LCD = dict(w=53.7, top=3.5, bottom=1.0)     # המודול שמאחורי הזכוכית: רוחב, וכמה הוא מתחיל/נגמר בתוך הזכוכית
LCD_GAP = 0.15
SEAT_TOP_LEDGE = 1.3        # רוחב השפה מתחת לקצה העליון של הזכוכית
NOTCH_W = 18.6              # המגרעת של האוזנייה בקצה העליון של הזכוכית: שם אין שפה, הצליל יוצא
PLATE_T = 0.8               # הלוחית שמאחורי המסך
PLATE_GAP = 0.2             # בין גב המסך ללוחית (סרט דו-צדדי דק)
PLATE_SIM_T = 0.4           # מעל מגירת הסים
SOUND_SLOT = dict(x0=-9.0, x1=16.5, t0=2.35, t1=5.0)    # פתח בלוחית: אוזנייה, וחיישן האור
SCREEN_BAR = 0.7            # הקיר בין המסך למקלדת
# 26.12 (3.5, המשתמש: "המקשים שלו חתוכים עכשיו אחרי כל השינויים"): מאז 3.3 הזכוכית הגיעה עד חלונות השורה העליונה,
# והחלונות נפתחו אליה בלי מסגרת. תפריט, חזרה, חיוג, ניתוק וטבעת החצים יורדים יחד 0.5 (הרווח מתחתם היה 2.8, ועכשיו 2.3
# כמו בין שאר השורות), ומעליהם שוב יש פס. הפינים נשארים על הכיפות (DOME_BASE_Y).
NAV_DROP = float(os.environ.get("V3_NAV_DROP", "0.5"))
BAR_BACK_Z = 7.0            # מהגובה הזה ומעלה הפס עבה יותר מאחור
CABLE_SIDE = -1 if os.environ.get("V3_CABLE_SIDE") == "left" else 1    # 1 = ימין במבט מהחזית (המסך אליך)
CABLE_TRI = dict(w=18.0, l=24.5, edge=2.5, r=1.6, top=7.2)   # חור משולש לכבלים, הזווית הישרה בפינה העליונה. 24.12: 24.5 (היה 16), כבל המסך יושב 24-32 מ"מ מלמעלה
BATTERY_RIBS = dict(y=(), l=40.0, w=0.8, h=0.5)   # #28 (היה y=-55,-38,-21): 24.12 בוטל, שם נדבקת היריעה השחורה של הגב המקורי
# ---- 24.12: מה שמחזיק את הלוח, את פס המחברים ואת האנטנות. המיקומים נמדדו מתמונות של סרטון פירוק
# (קנה מידה: מרכז העדשה למרכז הפנס = 9.9), לא מהטלפון. דיוק: הברגים 1±, מגעים למעלה 1.5±, למטה 2.5±.
# x: מהחזית, ימין +. ft = מרחק מהקצה העליון.
BOARD_POSTS = dict(T=(-24.2, BODY_L / 2 - 15.7),    # הבורג של המסגרת האדומה (אוזנייה)
                   L=(22.4, BODY_L / 2 - 54.2),     # פס המתכת, הצד של מקש העוצמה
                   R=(-11.1, BODY_L / 2 - 54.0))    # פס המתכת, הצד השני
# 3.3: התושבות חלק מהלוחית. h = כמה הן יורדות מתחתיה; pilot = החור לבורג המקורי; עומק החור נעצר 0.4 לפני המסך
BOSS = dict(od=3.2, h=float(os.environ.get("V3_BOSS_H", "2.0")), pilot=float(os.environ.get("V3_BOSS_PILOT", "1.35")),
            foot=4.4, foot_h=0.6, floor=0.4)
MARK_DEPTH, MARK_W, MARK_LEN = 0.3, 0.7, 3.0
ANTENNAS = {                # contacts: (x, ft) של המגעים הקפיציים שמולם
    1: dict(x=(-27.0, -16.5), ft=(3.5, 18.0), contacts=((-22.7, 8.8), (-22.7, 10.9)), label=(-19.6, 14.0)),
    2: dict(x=(16.5, 27.0), ft=(3.5, 18.0), contacts=((23.3, 8.9), (23.3, 11.1)), label=(19.6, 14.0)),
    3: dict(x=(-10.5, 11.5), ft=(10.4, 15.2), contacts=((9.4, 11.6), (9.4, 13.8)), mark=1.4, label=(-13.2, 12.8)),
    4: dict(x=(-27.0, 8.0), ft=(133.0, 146.0), contacts=((-23.5, 141.5), (-21.6, 141.9), (-20.0, 141.5), (-14.8, 142.0),
                                                         (4.0, 137.0), (4.0, 138.8)), label=(-8.0, 139.0)),
    5: dict(x=(-23.5, 22.5), ft=(21.0, 118.0), contacts=((-17.8, 52.7), (-15.8, 52.7)), label=(-17.0, 59.0)),
    6: dict(x=(-11.8, 21.0), ft=(51.6, 56.8), contacts=(), label=(14.0, 60.4)),     # ספוגית מעל פס המחברים
}
SOC_ZONE = None            # #25: dict(x=, y=, w=, l=) כשיודעים איפה המעבד: גב 1.6 במקום 1.2 שם
BACK_SOC = 1.6
LANYARD = None   # #38 (היה dict(x=-23.5, slot_w=1.8, slot_h=1.2, post_d=1.6, post_in=2.2)): 24.12 בוטל, העמוד ישב על מגעי האנטנה התחתונה
USB_CHAMFER = 0.4          # #40: כניסת USB-C עם שיפוע שמנחה את התקע
KEY_DISH = 0.2             # #1: מקשי המספרים קעורים 0.2 מ"מ
KEY_DISH_R = 105.0
BOTTOM_ROW_DROP = 0.0      # 18.11: 0 (היה 0.4) - אחרי KEYPAD_DROP אין מקום מתחת לשורה התחתונה. #5: שורת * 0 # יורדת 0.4 מ"מ (עוד מרווח נשימה; 0.4 כדי שהסלפי עוד נכנס בחלון)

# קירור בלי חורים גלויים: חריץ דק בקו החיבור בקצה התחתון ובקצה העליון. נראה כמו התפר עצמו;
# האוויר נכנס למטה ויוצא למעלה (ארובה). PLA מתרכך ב-~55°C.
SEAM_VENT_H = 0.45
SEAM_VENTS = [(-BODY_L / 2, -20.0, -6.5), (-BODY_L / 2, 6.5, 20.0), (BODY_L / 2, -20.0, 8.0)]   # (y, x0, x1). 3.3: לא מעל ה-USB
CAM_RING = 1.0               # רוחב טבעת המצלמה (1.6 עד 1.12; החורים התקרבו)
CAM_RAISE = 0.6
# 30.11 (המשתמש): במקום כל הכיתובים בגב - רק סמל ה-FTR, חרוט. h = גובה הסמל במ"מ
# 23.12 (המשתמש): "ה-FTR לא ממורכז". הסמל כבד בצד ה-f (מרכז השטח שלו 1.4 מ"מ ממרכז הרוחב), ולכן
# optical=0.5 שם על הציר את האמצע שבין מרכז הרוחב למרכז השטח.
LOGO = dict(h=16.0, from_top=124.0, depth=0.3, optical=0.5)
FINGER = dict(from_top=64.0, w=17.0, l=26.0, depth=0.45, slope=1.5)

# ---------------------------------------------------------------------
# מצב Bambu Lab A1 mini (V3_A1MINI=1): כל החלקים במגש אחד (180×180), חומר אחד (PLA/PETG),
# בלי תמיכות. החזית והמקשים הפוכים (הפנים על המשטח), הגב שוכב על הגב (לא עומד על הקצה),
# והמקשים הם מקלדת אחת: כל מקש מחובר ברצועת ציר דקה לרשת שיושבת מתחת לחזית.
# פלט: out/a1_mini/  (STL לכל חלק במקומו במגש, STL אחד לכל המגש, ו-3MF עם הספרות כחלק נפרד)
# ---------------------------------------------------------------------
A1MINI = os.environ.get("V3_A1MINI") == "1"
A1_LETTERS = os.environ.get("V3_A1_LETTERS") == "1"   # אותיות עבריות/לועזיות (~1.7 מ"מ): לא יוצאות בפיה 0.4
A1_BED = 180.0
A1_MARGIN = 3.0             # מכל צד של המגש
A1_SPACING = 2.5            # בין החלקים
LEGEND_BLIND = 0.4          # הספרות חרוטות 0.4 מ"מ (לא חורים עד החלל): בלי איים שנופלים, ושתי שכבות ראשונות לצבע שני
WEB_T = 0.8                 # עובי הרשת (פסים בין המקשים), במקום הפלנג'ים: מספיק קשיח להסרת תמיכות
HINGE_T = 0.4               # עובי רצועת הציר: דק, כדי שיתכופף
WEB_SLOT = 0.4              # מרווח בין מקש לרשת בצדדים שאין בהם ציר
HINGE_W = 3.0               # רוחב רצועת הציר
if A1MINI:
    KEY_DISH = 0.0          # המקש מודפס הפוך: פנים שטוחים על המשטח
    CAM_RAISE = 0.0         # הגב שוכב על המשטח: טבעת המצלמה בגובה הגב

# ---------------------------------------------------------------------
# עיצוב המקש # (ליד מצלמת הסלפי). נקרא מ-hash_key.json (מהארטיפקט "מעצב מקש #").
#   mode "arc":   מקש משמאל לעדשה, הצד הימני קשת סביב חלון הסלפי (ברירת מחדל)
#   mode "rect":  גלולה/מלבן חופשי: רוחב, קצה שמאלי, גובה, רדיוס
#   mode "round": מקש עגול, ממורכז על הכיפה (אפשר להזיז)
#   mode "pill":  לפי הפיגמה (18.11): גלולה אחת בגובה המקשים, והקצה הימני שלה הוא העדשה. החלון בחזית
#                 הוא גלולה אחת בלי גשר, המקש הוא הצד השמאלי וקשת סביב העדשה. הגלולה בגודל של שאר
#                 המקשים, ושאר המקשים מותאמים אליה (KEY_RIGHT, ROW5_Y).
# הפין (מעל הכיפה) לא זז, בלי קשר לעיצוב. top_round = רדיוס הקצה העליון.
# legend_font: אחד מ-HASH_FONTS (Bahnschrift הוצא: הרשת של # שלו לא סגורה), legend_rot במעלות.
# ---------------------------------------------------------------------
HASH = dict(mode="pill", web=1.2, left_inset=0.0, width=7.7, height=7.2, corner_r=3.6, top_round=0.8,
            round_d=6.0, round_dx=0.0, round_dy=0.0,
            legend="#", legend_font="Segoe UI Semibold", legend_size=5.2, legend_dx=-0.9, legend_dy=0.0, legend_rot=0.0)
HASH_FONTS = {"Segoe UI Semibold": "seguisb.ttf", "Segoe UI Bold": "segoeuib.ttf", "Segoe UI Black": "seguibl.ttf",
              "Arial Bold": "arialbd.ttf", "Consolas Bold": "consolab.ttf",
              "Impact": "impact.ttf", "Segoe UI Symbol": "seguisym.ttf"}
_here0 = os.path.dirname(os.path.abspath(__file__)) if "__file__" in globals() and __file__ else os.getcwd()
_hash_json = os.environ.get("V3_HASH_JSON") or os.path.join(_here0, "hash_key.json")
if os.path.exists(_hash_json):
    with open(_hash_json, encoding="utf-8") as _f:
        HASH.update({k: v for k, v in json.load(_f).items() if k in HASH})
if HASH["mode"] not in ("arc", "rect", "round", "pill"):
    HASH["mode"] = "pill"
PILL_H = KEY_H + 2 * KEY_WINDOW_CLEAR      # גובה חלון הגלולה = קוטר החלון של העדשה
# בגלולה המקש עוטף את העדשה בלי גשר: הקשת היא החלון העגול (PILL_H/2) + מרווח
HASH_WEB = PILL_H / 2 - SELFIE_WIN / 2 if HASH["mode"] == "pill" else float(HASH["web"])
HASH_FONT = "C:/Windows/Fonts/" + HASH_FONTS.get(HASH["legend_font"], "seguisb.ttf")

FONT_TEXT = os.environ.get("V3_FONT", "C:/Windows/Fonts/seguisb.ttf")
FONT_ICON = "C:/Windows/Fonts/SegoeIcons.ttf"
# בלי גופני Windows (Linux): Selawik (רישיון OFL, מאותה משפחה כמו Segoe UI), ואייקונים מ-Material Symbols (Apache 2.0)
_FONT_FREE = os.path.join(_here0, "fonts", "selawik-600.ttf")
if not os.path.exists(FONT_TEXT):
    FONT_TEXT = _FONT_FREE
if not os.path.exists(HASH_FONT):
    HASH_FONT = _FONT_FREE
ICON_SHAPES = None
if not os.path.exists(FONT_ICON):
    with open(os.path.join(_here0, "fonts", "key_icons.json"), encoding="utf-8") as _f:
        ICON_SHAPES = json.load(_f)

# ---------------------------------------------------------------------
# 3. פתחים
# ---------------------------------------------------------------------
def from_top(d):
    return BODY_L / 2 - d

PORT_Z = BODY_T / 2
USB = dict(x=0.0, w=9.2, h=3.6)
MIC = dict(x=-8.0, d=1.6)
TOP_WINDOW = dict(x=15.5, w=11.0, h=4.4)
# 23.12 (המשתמש): "במקום מגירת סים יש חור ענק". שומרים על המגירה המקורית. בתמונות הרשמיות של ה-F22 Pro פני
# המגירה הם גלולה בצד שמאל, 27.7-41.8 מ"מ מלמעלה, וחור הסיכה נמצא בתוך הפנים, בקצה התחתון. לכן הפתח עובר את
# כל הדופן ואין צורך בחור נפרד לסיכה. ההערכה: פנים 14.4 (±0.5) × 2.4 (±0.4), מרכז בגובה 4.2 (±0.5) מהגב.
# המידה הסופית: לפי מד ההתאמה (V3_SIM_L / V3_SIM_H = המספרים שהמגירה נכנסת בהם).
SIM = dict(y=from_top(34.8), l=float(os.environ.get("V3_SIM_L", "15.2")), h=float(os.environ.get("V3_SIM_H", "3.0")), z=4.2)
SIM_FACE_X = -28.75         # פני המגירה כשהיא סגורה (דופן המקור). הדופן שלנו 1 מ"מ החוצה מזה, ולכן הפתח מתרחב כלפי חוץ
SIM_FLARE = 0.8
SIM_IN_X = 27.5             # הצד הפנימי של הדופן ליד המגירה: עבה יותר, כדי להנחות אותה
# 3.4: גב לכבל של מקש העוצמה. שפה שיורדת מקצה הלוחית; הכבל נדבק עליה עם הפנים החוצה, מול הפינים של המקש.
# איש לא ראה איך זה בנוי במקור: gap (מתג וכבל יחד) והגובה הם הנחה.
SIDE_FLEX = dict(gap=0.8, t=1.0, z0=3.6, l=23.0)
SIM_BLADE_IN = 19.0         # כמה המגירה נכנסת מהדופן (תמונה של מגירת Qin: 17.5) + מרווח
VOLUME = dict(y=from_top(43.0), l=21.0, h=3.2)
# 23.12 (המשתמש): המצלמה בדיוק באמצע (היה x=-1.5), ושני החורים קטנים ב-1 מ"מ (היו 10.7 ו-6.5).
# הגובה לפי התמונה הרשמית של הגב (סקאלה: 57.5×147): עדשה Ø7.8 במרכז 21.8 מ"מ מלמעלה, פנס Ø3.5 ב-31.7.
# עד 1.12 היו 20.05 ו-32.65 (מצילום, ±1). אותה הטיה של ~2 מ"מ נמצאה גם במקלדת (KEYPAD_DROP).
REAR_CAM = dict(x=0.0, y=from_top(21.8))
CAM_HOLE_D = 9.7
FLASH_HOLE_D = 5.5
REAR_HOLES = (   # (שם, מרכז Y, קוטר)
    ("rear_cam", REAR_CAM["y"], CAM_HOLE_D),
    ("rear_flash", from_top(31.7), FLASH_HOLE_D),
)

# ---------------------------------------------------------------------
# 4. נגזרות וגריד המקשים
# ---------------------------------------------------------------------
IN_W = BODY_W - 2 * WALL
IN_L = BODY_L - 2 * WALL
IN_R = max(BODY_R - WALL, 0.5)
SPLIT_Z = BODY_T - FRONT
SKIRT_OUT_W = IN_W - 2 * SKIRT_GAP
SKIRT_OUT_L = IN_L - 2 * SKIRT_GAP
SKIRT_IN_W = SKIRT_OUT_W - 2 * SKIRT_T
SKIRT_IN_L = SKIRT_OUT_L - 2 * SKIRT_T

# 3.3: קו החיבור יורד ב-1 מ"מ. SPLIT_Z נשאר הפנים של לוח החזית (שם יושבים המקשים), SEAM_Z הוא התפר עצמו.
# למטה מהתפר החזית נכנסת לתוך הגב כשרוול, ודופן הגב מולו דקה יותר (LAP_T). LAP_Z: שם הדופן חוזרת לעובי מלא.
SEAM_Z = 6.8
SLEEVE_T, LAP_T = 0.8, 0.8             # למעלה ולמטה
SLEEVE_TX, LAP_TX = 1.2, 1.2           # בצדדים (3.4: היו 0.8)
LAP_IN_W, LAP_IN_L, LAP_IN_R = BODY_W - 2 * LAP_TX, BODY_L - 2 * LAP_T, BODY_R - 1.1
SLV_OUT_W, SLV_OUT_L, SLV_OUT_R = [v - k * SKIRT_GAP for v, k in ((LAP_IN_W, 2), (LAP_IN_L, 2), (LAP_IN_R, 1))]
SLV_IN_W, SLV_IN_L, SLV_IN_R = SLV_OUT_W - 2 * SLEEVE_TX, SLV_OUT_L - 2 * SLEEVE_T, SLV_OUT_R - 0.9
LCD_BACK_Z = BODY_T - SCREEN_RECESS - SCREEN_MODULE_T
PLATE_Z1 = LCD_BACK_Z - PLATE_GAP
PLATE_Z0 = PLATE_Z1 - PLATE_T
LEDGE_Z = BODY_T - SCREEN_RECESS - GLASS["t"] - GLASS_TAPE
LAP_Z = PLATE_Z0 - 0.1
# תפסים: בליטות על השרוול שנכנסות לשקעים בדופן הגב. grab = כמה התפס תופס
CLIP = dict(ft=(16.0, 62.0, 96.0, 128.0), l=8.0, grab=float(os.environ.get("V3_CLIP_GRAB", "0.3")), z=5.85)
# איפה דופן הגב נשארת בעובי מלא ואין שרוול: סים, מקש עוצמה, USB, והקצה העליון (אוזנייה, אוורור, חלון)
THICK = dict(sim=(-1, SIM["y"] - SIM["l"] / 2 - 1.2, SIM["y"] + SIM["l"] / 2 + 1.2),
             volume=(1, VOLUME["y"] - VOLUME["l"] / 2 - 1.4, VOLUME["y"] + VOLUME["l"] / 2 + 1.4),
             bottom=("y-", -21.0, 21.0), top=("y+", -21.0, 22.0))
TOP_FREE = 8.2              # השרוול מתחיל 8.2 מ"מ מתחת לקצה: בפינות העליונות פינת ה-LCD כמעט נוגעת בדופן
ROCKER_POCKET = 0.5         # הפלנג' של מקש העוצמה שקוע בדופן, כדי לא לגעת במסך הרחב

# 30.10 (המשתמש): בלי מסגרת מעל המסך - השקע נמשך עד הקיר העליון של המגש
screen_cy = from_top(SCREEN_FROM_TOP) - SCREEN_H / 2
keypad_top = from_top(SCREEN_FROM_TOP + SCREEN_H + SCREEN_GAP_TO_KEYS + KEYPAD_DROP)
keypad_x0 = -KEY_COL_W[1] / 2 - KEY_COL_W[0]
selfie_x = SELFIE["x"]
selfie_y = from_top(SELFIE["from_top"] + KEYPAD_DROP)

# קבוע לפי הסובלנות הנומינלית: גרסאות הסובלנות לא משנות את המקשים
KEY_LIMIT_X = (IN_W - 2 * SKIRT_GAP_NOMINAL - 2 * SKIRT_T) / 2 - FLANGE_MARGIN / 2 - KEY_WINDOW_CLEAR - 0.2


def cell_cy(r):
    return keypad_top - sum(KEY_ROW_H[:r]) - KEY_ROW_H[r] / 2


def cell_cx(c):
    return keypad_x0 + sum(KEY_COL_W[:c]) + KEY_COL_W[c] / 2


# עמודות: 3 מקשים ברוחב שווה, רווח KEY_GAP, הקצה החיצוני ב-KEY_RIGHT.
# 18.11 (המשתמש): בגלולה של # (פיגמה) כל המקשים באותה מידה וסימטריים: הקצה הימני של העמודה הימנית
# הוא הקצה העגול של # סביב העדשה, וכל העמודות מצטמצמות אליו (גם בצד שמאל).
KEY_RIGHT = min(KEY_LIMIT_X, HASH_WRAP_X + KEY_H / 2) if HASH["mode"] == "pill" else KEY_LIMIT_X
KEY_W = (KEY_RIGHT - KEY_GAP_X) / 1.5
COL_X = [-(KEY_W + KEY_GAP_X), 0.0, KEY_W + KEY_GAP_X]
KEY_R = KEY_H / 2           # גלולה
# בלוק המספרים: 4 שורות בפסיעה שווה, מהכיפות של 1-2-3 עד השורה התחתונה.
# בגלולה של # השורה התחתונה בגובה העדשה, כדי ש-* 0 # יהיו בקו אחד.
ROW5_Y = selfie_y if HASH["mode"] == "pill" else cell_cy(5) - BOTTOM_ROW_DROP
PITCH = (cell_cy(2) - ROW5_Y) / 3
KEY_GAP = PITCH - KEY_H     # רווח אנכי
ROW_Y = {r: cell_cy(2) - (r - 2) * PITCH for r in range(2, 6)}
# אשכול הניווט: טבעת החצים ממורכזת על כיפת ה-D-pad, שני המקשים בכל צד מיושרים אליה
DOME_BASE_Y = keypad_top - KEY_ROW_H[0]     # כיפת ה-OK
dpad_y = DOME_BASE_Y - NAV_DROP
DPAD_H = 2 * KEY_H + KEY_GAP
ROW_Y[0] = dpad_y + (NAV_H + KEY_GAP) / 2
ROW_Y[1] = dpad_y - (NAV_H + KEY_GAP) / 2
DPAD_D = 17.3                # טבעת החצים: עיגול סימטרי, גדול מרוחב העמודה
# #2: מקשי הניווט ברוחב מלא, והצד הפנימי שלהם עוטף את טבעת החצים בקשת (רווח קבוע KEY_GAP_X)
NAV_LABELS = {KEY_LABELS[0][0], KEY_LABELS[0][2], KEY_LABELS[1][0], KEY_LABELS[1][2]}
DPAD_R = DPAD_D / 2
OK_R = OK_SIZE / 2
dpad_hole = OK_SIZE + 2 * KEY_WINDOW_CLEAR
# קשת מקש # סביב חלון הסלפי: (מקש, פלנג', חלון בחזית, שיפוע חלון)
HASH_ARC_R = SELFIE_WIN / 2 + HASH_WEB + KEY_WINDOW_CLEAR
HASH_ARC = (HASH_ARC_R, SELFIE_WIN / 2 + 0.95, HASH_ARC_R - KEY_WINDOW_CLEAR, HASH_ARC_R - KEY_WINDOW_CLEAR - 0.3)

# [תווית, x, y, רוחב, גובה, רדיוס, סוג, (dx, dy) של הפין מול מרכז המקש]
KEYS = []
PILL_LEGEND_SHIFT = 0.0
for r in range(6):
    for c in range(3):
        lab = KEY_LABELS[r][c]
        if lab == "DPAD":
            continue
        x, y = COL_X[c], ROW_Y[r]
        kw = KEY_W
        kh, kr = KEY_H, KEY_R
        if r < 2:           # מקשי הניווט: כמעט ריבועיים, ממורכזים על העמודה (מתחתם בדיוק מקשי המספרים)
            kw, kh, kr = NAV_W, NAV_H, NAV_R
        nub = (DOME_X[c] - x, DOME_BASE_Y + DOME_Y[r] - y)      # הפין על מרכז הכיפה
        if lab == "*":
            nub = (DOME_STAR_X - x, nub[1])
        if lab == "#":
            # בטלפון המקורי # יושב משמאל לעדשת הסלפי (תמונה 5.10). חלון עגול לעדשה, ומקש # צר
            # שהצד הימני שלו קשת סביב החלון.
            dome = (DOME_HASH_X, DOME_BASE_Y + DOME_Y[r])
            kh = float(HASH["height"])
            kr = min(float(HASH["corner_r"]), kh / 2)
            sw = (PILL_H if HASH["mode"] == "pill" else SELFIE_WIN) - 2 * KEY_WINDOW_CLEAR
            KEYS.append(["selfie", selfie_x, selfie_y, sw, sw, sw / 2, "open", (0, 0)])
            if HASH["mode"] == "pill":
                # הרשומה היא כל הגלולה (החלון בחזית); המקש עצמו נחתך בקשת סביב העדשה (wrap)
                # בדיוק בגודל ובמקום של שאר המקשים בעמודה (סימטרי); הקצה הימני מרוכז על העדשה
                hx0, hx1 = x - kw / 2, x + kw / 2
                hx = (hx0 + hx1) / 2
                PILL_LEGEND_SHIFT = (hx0 + HASH_WRAP_X - HASH_ARC_R) / 2 - hx
                KEYS.append([lab, hx, selfie_y, hx1 - hx0, KEY_H, KEY_H / 2, "key", (dome[0] - hx, dome[1] - selfie_y)])
                continue
            hx0 = x - kw / 2 + float(HASH["left_inset"])
            if HASH["mode"] == "rect":
                hw = float(HASH["width"])
                hx = hx0 + hw / 2
                KEYS.append([lab, hx, y, hw, kh, min(kr, hw / 2), "key", (dome[0] - hx, dome[1] - y)])
                continue
            if HASH["mode"] == "round":
                d = float(HASH["round_d"])
                cx, cy = dome[0] + float(HASH["round_dx"]), dome[1] + float(HASH["round_dy"])
                KEYS.append([lab, cx, cy, d, d, d / 2, "key", (dome[0] - cx, dome[1] - cy)])
                continue
            reach = kh / 2 + abs(y - selfie_y)
            hx1 = selfie_x - math.sqrt(max(HASH_ARC_R ** 2 - reach ** 2, 0.0))
            hw, hx = hx1 - hx0, (hx0 + hx1) / 2
            # הפין בקוטר 2.4 (HASH_NUB_D): לא משיק לאף דופן של החלל (משיק = צלעות פתוחות)
            KEYS.append([lab, hx, y, hw, kh, kr, "key", (dome[0] - hx, dome[1] - y)])
            continue
        KEYS.append([lab, x, y, kw, kh, kr, "key", nub])
# ציר # למעלה: ארוך ככל שיש מקום עד החריץ של 9, ומשאיר פס רשת 0.5 (0.9-1.5 מ"מ)
_hk, _k9 = next(k for k in KEYS if k[0] == "#"), next(k for k in KEYS if k[0] == "9")
HASH_HINGE_L = min(1.5, max(0.9, (_k9[2] - _k9[4] / 2 - 0.4) - (_hk[2] + _hk[4] / 2) - 0.42))
KEYS.append(["", 0.0, dpad_y, DPAD_D, DPAD_D, DPAD_R, "dpad", (0, 0)])
KEYS.append(["", 0.0, dpad_y, OK_SIZE, OK_SIZE, OK_R, "ok", (0, 0)])

HERE = os.path.dirname(os.path.abspath(__file__)) if "__file__" in globals() and __file__ else os.getcwd()
OUT = os.path.join(HERE, "out", "body_v3")
os.makedirs(OUT, exist_ok=True)
SCREEN_IMG = os.path.normpath(os.path.join(HERE, "..", "..", "apps", "Sfarim", "tools", "output", "v3_home5.png"))
ARC_SEGS = 12


# =====================================================================
# כלי גיאומטריה
# =====================================================================
def rr_ring(w, l, r, z, segs=ARC_SEGS):
    r = min(r, w / 2, l / 2)
    cx, cy = w / 2 - r, l / 2 - r
    pts = []
    for (sx, sy, a0) in ((1, 1, 0), (-1, 1, 90), (-1, -1, 180), (1, -1, 270)):
        for i in range(segs + 1):
            a = math.radians(a0 + 90 * i / segs)
            p = (sx * cx + r * math.cos(a), sy * cy + r * math.sin(a), z)
            if not pts or math.dist(p, pts[-1]) > 1e-6:
                pts.append(p)
    if math.dist(pts[0], pts[-1]) <= 1e-6:
        pts.pop()
    return pts


def loft_rings(name, rings, loc=(0, 0, 0)):
    mesh = bpy.data.meshes.new(name)
    bm = bmesh.new()
    vr = [[bm.verts.new(p) for p in ring] for ring in rings]
    n = len(vr[0])
    bm.faces.new(list(reversed(vr[0])))
    bm.faces.new(vr[-1])
    for a, b in zip(vr[:-1], vr[1:]):
        for i in range(n):
            j = (i + 1) % n
            bm.faces.new((a[i], a[j], b[j], b[i]))
    bmesh.ops.recalc_face_normals(bm, faces=bm.faces)
    bm.to_mesh(mesh)
    bm.free()
    obj = bpy.data.objects.new(name, mesh)
    bpy.context.scene.collection.objects.link(obj)
    obj.location = loc
    return obj


def rr_prism(name, w, l, r, z0, z1, loc=(0, 0, 0)):
    return loft_rings(name, [rr_ring(w, l, r, z0), rr_ring(w, l, r, z1)], loc)


def back_edge_curve(aw, az, n=BACK_EDGE_N, steps=28):
    """[(כניסה מהדופן, גובה)] מהגב (z=0) לדופן. סופר-אליפסה: בלי שבירה ובלי קפיצה בעקמומיות."""
    out = []
    for i in range(steps + 1):
        t = math.pi / 2 * (1 - i / steps)
        out.append((aw * (1 - max(math.cos(t), 0.0) ** (2 / n)), az * (1 - max(math.sin(t), 0.0) ** (2 / n))))
    return out


def build_cavity():
    """החלל הפנימי. פינת הגב מעוגלת מבפנים כדי שעובי הדופן בקצה לא יירד מ-BACK_EDGE_MIN_WALL."""
    if BACK_FLAT:
        return rr_prism("cavity", IN_W, IN_L, IN_R, BACK, SPLIT_Z + 1)
    outer = back_edge_curve(BACK_EDGE_A, BACK_EDGE_A, steps=300)
    for k in range(5, 60):
        ai = k * 0.1
        inner = [(WALL + a, BACK + z) for a, z in back_edge_curve(ai, ai, steps=16)]
        if min(math.dist(p, q) for p in inner for q in outer) >= BACK_EDGE_MIN_WALL:
            break
    global CAVITY_FILLET
    CAVITY_FILLET = round(ai, 2)
    prof = inner + [(WALL, SPLIT_Z + 1)]
    return loft_rings("cavity", [rr_ring(BODY_W - 2 * a, BODY_L - 2 * a, max(BODY_R - a, 0.5), z, segs=16) for a, z in prof])


CAVITY_FILLET = 0.0


def rounded_body(name):
    """מסגרת שטוחה (כמו iPhone / Galaxy): צד ישר, עיגול קטן בגב ובחזית."""
    # A1 mini: הגב והחזית מודפסים על המשטח. עיגול שפוגש את המשטח כמעט אופקית יוצא מרושל,
    # ולכן החלק התחתון של כל עיגול (עד 45°) הופך לשיפוע 45° - בלי שכבה שבולטת מעל הקודמת.
    # 23.12: הגב מודפס עם הפתח למטה, ולכן הקצה שלו הוא עקומה חלקה עד הסוף. V3_BACK_FLAT=1 = הגרסה הישנה.
    t0 = 45 if A1MINI else 0
    prof = []
    if BACK_FLAT:
        n, R = 8, BACK_EDGE_R
        prof.append((2 * R * (1 - math.sin(math.radians(45))), 0.0))
        for i in range(n + 1):
            t = math.radians(45 + 45 * i / n)
            prof.append((R - R * math.sin(t), R - R * math.cos(t)))
    else:
        prof += back_edge_curve(BACK_EDGE_A, BACK_EDGE_A)
    n, R = 6, FRONT_EDGE_R
    for i in range(n, -1, -1):
        t = math.radians(t0 + (90 - t0) * i / n)
        prof.append((R - R * math.sin(t), BODY_T - (R - R * math.cos(t))))
    if t0:
        c = R * (1 - math.sin(math.radians(t0)))
        prof.append((2 * c, BODY_T))
    rings = [rr_ring(BODY_W - 2 * a, BODY_L - 2 * a, BODY_R - a, z, segs=16) for a, z in prof]
    return loft_rings(name, rings)


def stadium_cutter(name, length, height, depth, loc, axis):
    if axis == "Y":
        obj = rr_prism(name, length, height, height / 2, -depth / 2, depth / 2)
        obj.rotation_euler = (math.radians(90), 0, 0)
    else:
        obj = rr_prism(name, height, length, height / 2, -depth / 2, depth / 2)
        obj.rotation_euler = (0, math.radians(90), 0)
    obj.location = loc
    return obj


def select_only(obj):
    bpy.context.view_layer.objects.active = obj
    for o in bpy.context.scene.objects:
        if o is not None:
            o.select_set(o == obj)


def boolean(target, others, op):
    others = [o for o in others if o is not None and len(o.data.vertices) > 0]
    if not others:
        return
    coll = bpy.data.collections.new(f"_{op.lower()}_operands")
    bpy.context.scene.collection.children.link(coll)
    for o in others:
        for c in list(o.users_collection):
            c.objects.unlink(o)
        coll.objects.link(o)
    mod = target.modifiers.new(op, "BOOLEAN")
    mod.operation = op
    mod.solver = "EXACT"
    mod.operand_type = "COLLECTION"
    mod.collection = coll
    select_only(target)
    bpy.ops.object.modifier_apply(modifier=mod.name)
    for o in list(coll.objects):
        bpy.data.objects.remove(o, do_unlink=True)
    bpy.data.collections.remove(coll)


def self_fix(obj):
    """פותר חפיפות פנימיות ברשת: בוליאני EXACT עם use_self מול קובייה רחוקה (לא מסיר כלום מהחלק)."""
    far = rr_prism("far", 0.1, 0.1, 0.02, 500, 500.1, loc=(500, 500, 0))
    mod = obj.modifiers.new("selffix", "BOOLEAN")
    mod.operation = "DIFFERENCE"
    mod.solver = "EXACT"
    mod.use_self = True
    mod.object = far
    select_only(obj)
    bpy.ops.object.modifier_apply(modifier=mod.name)
    bpy.data.objects.remove(far, do_unlink=True)
    # קודקודים שנשארו במרחק של מיקרונים זה מזה (שאריות של חיתוך השקע) מתאחדים
    bm = bmesh.new()
    bm.from_mesh(obj.data)
    bmesh.ops.remove_doubles(bm, verts=bm.verts, dist=0.003)
    bmesh.ops.dissolve_degenerate(bm, dist=0.003, edges=bm.edges)
    bm.to_mesh(obj.data)
    bm.free()


def clean_degenerate(obj):
    bm = bmesh.new()
    bm.from_mesh(obj.data)
    bmesh.ops.dissolve_degenerate(bm, dist=1e-4, edges=bm.edges)
    bm.to_mesh(obj.data)
    bm.free()


_fonts = {}


def font(path):
    if path not in _fonts:
        try:
            _fonts[path] = bpy.data.fonts.load(path, check_existing=True)
        except Exception:
            _fonts[path] = None
    return _fonts[path]


def text_mesh(text, size, z_mid, half_depth, font_path=FONT_TEXT, name=None, spacing=1.0):
    """טקסט כרשת סגורה, ממורכז ב-(0,0), בעובי 2*half_depth סביב z_mid."""
    cu = bpy.data.curves.new("label", "FONT")
    cu.body = text
    cu.size = size
    cu.align_x = "CENTER"
    cu.align_y = "CENTER"
    cu.extrude = half_depth
    cu.space_character = spacing
    f = font(font_path)
    if f is not None:
        cu.font = f
    tmp = bpy.data.objects.new("label_tmp", cu)
    bpy.context.scene.collection.objects.link(tmp)
    dg = bpy.context.evaluated_depsgraph_get()
    mesh = bpy.data.meshes.new_from_object(tmp.evaluated_get(dg))
    bpy.data.objects.remove(tmp, do_unlink=True)
    bpy.data.curves.remove(cu)
    bm = bmesh.new()
    bm.from_mesh(mesh)
    bmesh.ops.remove_doubles(bm, verts=bm.verts, dist=1e-4)
    bmesh.ops.recalc_face_normals(bm, faces=bm.faces)
    bm.to_mesh(mesh)
    bm.free()
    obj = bpy.data.objects.new(name or f"label_{text}", mesh)
    bpy.context.scene.collection.objects.link(obj)
    obj.location = (0, 0, z_mid)
    return obj


def is_icon(lab):
    return len(lab) == 1 and ord(lab) >= 0xE000


def legend_size(lab):
    if is_icon(lab):
        return 4.4
    if lab == "*":
        return 7.4
    return 5.8


def clear_scene():
    bpy.ops.wm.read_factory_settings(use_empty=True)
    s = bpy.context.scene
    s.unit_settings.system = "METRIC"
    s.unit_settings.scale_length = 0.001
    s.unit_settings.length_unit = "MILLIMETERS"


def chamfer_cutter(name, w, l, r, z_face, inward, c, loc=(0, 0, 0)):
    rings = [rr_ring(w + 2 * c + 2, l + 2 * c + 2, r + c + 1, z_face - inward * 1.0),
             rr_ring(w + 2 * c, l + 2 * c, r + c, z_face),
             rr_ring(w, l, max(r, 0.3), z_face + inward * c)]
    if inward < 0:
        rings.reverse()
    return loft_rings(name, rings, loc)


def finger_dimple():
    w, l, d, s = FINGER["w"], FINGER["l"], FINGER["depth"], FINGER["slope"]
    rings = [rr_ring(w + 2, l + 2, (w + 2) / 2, -1.0),
             rr_ring(w, l, w / 2, 0.0),
             rr_ring(w - 2 * s, l - 2 * s, (w - 2 * s) / 2, d)]
    return loft_rings("finger_dimple", rings, (0, from_top(FINGER["from_top"]), 0))


def ftr_outlines(segs=24):
    """סמל ה-FTR כשלושה מצולעים (f, t, r) ביחידות של 104×112, ציר y כלפי מטה.
    זהה לקווים ב-marketing/*/fos-data.js (FOS.LOGO): עובי 10, קצוות ישרים."""
    def arc(cx, cy, r, a0, a1):
        return [(cx + r * math.cos(math.radians(a0 + (a1 - a0) * i / segs)),
                 cy + r * math.sin(math.radians(a0 + (a1 - a0) * i / segs))) for i in range(segs + 1)]

    f = ([(0, 107)] + arc(21.5, 23.5, 21.5, 180, 360) + [(43, 28), (33, 28)] + arc(21.5, 23.5, 11.5, 360, 180)
         + [(10, 53), (27, 53), (27, 63), (10, 63), (10, 107)])
    t = ([(33, 35), (43, 35), (43, 53), (60, 53), (60, 63), (43, 63)] + arc(54.5, 90.48, 11.5, 180, 0)
         + [(66, 85.8), (76, 85.8)] + arc(54.5, 90.48, 21.5, 0, 180))
    # הכתף של ה-r נבלעת בגזע עד x=76, ומשם הקשת החיצונית ממשיכה לבדה
    join = 180 + math.degrees(math.acos(28 / 38))
    r = ([(66, 0), (66, 80), (76, 80)] + arc(104, 40, 28, 180, 270) + arc(104, 40, 38, 270, join) + [(76, 0)])
    return f, t, r


def ftr_centroid_x():
    """מרכז השטח של הסמל (ביחידות 104), בקירוב: סכום שלוש האותיות, בלי לנכות חפיפות זעירות."""
    sa = sx = 0.0
    for pts in ftr_outlines():
        a = cx = 0.0
        for (x0, y0), (x1, y1) in zip(pts, pts[1:] + pts[:1]):
            c = x0 * y1 - x1 * y0
            a += c / 2
            cx += (x0 + x1) * c / 6
        sa, sx = sa + abs(a), sx + (cx if a > 0 else -cx)
    return sx / sa


def ftr_logo_cutters():
    """החותכים של הסמל בגב, בתמונת ראי כדי שייקרא נכון מאחור."""
    k, y0, d = LOGO["h"] / 112, from_top(LOGO["from_top"]), LOGO["depth"]
    cx = 52 + (ftr_centroid_x() - 52) * LOGO["optical"]
    cutters = []
    for name, pts in zip("ftr", ftr_outlines()):
        xy = [((cx - u) * k, y0 + (56 - v) * k) for u, v in pts]
        cutters.append(loft_rings(f"logo_{name}", [[(x, y, z) for x, y in xy] for z in (-d, d)]))
    return cutters


# =====================================================================
# החלקים
# =====================================================================
def sim_cutter():
    return stadium_cutter("sim", SIM["l"], SIM["h"], 2 * (BODY_W / 2 - SIM_IN_X) + 1.6, (-BODY_W / 2, SIM["y"], SIM["z"]), "X")


def sim_flare():
    """הפתח מתרחב כלפי חוץ, כדי שהאצבע תגיע לפני המגירה, שיושבים 1 מ"מ בתוך הדופן."""
    w, h, f, d = SIM["l"], SIM["h"], SIM_FLARE, SIM_FACE_X + BODY_W / 2
    o = loft_rings("sim_flare", [rr_ring(h + 2 * f, w + 2 * f, h / 2 + f, -1.0), rr_ring(h + 2 * f, w + 2 * f, h / 2 + f, 0.0),
                                 rr_ring(h, w, h / 2, d)])
    o.rotation_euler = (0, math.radians(90), 0)
    o.location = (-BODY_W / 2, SIM["y"], SIM["z"])
    return o


def port_cutters():
    """הפתחים בדופן הגב. 3.3: השרוול של החזית לא מגיע אליהם (THICK), ולכן החזית לא צריכה חיתוכים."""
    depth = 2 * WALL + 1.6
    tw, th = TOP_WINDOW["w"], TOP_WINDOW["h"]
    return [
        stadium_cutter("usb", USB["w"], USB["h"], depth, (USB["x"], -BODY_L / 2, PORT_Z), "Y"),
        stadium_cutter("mic", MIC["d"], MIC["d"], depth, (MIC["x"], -BODY_L / 2, PORT_Z), "Y"),
        stadium_cutter("top_window", tw, th, depth, (TOP_WINDOW["x"], BODY_L / 2, PORT_Z), "Y"),
        # מעל החלון היה נשאר פס של 0.1: פותחים אותו עד התפר
        rr_prism("top_window_up", tw - th + 4.0, depth, 0.05, PORT_Z + 1.0, SEAM_Z + 1, loc=(TOP_WINDOW["x"], BODY_L / 2, 0)),
        sim_cutter(), sim_flare(),
        stadium_cutter("volume", VOLUME["l"], VOLUME["h"], depth, (BODY_W / 2, VOLUME["y"], PORT_Z), "X"),
        usb_chamfer(),
    ]


def usb_chamfer():
    """#40: שיפוע 45° סביב פתח ה-USB-C מבחוץ."""
    w, h, c = USB["w"], USB["h"], USB_CHAMFER
    obj = loft_rings("usb_chamfer", [rr_ring(w, h, h / 2, -0.4), rr_ring(w + 2 * c, h + 2 * c, h / 2 + c, 0.0),
                                      rr_ring(w + 2 * c + 2, h + 2 * c + 2, h / 2 + c + 1, 1.0)])
    obj.rotation_euler = (math.radians(90), 0, 0)
    obj.location = (USB["x"], -BODY_L / 2, PORT_Z)
    return obj


def build_back_housing(grab=None):
    tub = rounded_body("back_housing")
    boolean(tub, [rr_prism("below_split", BODY_W + 10, BODY_L + 10, 1, -1, SEAM_Z)], "INTERSECT")
    # טבעת בולטת 0.6 מ"מ סביב כל חור (מצלמה ופנס)
    for name, cy, d in REAR_HOLES:
        if CAM_RAISE <= 0:   # A1 mini: הגב על המשטח, בלי בליטה
            break
        od = d + CAM_RING * 2
        island = loft_rings(f"{name}_ring", [rr_ring(od, od, od / 2, 0.5),
                                             rr_ring(od, od, od / 2, -CAM_RAISE + 0.25),
                                             rr_ring(od - 0.5, od - 0.5, od / 2 - 0.25, -CAM_RAISE)],
                            loc=(REAR_CAM["x"], cy, 0))
        boolean(tub, [island], "UNION")
    cutters = port_cutters() + seam_vents() + clip_grooves(grab) + [
        build_cavity(),
        lap_cutter(),
        # העיגול הפנימי נחתך ליד הפלנג' של מקש העוצמה (הדופן שם נשארת 1.4)
        rr_prism("rocker_room_b", 4.0, VOLUME["l"] + 2.4, 0.3, PORT_Z - (VOLUME["h"] + 0.8) / 2 - 0.35, SPLIT_Z + 1,
                 loc=(IN_W / 2 - 2.0, VOLUME["y"], 0)),
        rr_prism("rocker_pocket", 2.0, VOLUME["l"] + 2.0, 0.3, PORT_Z - (VOLUME["h"] + 0.8) / 2 - 0.3, SEAM_Z + 1,
                 loc=(IN_W / 2 + ROCKER_POCKET - 1.0, VOLUME["y"], 0)),
    ] + ftr_logo_cutters() + [rr_prism(name, d, d, d / 2, -2, BACK + 1, loc=(REAR_CAM["x"], cy, 0)) for name, cy, d in REAR_HOLES]
    boolean(tub, cutters, "DIFFERENCE")
    adds = [rr_prism(f"bat_rib{i}", BATTERY_RIBS["l"], BATTERY_RIBS["w"], BATTERY_RIBS["w"] / 2, BACK - 0.01,
                     BACK + BATTERY_RIBS["h"], loc=(0, by, 0)) for i, by in enumerate(BATTERY_RIBS["y"])]
    if LANYARD:   # עמוד לשרוך בפינה התחתונה-שמאלית, מאחורי החריץ בתפר
        ly = -IN_L / 2 + LANYARD["post_in"]
        adds.append(rr_prism("lanyard_post", LANYARD["post_d"], LANYARD["post_d"], LANYARD["post_d"] / 2, BACK - 0.01,
                             SPLIT_Z - SKIRT_H - 0.3, loc=(LANYARD["x"], ly, 0)))
    block = slab("sim_block", -IN_W / 2 - 0.15, -SIM_IN_X, THICK["sim"][1], THICK["sim"][2], 2.2, SEAM_Z)
    boolean(block, [sim_cutter()], "DIFFERENCE")
    adds.append(block)
    if SOC_ZONE:
        adds.append(rr_prism("soc_pad", SOC_ZONE["w"], SOC_ZONE["l"], 1.0, BACK - 0.01, BACK_SOC,
                             loc=(SOC_ZONE["x"], SOC_ZONE["y"], 0)))
    if adds:
        boolean(tub, adds, "UNION")
    boolean(tub, inside_marks(), "DIFFERENCE")
    clean_degenerate(tub)
    return tub


def tray_outline(w, y0, y1, r_top, r_bot, z, segs=ARC_SEGS):
    """מלבן מ-y0 עד y1 עם רדיוס פינות אחר למעלה (כמו הגוף) ולמטה."""
    pts = []
    for sx, cy, r, a0 in ((1, y1 - r_top, r_top, 0), (-1, y1 - r_top, r_top, 90),
                          (-1, y0 + r_bot, r_bot, 180), (1, y0 + r_bot, r_bot, 270)):
        for i in range(segs + 1):
            a = math.radians(a0 + 90 * i / segs)
            pts.append((sx * (w / 2 - r) + r * math.cos(a), cy + r * math.sin(a), z))
    return pts


def tray_loft(name, w, y0, y1, r_top, r_bot, prof):
    """prof: [(כניסה, גובה)] מלמטה למעלה."""
    return loft_rings(name, [tray_outline(w - 2 * a, y0 + a, y1 - a, max(r_top - a, 0.2), max(r_bot - a, 0.2), z)
                             for a, z in prof])




def screen_pocket():
    """מושב הזכוכית: (רוחב, y תחתון, y עליון)."""
    g = GLASS_GAP
    return GLASS["w"] + 2 * g, from_top(GLASS["top"] + GLASS["h"] + g), from_top(GLASS["top"] - g)


def lcd_pocket():
    """הפתח של ה-LCD בתוך השפה: (רוחב, y תחתון, y עליון)."""
    return (LCD["w"] + 2 * LCD_GAP, from_top(GLASS["top"] + GLASS["h"] - LCD["bottom"] + LCD_GAP),
            screen_pocket()[2] - SEAT_TOP_LEDGE)


def triangle_ring(z):
    """מעבר הכבל בלוחית: משולש ישר זווית עם פינות מעוגלות; הזווית הישרה למעלה, בצד החיצוני."""
    t = CABLE_TRI
    x = 26.1 - t["edge"]
    y = from_top(t["top"])
    v = [(x, y), (x - t["w"], y), (x, y - t["l"])]
    pts = []
    for i in range(3):
        p, a, b = Vector(v[i]), Vector(v[i - 1]), Vector(v[(i + 1) % 3])
        da, db = (a - p).normalized(), (b - p).normalized()
        half = da.angle(db) / 2
        c = p + (da + db).normalized() * (t["r"] / math.sin(half))
        s0, s1 = p + da * (t["r"] / math.tan(half)), p + db * (t["r"] / math.tan(half))
        a0, a1 = math.atan2(*(s0 - c).yx), math.atan2(*(s1 - c).yx)
        d = (a1 - a0 + math.pi) % (2 * math.pi) - math.pi
        pts += [(c.x + t["r"] * math.cos(a0 + d * k / 10), c.y + t["r"] * math.sin(a0 + d * k / 10)) for k in range(11)]
    pts = [(px * CABLE_SIDE, py) for px, py in pts]
    area = sum(p[0] * q[1] - q[0] * p[1] for p, q in zip(pts, pts[1:] + pts[:1]))
    return [(px, py, z) for px, py in (pts if area > 0 else pts[::-1])]


def slab(name, x0, x1, y0, y1, z0, z1, r=0.02):
    return rr_prism(name, x1 - x0, y1 - y0, r, z0, z1, loc=((x0 + x1) / 2, (y0 + y1) / 2, 0))


def thick_zones(grow=0.0):
    """האזורים שבהם דופן הגב בעובי מלא (grow: השרוול נעצר קצת לפניהם)."""
    out = []
    for name, (side, a, b) in THICK.items():
        a, b = a - grow, b + grow
        if side in (-1, 1):
            inner = SIM_IN_X if name == "sim" else IN_W / 2
            x = sorted((side * (inner - 0.05 - grow / 2), side * (BODY_W / 2 + 2)))
            out.append(slab("thick_" + name, x[0], x[1], a, b, -1, SEAM_Z + (0 if grow else 2)))
        else:
            k = 1 if side == "y+" else -1
            edge = SLV_IN_L / 2 - 0.1 if grow and k < 0 else IN_L / 2 - 0.05 - grow / 2    # למטה מורידים את כל השרוול
            y = sorted((k * edge, k * (BODY_L / 2 + 2)))
            out.append(slab("thick_" + name, a, b, y[0], y[1], -1, SEAM_Z + (0 if grow else 2)))
    return out


def lap_cutter():
    """מדלל את דופן הגב מ-LAP_Z עד התפר, במקום שבו נכנס השרוול של החזית. מדרגה של 45° (מודפס עם הפתח למטה)."""
    d = WALL - LAP_T
    o = loft_rings("lap", [rr_ring(IN_W - 1, IN_L - 1, IN_R - 0.5, LAP_Z - d - 0.5), rr_ring(IN_W, IN_L, IN_R, LAP_Z - d),
                           rr_ring(LAP_IN_W, LAP_IN_L, LAP_IN_R, LAP_Z), rr_ring(LAP_IN_W, LAP_IN_L, LAP_IN_R, SEAM_Z + 1)])
    boolean(o, thick_zones(), "DIFFERENCE")
    return o


def clip_prism(name, side, y, face, prof, l):
    """פרופיל (כמה החוצה, z) נמשך לאורך y."""
    pts = [(side * (face + a), z) for a, z in prof]
    area = sum(p[0] * q[1] - q[0] * p[1] for p, q in zip(pts, pts[1:] + pts[:1]))
    if area > 0:
        pts = pts[::-1]
    return loft_rings(name, [[(x, yy, z) for x, z in pts] for yy in (y - l / 2, y + l / 2)])


def clip_bumps(grab=None):
    g, z, face = (CLIP["grab"] if grab is None else grab), CLIP["z"], SLV_OUT_W / 2
    d = SKIRT_GAP + g
    prof = [(-0.3, z + 0.1 + d + 0.3), (d, z + 0.1), (d, z - 0.1), (-0.3, z - 0.1 - 1.05 * (d + 0.3))]
    return [clip_prism(f"clip{sd}{i}", sd, from_top(t), face, prof, CLIP["l"]) for i, t in enumerate(CLIP["ft"]) for sd in (-1, 1)]


def clip_grooves(grab=None):
    g, z, face = (CLIP["grab"] if grab is None else grab), CLIP["z"], LAP_IN_W / 2
    d, c = g + 0.05, 0.1
    prof = [(-0.3, z + 0.1 + c + d + 0.3), (d, z + 0.1 + c), (d, z - 0.1 - c), (-0.3, z - 0.1 - c - 1.05 * (d + 0.3))]
    return [clip_prism(f"groove{sd}{i}", sd, from_top(t), face, prof, CLIP["l"] + 0.8) for i, t in enumerate(CLIP["ft"])
            for sd in (-1, 1)]


def build_bosses():
    """תושבות לשלושת הברגים המקוריים, יורדות מהלוחית אל הלוח. מחזיר (להוסיף, לחתוך)."""
    B, add, cut = BOSS, [], []
    for pid, (x, y) in BOARD_POSTS.items():
        d, f = B["od"], B["foot"]
        add.append(loft_rings(f"boss_{pid}", [rr_ring(d, d, d / 2, PLATE_Z0 - B["h"]), rr_ring(d, d, d / 2, PLATE_Z0 - B["foot_h"]),
                                               rr_ring(f, f, f / 2, PLATE_Z0), rr_ring(f, f, f / 2, PLATE_Z0 + 0.1)], (x, y, 0)))
        p = B["pilot"]
        cut.append(rr_prism(f"pilot_{pid}", p, p, p / 2, PLATE_Z0 - B["h"] - 1, PLATE_Z1 - B["floor"], loc=(x, y, 0)))
    return add, cut


def inside_marks():
    """סימנים חרוטים בפנים הגב (נראים כשמסתכלים לתוכו): פינות של כל אזור, עיגול מול כל מגע, ומספר."""
    z0, z1 = BACK - MARK_DEPTH, BACK + 1
    out = []

    for num, a in ANTENNAS.items():
        (x0, x1), (t0, t1) = a["x"], a["ft"]
        ya, yb, ml = from_top(t1), from_top(t0), a.get("mark", MARK_LEN)
        for cx, sx in ((x0, 1), (x1, -1)):
            for cy, sy in ((ya, 1), (yb, -1)):
                if abs(cx) > IN_W / 2 - 1.5 or abs(cy) > IN_L / 2 - 1.5:
                    continue        # על העיגול הפנימי: שם הדופן היא הסימן
                pts = [(0, 0), (ml, 0), (ml, MARK_W), (MARK_W, MARK_W), (MARK_W, ml), (0, ml)]
                pts = [(cx + sx * px, cy + sy * py) for px, py in pts]
                out.append(poly_prism("corner", pts if sx * sy > 0 else pts[::-1], z0, z1))
        for px, pt in a["contacts"]:
            out.append(rr_prism("dot", 1.6, 1.6, 0.8, z0, z1, loc=(px, from_top(pt), 0)))
        t = text_mesh(str(num), 4.4, BACK, MARK_DEPTH, FONT_TEXT, name=f"zone{num}")
        t.location.x, t.location.y = a["label"][0], from_top(a["label"][1])
        out.append(t)
    return out


def seam_vents():
    """חריץ אוורור בקו החיבור, בשפת דופן הגב (נראה כמו התפר). מאחוריו אין שרוול (THICK), אז הוא פתוח פנימה."""
    return [rr_prism(f"seam_vent{i}", x1 - x0, 2 * WALL + 1.6, 0.2, SEAM_Z - SEAM_VENT_H, SEAM_Z + 1, loc=((x0 + x1) / 2, y, 0))
            for i, (y, x0, x1) in enumerate(SEAM_VENTS)]


def sleeve_gaps():
    """איפה לשרוול אסור להיות: מול הדופן העבה, ובקצה העליון (הלוחית עצמה נשארת)."""
    out = []
    out += thick_zones(0.3)
    out.append(slab("sim_side", -BODY_W / 2 - 1, 0.05 - lcd_pocket()[0] / 2, THICK["sim"][1] - 0.3, THICK["sim"][2] + 0.3, PLATE_Z1, SEAM_Z))
    out.append(slab("top_free", -BODY_W, BODY_W, from_top(TOP_FREE), BODY_L, PLATE_Z1, SEAM_Z))
    return out


def build_front_housing(grab=None):
    """החזית היא השלד: מסגרת עם מושב לזכוכית, לוחית מאחורי המסך, תושבות לברגים, ושרוול עם תפסים לגב."""
    sw, sy0, sy1 = screen_pocket()
    lw, ly0, ly1 = lcd_pocket()
    bar0 = ly0 - SCREEN_BAR                 # הקצה התחתון של הקיר שבין המסך למקלדת
    big = BODY_W
    plate = rounded_body("front_housing")
    boolean(plate, [rr_prism("above_split", BODY_W + 10, BODY_L + 10, 1, SEAM_Z, BODY_T + 1)], "INTERSECT")
    sleeve = loft_rings("sleeve", [rr_ring(SLV_OUT_W - 2 * a, SLV_OUT_L - 2 * a, SLV_OUT_R - a, z)
                                   for a, z in ((0.25, PLATE_Z0), (0.0, PLATE_Z0 + 0.25), (0.0, SEAM_Z + 0.05))])
    # חלל המקלדת, חלל ה-LCD, ומה שמעל הלוחית בקצה העליון
    keys_room = rr_prism("keys_room", SLV_IN_W, SLV_IN_L, SLV_IN_R, 0, SPLIT_Z)
    boolean(keys_room, [slab("kr", -big, big, bar0, BODY_L, -1, 20)], "DIFFERENCE")
    # עוגנים שמחברים את הקיר ללוח החזית בין מקשי הניווט לטבעת
    for sd in (-1, 1):
        boolean(keys_room, [slab("gusset", *sorted((sd * 4.9, sd * 10.2)), from_top(88.5 + NAV_DROP), bar0 + 1, 6.2, 20)], "DIFFERENCE")
    # גב לפס שבין הזכוכית למקשים: רק מ-BAR_BACK_Z ומעלה, לא נוגע במקשים ולא בפלנג' של הטבעת
    backs = [slab("bar_back", -big, big, dpad_y + DPAD_R + FLANGE_MARGIN / 2 + 0.15, bar0 + 1, BAR_BACK_Z, 20)]
    backs += [slab("bar_back_k", x - w / 2 - 0.4, x + w / 2 + 0.4, y + h / 2 + KEY_WINDOW_CLEAR + 0.05, bar0 + 1, BAR_BACK_Z, 20)
              for lab, x, y, w, h, *_ in KEYS if lab in (KEY_LABELS[0][0], KEY_LABELS[0][2])]
    for b in backs:
        boolean(keys_room, [b], "DIFFERENCE")
    boolean(plate, [sleeve], "UNION")
    lcd = tray_loft("lcd_room", lw, ly0, ly1, 2.5, 0.4, [(0, PLATE_Z1), (0, LEDGE_Z + 0.5)])
    boolean(plate, [keys_room, lcd] + sleeve_gaps(), "DIFFERENCE")
    adds, cutters = build_bosses()
    for i, rx in enumerate((-19.0, -10.8, 19.0)):       # צלעות בין הלוחית לשפה העליונה
        adds.append(slab(f"rib{i}", rx - 0.6, rx + 0.6, ly1 - 0.05, from_top(1.65), PLATE_Z1 - 0.1, SEAM_Z + 0.1))
    F = SIDE_FLEX
    flex_x = IN_W / 2 - 1.4 - F["gap"]      # קצה הפינים של מקש העוצמה, פחות עובי הכבל והמתג
    adds.append(slab("flex_lip", flex_x - F["t"], flex_x, VOLUME["y"] - F["l"] / 2, VOLUME["y"] + F["l"] / 2, F["z0"], PLATE_Z0 + 0.1))
    boolean(plate, adds + clip_bumps(grab), "UNION")

    cutters.append(tray_loft("glass_seat", sw, sy0, sy1, GLASS["r_top"] + GLASS_GAP, GLASS["r_bot"], [(0, LEDGE_Z), (0, BODY_T + 1)]))
    cutters.append(slab("notch", -NOTCH_W / 2, NOTCH_W / 2, ly1 - 1, from_top(1.65), SEAM_Z - 0.6, LEDGE_Z + 0.5))
    s = SOUND_SLOT
    cutters.append(slab("sound", s["x0"], s["x1"], from_top(s["t1"]), from_top(s["t0"]), PLATE_Z0 - 1, PLATE_Z1 + 0.5, 0.6))
    cutters.append(loft_rings("cable_tri", [triangle_ring(PLATE_Z0 - 1), triangle_ring(PLATE_Z1 + 0.5)]))
    # מקום למגירת הסים מתחת ללוחית, ולפינים של מקש העוצמה לידה
    sx0 = SIM_FACE_X
    cutters.append(slab("sim_room", sx0 - 1, sx0 + SIM_BLADE_IN, SIM["y"] - SIM["l"] / 2 - 2, SIM["y"] + SIM["l"] / 2 + 2,
                        PLATE_Z0 - 1, PLATE_Z1 - PLATE_SIM_T, 0.5))
    cutters.append(slab("rocker_room", flex_x, IN_W / 2 + 4, VOLUME["y"] - VOLUME["l"] / 2 - 1.7,
                        VOLUME["y"] + VOLUME["l"] / 2 + 1.7, 0, SEAM_Z, 0.3))
    for lab, x, y, w, h, r, kind, _ in KEYS:
        if kind == "ok":
            continue        # ה-OK בולט דרך החלון של טבעת החצים
        if kind == "open" and HASH["mode"] == "pill":
            continue        # החלון של העדשה הוא הקצה הימני של חלון הגלולה של #
        c = KEY_WINDOW_CLEAR
        if lab == "#" and HASH["mode"] == "pill":       # החלון נמשך עד העדשה, המקש נשאר במקומו
            x0, x1 = x - w / 2, selfie_x + h / 2
            x, w = (x0 + x1) / 2, x1 - x0
        win = rr_prism(f"win_{kind}", w + 2 * c, h + 2 * c, r + c, SPLIT_Z - 1, BODY_T + 1, loc=(x, y, 0))
        # שיפוע 0.3 בשפת החלון: הגשרים בין המקשים נראים כמו מסגרת מדויקת ולא כמו חיתוך
        # בצד של הזכוכית אין שיפוע (הפס שם דק): השיפוע של השורה העליונה והטבעת קצר ב-0.3 ויורד 0.15
        ct = 0.3 if kind == "dpad" or lab in (KEY_LABELS[0][0], KEY_LABELS[0][2]) else 0.0
        cr = ct / 2 if kind == "dpad" else 0.0
        wch = chamfer_cutter(f"win_ch_{kind}", w + 2 * (c - cr), h + 2 * c - ct, r + c - cr, BODY_T, -1, 0.3, loc=(x, y - ct / 2, 0))
        if lab == "#" and HASH["mode"] == "arc":      # החלון של # נעצר בקשת, ומשאיר גשר HASH_WEB לחלון הסלפי
            _, _, r_win, r_wch = HASH_ARC
            boolean(win, [rr_prism("arc_w", 2 * r_win, 2 * r_win, r_win, SPLIT_Z - 2, BODY_T + 2,
                                   loc=(selfie_x - x, selfie_y - y, 0))], "DIFFERENCE")
            boolean(wch, [rr_prism("arc_wc", 2 * r_wch, 2 * r_wch, r_wch, SPLIT_Z - 2, BODY_T + 2,
                                   loc=(selfie_x - x, selfie_y - y, 0))], "DIFFERENCE")
        cutters += [win, wch]
    boolean(plate, cutters, "DIFFERENCE")
    clean_degenerate(plate)
    return plate


def chamfered_cap(name, w, h, r, z0, z1, c=KEY_TOP_CHAMFER):
    """מקש עם קצה עליון מעוגל ברדיוס c (רבע עיגול), לא שיפוע חד."""
    rings = [rr_ring(w, h, r, z0)]
    for i in range(7):
        t = math.radians(90 * i / 6)
        a = c * (1 - math.cos(t))
        rings.append(rr_ring(w - 2 * a, h - 2 * a, max(r - a, 0.3), z1 - c + c * math.sin(t)))
    return loft_rings(name, rings)


def key_heights():
    z_flange = KEY_NUB_H
    return z_flange, z_flange + FLANGE_H, KEY_NUB_H + FLANGE_H + FRONT + KEY_PROTRUDE


# אותיות לפי המקלדת הישראלית: עברית מעל, לועזית מתחת
KEY_LETTERS = {"2": ("דהו", "ABC"), "3": ("אבג", "DEF"), "4": ("מנ", "GHI"), "5": ("יכל", "JKL"),
               "6": ("זחט", "MNO"), "7": ("רשת", "PQRS"), "8": ("צק", "TUV"), "9": ("סעפ", "WXYZ")}


def legend_parts(lab):
    """[(טקסט, גודל, dx, dy, גופן)]. העברית הפוכה כי Blender כותב משמאל לימין (נבדק).
    #12: כל הספרות ממורכזות על אותו טור (x=-3.3), כך שהן מיושרות כמו ספרות טבלאיות."""
    if is_icon(lab):
        return [(lab, 4.3, 0.0, 0.0, FONT_ICON)]
    if lab == "#":      # מעוצב בארטיפקט (hash_key.json)
        t = str(HASH["legend"])
        return [(t, float(HASH["legend_size"]), float(HASH["legend_dx"]) + PILL_LEGEND_SHIFT, float(HASH["legend_dy"]),
                 HASH_FONT)] if t else []
    if A1MINI and not A1_LETTERS:   # A1 mini: רק הספרה, במרכז (האותיות הקטנות לא יוצאות בפיה 0.4)
        return [(lab, 7.4 if lab == "*" else 5.8, 0.0, 0.0, FONT_TEXT)]
    if lab in KEY_LETTERS:
        he, en = KEY_LETTERS[lab]
        return [(lab, 5.8, -3.3, 0.0, FONT_TEXT),
                (he[::-1], 2.7, 3.2, 1.15, FONT_TEXT),
                (en, 2.2, 3.2, -1.35, FONT_TEXT)]
    if lab == "1":      # #9: דואר קולי
        return [(lab, 5.8, -3.3, 0.0, FONT_TEXT), ("voicemail", 1.0, 3.2, 0.0, "GEO")]
    if lab == "0":      # #8: רווח
        return [(lab, 5.8, -3.3, 0.0, FONT_TEXT), ("space", 1.0, 3.2, -0.2, "GEO")]
    if lab == "*":      # #10: + לחיוג בינלאומי
        return [(lab, 7.4, -3.3, 0.0, FONT_TEXT), ("+", 3.6, 3.2, 0.1, FONT_TEXT)]
    return [(lab, 5.8, 0.0, 0.0, FONT_TEXT)]


def poly_prism(name, pts, z0, z1):
    """מנסרה ממצולע סגור (נגד כיוון השעון)."""
    mesh = bpy.data.meshes.new(name)
    bm = bmesh.new()
    bot = [bm.verts.new((x, y, z0)) for x, y in pts]
    top = [bm.verts.new((x, y, z1)) for x, y in pts]
    bm.faces.new(list(reversed(bot)))
    bm.faces.new(top)
    n = len(pts)
    for i in range(n):
        j = (i + 1) % n
        bm.faces.new((bot[i], bot[j], top[j], top[i]))
    bmesh.ops.recalc_face_normals(bm, faces=bm.faces)
    bm.to_mesh(mesh)
    bm.free()
    obj = bpy.data.objects.new(name, mesh)
    bpy.context.scene.collection.objects.link(obj)
    return obj


def geo_glyph(kind, z0, z1, name):
    """סמלים שאין בגופן, כקווים בעובי 0.4 (מודפסים בפיה 0.2)."""
    if kind == "space":     # צורת U אחת (בלי איחוד של פסים: האיחוד השאיר חפיפות זעירות)
        pts = [(-1.3, -0.8), (1.3, -0.8), (1.3, 0.3), (0.9, 0.3), (0.9, -0.4), (-0.9, -0.4), (-0.9, 0.3), (-1.3, 0.3)]
        return poly_prism(name, pts, z0, z1)
    else:   # voicemail: שתי טבעות ופס מתחת
        parts = []
        for i, sx in enumerate((-1.05, 1.05)):
            ring = rr_prism(f"{name}c{i}", 1.8, 1.8, 0.9, z0, z1, loc=(sx, 0.1, 0))
            boolean(ring, [rr_prism(f"{name}h{i}", 1.0, 1.0, 0.5, z0 - 1, z1 + 1, loc=(sx, 0.1, 0))], "DIFFERENCE")
            parts.append(ring)
        parts.append(rr_prism(name + "bar", 2.1, 0.4, 0.1, z0, z1, loc=(0, -0.55, 0)))
    base = parts[0]
    boolean(base, parts[1:], "UNION")
    base.name = name
    return base


def icon_shape(ch, z0, z1, name):
    """אייקון מקש ממצולעים (fonts/key_icons.json), כשאין Segoe Fluent Icons במחשב."""
    key, size = {"\ue700": ("menu", 3.4), "\ue72b": ("back", 3.5), "\ue717": ("call", 3.5), "\ue778": ("end", 4.0)}[ch]

    def ring(pts):
        pts = [(x * size, y * size) for x, y in pts]
        area = sum(a[0] * b[1] - b[0] * a[1] for a, b in zip(pts, pts[1:] + pts[:1]))
        return pts if area > 0 else pts[::-1]

    objs = []
    for k, part in enumerate(ICON_SHAPES[key]):
        o = poly_prism(f"{name}_{k}", ring(part["ext"]), z0, z1)
        boolean(o, [poly_prism(f"{name}_{k}h{j}", ring(h), z0 - 0.5, z1 + 0.5) for j, h in enumerate(part["holes"])],
                "DIFFERENCE")
        objs.append(o)
    boolean(objs[0], objs[1:], "UNION")
    objs[0].name = name
    return objs[0]


def legend_meshes(lab, z0, z1, name):
    objs = []
    for i, (t, size, dx, dy, fp) in enumerate(legend_parts(lab)):
        if fp == "GEO":
            o = geo_glyph(t, z0, z1, f"{name}{i}")
        elif fp == FONT_ICON and ICON_SHAPES:
            o = icon_shape(t, z0, z1, f"{name}{i}")
        else:
            # אותיות קטנות: ריווח 1.12 כדי שהאותיות לא ייגעו זו בזו (ל ו-כ נגעו)
            o = text_mesh(t, size, (z0 + z1) / 2, (z1 - z0) / 2, fp, name=f"{name}{i}",
                          spacing=1.12 if size < 3 else 1.0)
        if fp == FONT_ICON:     # גופן האייקונים לא ממורכז לפי תיבת הגבולות שלו: ממרכזים לפי הרשת עצמה
            xs = [v.co.x for v in o.data.vertices]
            ys = [v.co.y for v in o.data.vertices]
            o.data.transform(Matrix.Translation((-(min(xs) + max(xs)) / 2, -(min(ys) + max(ys)) / 2, 0)))
        if lab == "#" and fp != "GEO":
            # בחלק מהגופנים הסימן # בנוי מקווים חופפים: איחוד עצמי לפני הבוליאני
            self_fix(o)
        if lab == "#" and float(HASH["legend_rot"]):
            o.rotation_euler = (0, 0, math.radians(float(HASH["legend_rot"])))
        o.location.x, o.location.y = o.location.x + dx, o.location.y + dy
        if lab in NAV_LABELS:   # האייקון זז קצת החוצה, הרחק מהקשת
            o.location.x += legend_nav_shift
        objs.append(o)
    return objs


legend_nav_shift = 0.0


def dish_cutter(zt, name, u=160):
    """#1: כדור גדול שחותך שקע של KEY_DISH במרכז המקש."""
    mesh = bpy.data.meshes.new(name)
    bm = bmesh.new()
    bmesh.ops.create_uvsphere(bm, u_segments=u, v_segments=u // 2, radius=KEY_DISH_R)
    bm.to_mesh(mesh)
    bm.free()
    obj = bpy.data.objects.new(name, mesh)
    bpy.context.scene.collection.objects.link(obj)
    obj.location = (0, 0, zt + KEY_DISH_R - KEY_DISH)
    return obj


def _unused():
    objs = []
    for o in objs:
        objs.append(o)
    return objs


def nav_arc_radii():
    """רדיוסי הקשת של מקשי הניווט סביב טבעת החצים: (מקש, פלנג', חלון, שיפוע חלון)."""
    r_cap = DPAD_R + KEY_GAP_X
    return r_cap, DPAD_R + FLANGE_MARGIN / 2 + 0.4, r_cap - KEY_WINDOW_CLEAR, r_cap - KEY_WINDOW_CLEAR - 0.3


def build_keycap(lab, w, h, r, nub_xy, wrap=None):
    """מקש במקור (0,0); תחתית הפין ב-z=0 (על הכיפה), הפלנג' נוגע בתחתית החזית.
    wrap = (dx, dy) של מרכז העיגול שהמקש עוטף (מקש # סביב חלון הסלפי).
    ב-A1 mini אין פלנג' רחב: המקש מוחזק ברצועת הציר לרשת המקלדת (build_keymat)."""
    global legend_nav_shift
    zf, zb, zt = key_heights()
    fm = 0.0 if A1MINI else FLANGE_MARGIN
    tc = min(float(HASH["top_round"]), min(w, h) / 2 - 0.3, zt - zb - 0.1) if lab == "#" else KEY_TOP_CHAMFER
    cap = chamfered_cap(f"key_{ord(lab[0]):x}", w, h, r, zb - 0.01, zt, c=tc)
    flange = rr_prism("flange", w + fm, h + fm, r + fm / 2, zf - 0.01, zb)
    # הפין חודר 0.2 לתוך הפלנג': חפיפה של 0.01 בלבד השאירה צלעות פתוחות במקש # (שם הפין חוצה את דופן החלל)
    nd = HASH_NUB_D if lab == "#" else 3.0
    nub = rr_prism("nub", nd, nd, nd / 2, 0.0, zf + 0.2, loc=(nub_xy[0], nub_xy[1], 0))
    adds = [flange, nub]
    boolean(cap, adds, "UNION")
    legend_nav_shift = 0.0
    if wrap:
        r_cap, r_fl, _, _ = HASH_ARC
        if A1MINI:
            r_fl = r_cap
        boolean(cap, [rr_prism("arc_cap", 2 * r_cap, 2 * r_cap, r_cap, zb - 0.02, zt + 1, loc=(wrap[0], wrap[1], 0)),
                      rr_prism("arc_fl", 2 * r_fl, 2 * r_fl, r_fl, -1, zb + 0.01, loc=(wrap[0], wrap[1], 0))],
                "DIFFERENCE")
    # חלול מלמטה: חלל לאור של הלדים, שיוצא רק דרך הספרות השקופות
    pw, ph = w - 2.4, h - 2.4
    pocket = rr_prism("light_pocket", pw, ph, max(min(r - 1.2, ph / 2), 0.3), zf - 1, zt - KEY_TOP_SKIN)
    if wrap:            # החלל לא פורץ את הדופן הקשתית: דופן 0.9
        rp = HASH_ARC[0] + 0.9
        boolean(pocket, [rr_prism("arc_pocket", 2 * rp, 2 * rp, rp, zf - 2, zt + 1, loc=(wrap[0], wrap[1], 0))],
                "DIFFERENCE")
    boolean(cap, [pocket], "DIFFERENCE")
    z_nub = SPLIT_Z - FLANGE_H - KEY_NUB_H
    if A1MINI:          # תחתית המקש עולה ל-KEY_RIM_Z, ורק הפין יורד אל הכיפה
        boolean(cap, [rr_prism("rim", 60, 60, 1, -5, KEY_RIM_Z - z_nub)], "DIFFERENCE")
    boolean(cap, [rr_prism("nub_post", nd, nd, nd / 2, KEY_PIN_Z - z_nub, zt - KEY_TOP_SKIN + 0.01, loc=(nub_xy[0], nub_xy[1], 0))],
            "UNION")
    dished = not is_icon(lab) and KEY_DISH > 0
    if dished:
        boolean(cap, [dish_cutter(zt, "dish")], "DIFFERENCE")
    # המקש אטום (TPU שחור); הספרות והאותיות הן חורים דרך כל העליון שמתמלאים ב-TPU שקוף (הדפסה דו-חומרית).
    # A1 mini: חריטה עיוורת של LEGEND_BLIND - בלי איים שנופלים, והמילוי בצבע שני הוא שתי השכבות הראשונות
    lz0 = zt - LEGEND_BLIND if A1MINI else zt - KEY_TOP_SKIN
    boolean(cap, legend_meshes(lab, lz0 - (0 if A1MINI else 0.1), zt + 0.5, "legend_cut"), "DIFFERENCE")
    clean_degenerate(cap)
    for ins in legend_meshes(lab, lz0, zt, f"legend_{ord(lab[0]):x}_"):
        if dished:      # המילוי השקוף בגובה פני השקע
            boolean(ins, [dish_cutter(zt, "dish_i", u=224)], "DIFFERENCE")   # 224: ב-160 נשארו שבבים של מיקרון ב-6
            self_fix(ins)
        ins.parent = cap
    return cap


def build_selfie_tile(x, y, w, h, r):
    """אריח #: מקש קבוע (בלי פין) עם חלון עגול לעדשת הסלפי. מודבק בפלנג' מתחת לחזית."""
    zf, zb, zt = key_heights()
    tile = chamfered_cap("selfie_tile", w, h, r, zb - 0.01, zt)
    flange = rr_prism("flange", w + FLANGE_MARGIN, h + FLANGE_MARGIN, r + FLANGE_MARGIN / 2, zf, zb)
    boolean(tile, [flange], "UNION")
    lx, ly = selfie_x - x, selfie_y - y
    boolean(tile, [rr_prism("selfie_hole", SELFIE_HOLE, SELFIE_HOLE, SELFIE_HOLE / 2, zf - 1, zt + 1, loc=(lx, ly, 0)),
                   chamfer_cutter("selfie_ch", SELFIE_HOLE, SELFIE_HOLE, SELFIE_HOLE / 2, zt, -1, 0.3, loc=(lx, ly, 0))],
            "DIFFERENCE")
    clean_degenerate(tile)
    return tile


def sector(name, r0, r1, a0, a1, z0, z1, k=12):
    """גזרת טבעת."""
    pts = [(r1 * math.cos(math.radians(a0 + (a1 - a0) * i / k)), r1 * math.sin(math.radians(a0 + (a1 - a0) * i / k))) for i in range(k + 1)]
    pts += [(r0 * math.cos(math.radians(a1 - (a1 - a0) * i / k)), r0 * math.sin(math.radians(a1 - (a1 - a0) * i / k))) for i in range(k + 1)]
    return poly_prism(name, pts, z0, z1)


def build_dpad_ring():
    """טבעת החצים. 3.4: רגל מעל כל כיפה (DOME_ARROW), וכיסים מלמטה ללשוניות של ה-OK. נבנה בגובה האמיתי ואז יורד ל-0."""
    zt = BODY_T + KEY_PROTRUDE
    o = chamfered_cap("dpad_ring", DPAD_D, DPAD_D, DPAD_R, SPLIT_Z - 0.01, zt)
    boolean(o, [rr_prism("flange", DPAD_D + FLANGE_MARGIN, DPAD_D + FLANGE_MARGIN, DPAD_R + FLANGE_MARGIN / 2, KEY_RIM_Z, SPLIT_Z)], "UNION")
    a = DOME_ARROW + 0.25
    boolean(o, [rr_prism(f"foot{i}", 2.4, 2.4, 0.6, KEY_PIN_Z, KEY_RIM_Z + 0.3, loc=(dx * a, dy * a + (NAV_DROP if dy else 0), 0))
                for i, (dx, dy) in enumerate(((1, 0), (-1, 0), (0, 1), (0, -1)))], "UNION")
    clean_degenerate(o)
    for t in (45, 135, 225, 315):
        boolean(o, [sector(f"pocket{t}", 3.0, 5.85, t - 30, t + 30, -1, 8.6)], "DIFFERENCE")
        clean_degenerate(o)
    boolean(o, [rr_prism("ok_hole", dpad_hole, dpad_hole, dpad_hole / 2, KEY_RIM_Z + 0.06, 20)], "DIFFERENCE")
    clean_degenerate(o)
    boolean(o, [rr_prism("mid", 9.9, 9.9, 4.95, 0, 20)], "DIFFERENCE")
    clean_degenerate(o)
    boolean(o, [chamfer_cutter("ok_hole_ch", dpad_hole, dpad_hole, OK_R + KEY_WINDOW_CLEAR, zt, -1, 0.3)], "DIFFERENCE")
    clean_degenerate(o)
    o.data.transform(Matrix.Translation((0, 0, -(SPLIT_Z - FLANGE_H - KEY_NUB_H))))
    return o


def build_ok_key():
    """מקש OK. 3.4: בליטה במרכז במקום תחתית שטוחה שלחצה גם על כיפות החצים; ארבע לשוניות מחזיקות אותו מתחת לטבעת."""
    zt = BODY_T + KEY_PROTRUDE
    o = chamfered_cap("ok_key", OK_SIZE, OK_SIZE, OK_R, 7.75, zt)
    boolean(o, [sector(f"tab{t}", 2.0, 5.5, t - 24, t + 24, 7.75, 8.2) for t in (45, 135, 225, 315)], "UNION")
    boolean(o, [rr_prism("bump", 2.6, 2.6, 1.3, KEY_PIN_Z, 8.5, loc=(0, NAV_DROP, 0))], "UNION")
    clean_degenerate(o)
    o.data.transform(Matrix.Translation((0, 0, -(SPLIT_Z - FLANGE_H - KEY_NUB_H))))
    return o


def build_volume_rocker():
    ln, ht = VOLUME["l"] - 0.6, VOLUME["h"] - 0.6
    k = ROCKER_POCKET      # הפלנג' שקוע בדופן, הפינים ארוכים יותר באותה מידה: מבחוץ ובמגע לא השתנה כלום
    body = rr_prism("volume_rocker", ht, ln, ht / 2, -0.01, WALL + 0.6 - k)
    flange = rr_prism("rocker_flange", ht + 1.4, ln + 2.0, ht / 2 + 0.7, -0.6, 0.0)
    nubs = [rr_prism(f"rocker_nub{i}", 1.6, 1.6, 0.8, -1.4 - k, -0.59, loc=(0, s * ln / 4, 0)) for i, s in ((0, -1), (1, 1))]
    boolean(body, [flange] + nubs, "UNION")
    boolean(body, [rr_prism("rocker_notch", ht + 1, 1.0, 0.3, WALL + 0.3 - k, WALL + 1.0)], "DIFFERENCE")
    clean_degenerate(body)
    return body


def build_keys_in_place():
    caps = []
    z_nub = SPLIT_Z - FLANGE_H - KEY_NUB_H
    only = FIT_KEYS if FIT_ONLY else None
    for lab, x, y, w, h, r, kind, nub in KEYS:
        if only is not None and lab not in only:
            continue
        if kind == "key":
            is_hash = lab == "#"
            wrap = (HASH_WRAP_X - x, selfie_y - y) if is_hash and HASH["mode"] in ("arc", "pill") else None
            cap = build_keycap(lab, w, h, r, nub, wrap)
        elif kind == "open":
            continue        # #: חלון גלולה פתוח מעל מצלמת הסלפי
        elif kind == "dpad":
            cap = build_dpad_ring()
        else:
            cap = build_ok_key()
        cap.location = (x, y, z_nub)
        caps.append(cap)
    rocker = build_volume_rocker()
    rocker.rotation_euler = (0, math.radians(90), 0)
    rocker.location = (IN_W / 2 + ROCKER_POCKET, VOLUME["y"], PORT_Z)
    caps.append(rocker)
    return caps


def print_plate(parts):
    """שני קבצים באותן קואורדינטות: המקשים (TPU שחור) והספרות (TPU שקוף) - טוענים יחד ב-slicer דו-חומרי."""
    copies, legends = [], []
    cols, step_x, step_y = 5, KEY_W + 5, DPAD_D + 4
    for i, p in enumerate(parts):
        c = p.copy()
        c.data = p.data.copy()
        c.parent = None
        bpy.context.scene.collection.objects.link(c)
        c.rotation_euler = (0, 0, 0)
        if c.name.startswith("volume_rocker"):
            c.location = (BODY_W + 20, BODY_L / 2 - 10 - (len(parts) // cols + 1) * step_y - 6, 1.4)
        else:
            c.location = (BODY_W + 20 + (i % cols) * step_x, BODY_L / 2 - 10 - (i // cols) * step_y, 0)
        copies.append(c)
        for ch in p.children:
            lc = ch.copy()
            lc.data = ch.data.copy()
            lc.parent = None
            bpy.context.scene.collection.objects.link(lc)
            lc.location = c.location + ch.location
            legends.append(lc)

    def join(objs, name):
        for o in bpy.context.scene.objects:
            if o is not None:
                o.select_set(o in objs)
        bpy.context.view_layer.objects.active = objs[0]
        bpy.ops.object.join()
        out = bpy.context.view_layer.objects.active
        out.name = name
        return out

    def triangulate(obj):
        # BEAUTY: המשולשים שה-STL היה מחלק בעצמו מהמצולעים הקעורים באותיות יצאו חופפים (שבב 0.0004 מ"מ² ב-5)
        bm = bmesh.new()
        bm.from_mesh(obj.data)
        bmesh.ops.triangulate(bm, faces=bm.faces, quad_method="BEAUTY", ngon_method="BEAUTY")
        bm.to_mesh(obj.data)
        bm.free()

    plate = join(copies, "keycaps_print_plate")
    triangulate(plate)
    global LEGEND_PLATE
    LEGEND_PLATE = join(legends, "keycaps_legends_clear")
    triangulate(LEGEND_PLATE)
    return plate


def build_internals_preview():
    """מסך דלוק, פאנל מאחוריו ועדשת סלפי (לתמונות בלבד)."""
    pw, py0, py1 = screen_pocket()
    panel = rr_prism("screen_glass", pw - 0.2, py1 - py0 - 0.2, GLASS["r_top"] - 1,
                     BODY_T - SCREEN_RECESS - SCREEN_MODULE_T, BODY_T - SCREEN_RECESS - 0.004,
                     loc=(0, (py0 + py1) / 2, 0))
    bpy.ops.mesh.primitive_plane_add(size=1, location=(0, screen_cy, BODY_T - SCREEN_RECESS - 0.002))
    lit = bpy.context.active_object
    lit.name = "screen_lit"
    lit.scale = (SCREEN_W, SCREEN_H, 1)
    lens = rr_prism("selfie_lens", SELFIE["d"], SELFIE["d"], SELFIE["d"] / 2, SPLIT_Z - 1.6, SPLIT_Z - 0.3,
                    loc=(selfie_x, selfie_y, 0))
    glass = rr_prism("selfie_glass", 2.4, 2.4, 1.2, SPLIT_Z - 0.3, SPLIT_Z - 0.25, loc=(selfie_x, selfie_y, 0))
    cam_lens, flash_led = [rr_prism(f"{name}_lens", d - 1, d - 1, (d - 1) / 2, BACK + 0.2, BACK + 0.6,
                                    loc=(REAR_CAM["x"], cy, 0)) for name, cy, d in REAR_HOLES]
    k = next(k for k in KEYS if k[6] == "open")
    module = rr_prism("selfie_module", k[3] + 2.5, k[4] + 2.5, (k[4] + 2.5) / 2, SPLIT_Z - 1.8, SPLIT_Z - 0.7,
                      loc=(k[1], k[2], 0))
    # תאורה אחורית: לוח לדים מתחת למקלדת (לתמונות בלבד)
    kb_top = max(k[2] + k[4] / 2 for k in KEYS if k[6] in ("key", "dpad"))
    kb_bot = min(k[2] - k[4] / 2 for k in KEYS if k[6] in ("key", "dpad"))
    backlight = rr_prism("backlight", 2 * KEY_RIGHT, kb_top - kb_bot, 1.0,
                         SPLIT_Z - FLANGE_H - KEY_NUB_H - 0.4, SPLIT_Z - FLANGE_H - KEY_NUB_H - 0.3,
                         loc=(0, (kb_top + kb_bot) / 2, 0))
    # מגש SIM לתמונות בלבד: להב שטוח עם שני שקעי nano-SIM, יושב בחריץ בצד שמאל
    tx0 = -BODY_W / 2 + 0.1
    tray = rr_prism("sim_tray", 14.0, SIM["l"] - 1.0, 0.8, PORT_Z - 1.0, PORT_Z + 1.0, loc=(tx0 + 7.0, SIM["y"], 0))
    boolean(tray, [rr_prism(f"sim_rec{i}", 12.4, 8.9, 1.2, PORT_Z + 0.3, PORT_Z + 1.2,
                            loc=(tx0 + 8.3, SIM["y"] + s * 6.4, 0)) for i, s in ((0, -1), (1, 1))], "DIFFERENCE")
    chips = [rr_prism(f"sim_chip{i}", 12.0, 8.5, 1.1, PORT_Z + 0.3, PORT_Z + 0.5,
                      loc=(tx0 + 8.3, SIM["y"] + s * 6.4, 0)) for i, s in ((0, -1), (1, 1))]
    return dict(panel=panel, lit=lit, lens=lens, glass=glass, rear=cam_lens, flash=flash_led, module=module,
                backlight=backlight, sim_tray=tray, sim_chip0=chips[0], sim_chip1=chips[1])


# =====================================================================
# בדיקות
# =====================================================================
def check_mesh(obj):
    bm = bmesh.new()
    bm.from_mesh(obj.data)
    bm.transform(obj.matrix_world)
    bmesh.ops.triangulate(bm, faces=bm.faces)
    bm.faces.ensure_lookup_table()
    nm_edges = sum(1 for e in bm.edges if not e.is_manifold)
    nm_verts = sum(1 for v in bm.verts if not v.is_manifold)
    zero = sum(1 for f in bm.faces if f.calc_area() < 1e-8)
    tree = BVHTree.FromBMesh(bm)
    overlaps = 0
    for a, b in tree.overlap(tree):
        if a < b and not (set(bm.faces[a].verts) & set(bm.faces[b].verts)):
            overlaps += 1
    cos = [v.co for v in bm.verts]
    lo = Vector((min(c.x for c in cos), min(c.y for c in cos), min(c.z for c in cos)))
    hi = Vector((max(c.x for c in cos), max(c.y for c in cos), max(c.z for c in cos)))
    res = dict(object=obj.name, faces=len(bm.faces), non_manifold_edges=nm_edges,
               non_manifold_verts=nm_verts, zero_area_faces=zero, self_intersections=overlaps,
               volume_mm3=round(bm.calc_volume(signed=True), 1),
               size_mm=[round(c, 2) for c in (hi - lo)])
    res["ok"] = nm_edges == 0 and nm_verts == 0 and overlaps == 0 and res["volume_mm3"] > 0
    bm.free()
    return res


def check_design():
    issues = []
    sw, sy0, _ = screen_pocket()
    if (BODY_W - sw) / 2 < 0.8:
        issues.append(f"הדופן ליד הזכוכית דקה מדי להדפסה ({(BODY_W - sw) / 2:.2f})")
    if (GLASS["w"] - LCD["w"]) / 2 - LCD_GAP < 0.5:
        issues.append("אין מספיק שפה לדבק בצדי הזכוכית")
    if LCD["w"] + 2 * LCD_GAP > SLV_IN_W + 0.01:
        issues.append(f"ה-LCD רחב מהחלל שבין השרוולים ({SLV_IN_W:.2f})")
    if (BOSS["od"] - BOSS["pilot"]) / 2 < 0.8:
        issues.append("הדופן של התושבות דקה מדי סביב הבורג")
    if LAP_TX - CLIP["grab"] - 0.05 < 0.4:
        issues.append("השקע של התפס משאיר דופן דקה מדי בגב")
    for name, h in (("USB", USB["h"]), ("top_window", TOP_WINDOW["h"]), ("SIM", SIM["h"]), ("volume", VOLUME["h"])):
        pz = SIM["z"] if name == "SIM" else PORT_Z
        m = min(pz - h / 2 - BACK, SEAM_Z - (pz + h / 2))
        if m < 0.5 and name != "top_window":     # החלון העליון נפתח עד התפר
            issues.append(f"פתח {name} קרוב מדי לגב או לחזית ({m:.2f} מ\"מ)")
    for k in KEYS:
        if k[6] == "key" and max(abs(k[7][0]) - k[3] / 2, abs(k[7][1]) - k[4] / 2) > -1.9:
            issues.append(f"הפין של {k[0]} יוצא מהמקש")
    if BODY_W / 2 - (selfie_x + PILL_H / 2) < 1.5:
        issues.append("חלון המצלמה הקדמית קרוב מדי לדופן")
    keys = [k for k in KEYS if k[6] in ("key", "open", "dpad")]
    r_cap, r_fl, r_win, _ = nav_arc_radii()
    if r_fl - (DPAD_R + FLANGE_MARGIN / 2) < 0.3:
        issues.append("הפלנג' של מקשי הניווט קרוב מדי לפלנג' של טבעת החצים")
    if r_win - (DPAD_R + KEY_WINDOW_CLEAR) < 0.9:
        issues.append(f"הגשר בין טבעת החצים למקשי הניווט דק ({r_win - DPAD_R - KEY_WINDOW_CLEAR:.2f})")
    for i, a in enumerate(keys):
        for b in keys[i + 1:]:
            if {a[0], b[0]} == {"#", "selfie"}:
                continue    # נבדק רדיאלית למטה
            gx = abs(a[1] - b[1]) - (a[3] + b[3]) / 2 - FLANGE_MARGIN
            gy = abs(a[2] - b[2]) - (a[4] + b[4]) / 2 - FLANGE_MARGIN
            if max(gx, gy) < 0.3:
                issues.append(f"הפלנג'ים של {a[0] or a[6]} ו-{b[0] or b[6]} קרובים מדי")
    ring_top = max(k[2] + k[4] / 2 for k in KEYS if k[6] == "dpad") + FLANGE_MARGIN / 2
    bar0 = lcd_pocket()[1] - SCREEN_BAR
    if bar0 - ring_top < 0.1:
        issues.append(f"הקיר שבין המסך למקלדת נוגע בפלנג' של טבעת החצים ({bar0 - ring_top:.2f})")
    strip = screen_pocket()[1] - max(k[2] + k[4] / 2 for k in KEYS if k[6] in ("key", "dpad")) - KEY_WINDOW_CLEAR
    if strip < 0.4:
        issues.append(f"הפס בין הזכוכית לחלונות הניווט דק מדי ({strip:.2f})")
    if from_top(GLASS["top"] + GLASS["h"]) - max(k[2] + k[4] / 2 for k in KEYS if k[6] in ("key", "dpad")) < 0.3:
        issues.append("הזכוכית נוגעת במקשי הניווט")
    h = next(k for k in KEYS if k[0] == "#")
    if HASH["mode"] == "pill":
        hx_left = h[1] - h[3] / 2
        vis = HASH_WRAP_X - HASH_ARC_R - hx_left        # רוחב המקש בקו האמצע (עד הקשת)
        if vis < 6.0:
            issues.append(f"מקש # (הגלולה) קצר מדי ({vis:.2f})")
        if HASH_WRAP_X - HASH_ARC_R - (h[1] + h[7][0]) < HASH_NUB_D / 2 + 0.4:
            issues.append("הפין של # קרוב מדי לקשת של העדשה")
    elif HASH["mode"] == "arc":
        r_cap, r_fl, r_win, _ = HASH_ARC
        if r_win - SELFIE_WIN / 2 < 0.8:
            issues.append(f"הגשר בין חלון # לחלון הסלפי דק ({r_win - SELFIE_WIN / 2:.2f})")
        if r_fl - (SELFIE_WIN / 2 - KEY_WINDOW_CLEAR + 2.5 / 2) < 0.0:
            issues.append("הפלנג' של # נכנס לאזור מודול הסלפי")
    else:   # rect / round: גשר החזית בין חלון # לחלון הסלפי
        c = KEY_WINDOW_CLEAR
        ww, wh, wr = h[3] / 2 + c, h[4] / 2 + c, h[5] + c
        qx = max(abs(selfie_x - h[1]) - (ww - wr), 0.0)
        qy = max(abs(selfie_y - h[2]) - (wh - wr), 0.0)
        bridge = math.hypot(qx, qy) - wr - SELFIE_WIN / 2
        if bridge < 0.8:
            issues.append(f"הגשר בין חלון # לחלון הסלפי דק ({bridge:.2f})")
    # שכנים: 0 משמאל, 9 מעל, קצה המקלדת מימין, ומקום לציר של # מתחת (A1 mini)
    c = KEY_WINDOW_CLEAR
    hx0, hx1, hy0, hy1 = h[1] - h[3] / 2, h[1] + h[3] / 2, h[2] - h[4] / 2, h[2] + h[4] / 2
    for nb in ("0", "9"):
        k = next(k for k in KEYS if k[0] == nb)
        gx = max(k[1] - k[3] / 2 - hx1, hx0 - (k[1] + k[3] / 2)) - 2 * c
        gy = max(k[2] - k[4] / 2 - hy1, hy0 - (k[2] + k[4] / 2)) - 2 * c
        if max(gx, gy) < 0.8:
            issues.append(f"הגשר בין # למקש {nb} דק ({max(gx, gy):.2f})")
    if hx1 > KEY_RIGHT + 0.01:
        issues.append(f"מקש # יוצא מימין לקצה המקלדת ({hx1:.2f} > {KEY_RIGHT:.2f})")
    k9 = next(k for k in KEYS if k[0] == "9")      # ציר למעלה: רצועה + פס רשת 0.4 לפחות עד החריץ של 9
    room = (k9[2] - k9[4] / 2 - WEB_SLOT) - (hy1 + HASH_HINGE_L)
    if room < 0.4:
        issues.append(f"אין מקום לציר של # מעל המקש ({room:.2f})")
    hstrain = 100 * HINGE_T * (KEY_TRAVEL / (hy1 - (h[2] + h[7][1]))) / (2 * HASH_HINGE_L)
    if hstrain >= 1.2:
        issues.append(f"עומס על הציר של # ({hstrain:.2f}%)")
    if HASH["mode"] != "pill" and h[3] < 6.0:
        issues.append(f"מקש # צר מדי ({h[3]:.2f})")
    if abs(h[7][0]) > h[3] / 2 - HASH_NUB_D / 2 - 0.4 or abs(h[7][1]) > h[4] / 2 - HASH_NUB_D / 2 - 0.4:
        issues.append(f"מקש # צר מדי ({h[3]:.2f}) או שהפין יוצא ממנו")
    if h[4] > KEY_H + 0.01:
        issues.append(f"מקש # גבוה מהשורה ({h[4]:.2f} > {KEY_H})")
    if lens_margin() < 0.3:
        issues.append(f"עדשת הסלפי לא נכנסת בחלון של # ({lens_margin():.2f})")
    return issues


def grid_report():
    return dict(key=[round(KEY_W, 2), round(KEY_H, 2)], gap=KEY_GAP, pitch=round(PITCH, 3),
                keypad_width=round(2 * KEY_RIGHT, 2), screen_pocket=[round(v, 2) for v in screen_pocket()],
                max_nub_offset=round(max(math.hypot(*k[7]) for k in KEYS), 2),
                selfie_lens_margin=round(lens_margin(), 2))


def lens_margin():
    """כמה מרווח יש בין עדשת הסלפי לשפת החלון העגול שלה."""
    k = next(k for k in KEYS if k[6] == "open")
    rr = (k[3] + 2 * KEY_WINDOW_CLEAR) / 2
    return rr - math.hypot(selfie_x - k[1], selfie_y - k[2]) - SELFIE["d"] / 2


# =====================================================================
# ייצוא ורינדור
# =====================================================================
def export_stl(obj, path):
    select_only(obj)
    if hasattr(bpy.ops.wm, "stl_export"):
        bpy.ops.wm.stl_export(filepath=path, export_selected_objects=True, ascii_format=False)
    else:
        bpy.ops.export_mesh.stl(filepath=path, use_selection=True)


def pmat(name, rgb, rough, coat=0.0, metal=0.0, image=None, emit=0.0):
    m = bpy.data.materials.new(name)
    m.diffuse_color = (*rgb, 1)
    try:
        m.use_nodes = True
    except Exception:
        pass
    nt = m.node_tree
    bsdf = next(n for n in nt.nodes if n.type == "BSDF_PRINCIPLED")
    bsdf.inputs["Base Color"].default_value = (*rgb, 1)
    bsdf.inputs["Roughness"].default_value = rough
    bsdf.inputs["Metallic"].default_value = metal
    if coat:
        bsdf.inputs["Coat Weight"].default_value = coat
        bsdf.inputs["Coat Roughness"].default_value = 0.08
    if image and os.path.exists(image):
        tex = nt.nodes.new("ShaderNodeTexImage")
        tex.image = bpy.data.images.load(image)
        nt.links.new(tex.outputs["Color"], bsdf.inputs["Emission Color"])
        bsdf.inputs["Emission Strength"].default_value = emit
    return m


def set_mat(obj, mat):
    obj.data.materials.clear()
    obj.data.materials.append(mat)
    for poly in obj.data.polygons:
        poly.material_index = 0


def set_mats_by_normal(obj, mat_flat, mat_side, flat_sign):
    """פאות שפונות לחזית/לגב מקבלות mat_flat, המסגרת (הצדדים) mat_side."""
    obj.data.materials.clear()
    obj.data.materials.append(mat_flat)
    obj.data.materials.append(mat_side)
    for poly in obj.data.polygons:
        poly.material_index = 0 if poly.normal.z * flat_sign > 0.6 else 1


def area_light(name, loc, size, power, target, color=(1, 1, 1)):
    ld = bpy.data.lights.new(name, "AREA")
    ld.shape = "DISK"
    ld.size = size
    ld.energy = power
    ld.color = color
    lo = bpy.data.objects.new(name, ld)
    bpy.context.scene.collection.objects.link(lo)
    lo.location = loc
    t = lo.constraints.new("TRACK_TO")
    t.target = target
    t.track_axis = "TRACK_NEGATIVE_Z"
    t.up_axis = "UP_Y"
    return lo


def render_views(back, front, keys, preview, plate):
    scene = bpy.context.scene
    scene.render.engine = "CYCLES"
    scene.cycles.device = "CPU"
    scene.cycles.samples = int(os.environ.get("V3_SAMPLES", "48"))
    scene.cycles.use_denoising = True
    scene.cycles.max_bounces = 6
    scene.render.resolution_x = int(os.environ.get("V3_RES", "1000"))
    scene.render.resolution_y = scene.render.resolution_x
    scene.view_settings.view_transform = "AgX"
    try:
        scene.view_settings.look = "AgX - Medium High Contrast"
    except Exception:
        pass
    if scene.world is None:
        scene.world = bpy.data.worlds.new("World")
    scene.world.color = (0.02, 0.02, 0.022)
    try:
        scene.world.use_nodes = True
        bg = next(n for n in scene.world.node_tree.nodes if n.type == "BACKGROUND")
        bg.inputs["Color"].default_value = (0.32, 0.32, 0.33, 1)
        bg.inputs["Strength"].default_value = 1.0
    except Exception:
        pass

    # שחור מלא, כמו iPhone / Galaxy: חזית זכוכית שחורה מבריקה, מסגרת מתכת שחורה,
    # גב זכוכית חלבית שחורה, מקשים שחורים מבריקים. הלבן היחיד: הספרות.
    m_front = pmat("front_gloss", (0.006, 0.006, 0.007), 0.06, coat=1.0)
    m_frame = pmat("frame_black_titanium", (0.035, 0.035, 0.038), 0.22, metal=1.0)
    m_back = pmat("back_frosted", (0.012, 0.012, 0.013), 0.5, coat=0.2)
    # TPU שחור אטום; רק הספרות והאותיות (TPU שקוף) מוארות מהלדים שמתחת
    m_key = pmat("key_tpu_black", (0.012, 0.012, 0.013), 0.5, coat=0.05)
    m_backlight = pmat("backlight", (0, 0, 0), 1.0)
    _bb = next(n for n in m_backlight.node_tree.nodes if n.type == "BSDF_PRINCIPLED")
    _bb.inputs["Emission Color"].default_value = (1.0, 0.98, 0.95, 1)
    _bb.inputs["Emission Strength"].default_value = float(os.environ.get("V3_BACKLIGHT", "1.5"))
    m_legend = pmat("legend_white", (0.92, 0.92, 0.90), 0.5)
    # תאורת מקלדת לבנה (כמו בטלפונים עם מקשים מוארים)
    _lb = next(n for n in m_legend.node_tree.nodes if n.type == "BSDF_PRINCIPLED")
    _lb.inputs["Emission Color"].default_value = (1.0, 1.0, 1.0, 1)
    _lb.inputs["Emission Strength"].default_value = 4.0
    m_dark = pmat("internals", (0.005, 0.005, 0.006), 0.4)
    m_screen = pmat("screen", (0.0, 0.0, 0.0), 0.04, coat=1.0, image=SCREEN_IMG, emit=0.9)
    m_lens = pmat("lens", (0.002, 0.004, 0.012), 0.02, coat=1.0, metal=0.0)
    m_floor = pmat("floor", (0.62, 0.62, 0.63), 0.6)

    set_mats_by_normal(back, m_back, m_frame, flat_sign=-1)
    for poly in back.data.polygons:
        c = poly.center
        if c.z < 0.05 and any(math.hypot(c.x - REAR_CAM["x"], c.y - cy) < d / 2 + CAM_RING + 0.1
                              for _, cy, d in REAR_HOLES):
            poly.material_index = 1
    set_mats_by_normal(front, m_front, m_frame, flat_sign=+1)
    for k in keys:
        if k.name.startswith("volume_rocker"):
            set_mat(k, m_frame)
        else:
            set_mat(k, m_key)
        for ch in k.children:
            set_mat(ch, m_legend)
    set_mat(preview["panel"], m_front)     # זכוכית המסך: שחור מבריק, בגובה החזית
    set_mat(preview["lit"], m_screen)
    set_mat(preview["lens"], m_lens)
    set_mat(preview["glass"], m_lens)
    set_mat(preview["rear"], m_lens)
    set_mat(preview["flash"], pmat("flash_led", (0.85, 0.62, 0.22), 0.25))
    set_mat(preview["module"], m_dark)
    set_mat(preview["backlight"], m_backlight)
    m_tray = pmat("sim_tray_metal", (0.55, 0.55, 0.57), 0.3, metal=1.0)
    m_gold = pmat("sim_gold", (0.9, 0.68, 0.2), 0.25, metal=1.0)
    set_mat(preview["sim_tray"], m_tray)
    set_mat(preview["sim_chip0"], m_gold)
    set_mat(preview["sim_chip1"], m_gold)
    plate.hide_render = True

    # כל הטלפון תחת Empty אחד: כך הופכים אותו לצילום הגב
    root = bpy.data.objects.new("phone_root", None)
    scene.collection.objects.link(root)
    parts = [back, front] + keys + list(preview.values())
    for o in parts:
        o.parent = root

    bpy.ops.mesh.primitive_plane_add(size=4000, location=(0, 0, -0.05))
    floor = bpy.context.active_object
    set_mat(floor, m_floor)

    target = bpy.data.objects.new("look_at", None)
    scene.collection.objects.link(target)
    origin = bpy.data.objects.new("light_target", None)
    scene.collection.objects.link(origin)
    # 1 יחידה = 1 מ' בעיני Cycles, ולכן ההספקים גדולים
    area_light("key", (-220, 160, 420), 320, 7.0e5, origin)
    area_light("fill", (300, -260, 260), 420, 1.6e5, origin, (0.92, 0.95, 1.0))
    area_light("rim", (60, 420, 160), 160, 3.0e5, origin, (1.0, 0.93, 0.85))
    area_light("strip", (-320, -120, 120), 60, 1.2e5, origin)

    cam = bpy.data.objects.new("cam", bpy.data.cameras.new("cam"))
    cam.data.lens = 70
    cam.data.clip_start = 1
    cam.data.clip_end = 6000
    scene.collection.objects.link(cam)
    scene.camera = cam
    t = cam.constraints.new("TRACK_TO")
    t.target = target
    t.track_axis = "TRACK_NEGATIVE_Z"
    t.up_axis = "UP_Y"

    base = {o: o.location.copy() for o in [front] + keys + [preview["backlight"],
                                                           preview["lit"], preview["panel"], preview["lens"],
                                                           preview["glass"]]}
    sim_parts = [preview["sim_tray"], preview["sim_chip0"], preview["sim_chip1"]]
    sim_base = {o: o.location.copy() for o in sim_parts}
    # (שם, מצלמה, מבט, הרמה לפיצוץ, הפוך לגב, סיבוב Z)
    views = [
        ("hero", (95, -175, 300), (0, -4, 4), 0.0, False, math.radians(-14)),
        ("front_straight", (0, -20, 330), (0, -3, 5), 0.0, False, 0.0),
        ("keypad_closeup", (55, -165, 120), (0, -42, 6), 0.0, False, 0.0),
        ("back", (-80, -170, 300), (0, 0, 4), 0.0, True, math.radians(12)),
        ("side", (240, -60, 70), (0, 0, 6), 0.0, False, math.radians(-20)),
        ("exploded", (240, -260, 260), (0, 0, 16), 16.0, False, 0.0),
        ("sim_closed", (-125, 8, 38), (-28.75, SIM["y"] - 2, 4.5), 0.0, False, 0.0),
        ("sim_open", (-125, 8, 38), (-28.75, SIM["y"] - 2, 4.5), 0.0, False, 0.0),
    ]
    only = os.environ.get("V3_VIEWS")
    paths = []
    for name, loc, look, lift, flip, rz in views:
        if only and name not in only.split(","):
            continue
        for o, p in base.items():
            if o is front:
                k = 1.0
            elif o.name.startswith("volume_rocker"):
                k = 0.0
            else:
                k = 1.8 if o in keys else 0.5
            o.location = p + Vector((0, 0, lift * k))
        preview["backlight"].hide_render = True
        for o, p in sim_base.items():
            o.location = p + (Vector((-16.0, 0, 0)) if name == "sim_open" else Vector((0, 0, 0)))
        for o in [back, front, plate] + keys + [ch for k2 in keys for ch in k2.children]                 + list(preview.values()):
            o.hide_render = o is plate
        preview["backlight"].hide_render = True
        root.rotation_euler = (0, math.pi if flip else 0, rz)
        root.location = (0, 0, BODY_T if flip else 0)
        cam.location = loc
        target.location = look
        scene.render.filepath = os.path.join(OUT, f"render_{name}.png")
        bpy.ops.render.render(write_still=True)
        paths.append(scene.render.filepath)
    for o, p in list(base.items()) + list(sim_base.items()):
        o.location = p
    root.rotation_euler = (0, 0, 0)
    root.location = (0, 0, 0)
    plate.hide_render = False
    return paths


# =====================================================================
# =====================================================================
# Bambu Lab A1 mini: מקלדת אחת + מגש אחד
# =====================================================================
KEY_TRAVEL = 0.25           # מהלך הכיפה (הערכה) - לחישוב העומס על רצועות הציר


def hinge_spec(lab, x):
    """(צד, אורך) של רצועת הציר. הרצועה ארוכה ככל שיש מקום, והרחק מהפין, כדי שהכיפוף יהיה קטן.
    עמודה שמאלית: ציר ימינה (משמאל אין מקום עד התקע ההיקפי). אמצעית ושמאלית-ימנית: ציר שמאלה.
    ניווט: ציר החוצה. #: ציר למטה (המקש צר, והקצה התחתון רחוק מהפין)."""
    if lab == "#":      # אין מקום מתחת (KEYPAD_DROP) - ציר למעלה, לרשת שבין # ל-9
        return "+y", HASH_HINGE_L
    if lab in NAV_LABELS:
        return ("-x", 1.2) if x < 0 else ("+x", 1.2)
    if x < -1:
        return "+x", 0.9
    if x > 1:
        return "-x", 1.5
    return "-x", 0.9


def count_islands(obj):
    bm = bmesh.new()
    bm.from_mesh(obj.data)
    bm.faces.ensure_lookup_table()
    seen, n = set(), 0
    for f in bm.faces:
        if f.index in seen:
            continue
        n += 1
        stack = [f]
        seen.add(f.index)
        while stack:
            g = stack.pop()
            for e in g.edges:
                for h in e.link_faces:
                    if h.index not in seen:
                        seen.add(h.index)
                        stack.append(h)
    bm.free()
    return n


def drop_small_islands(obj, max_mm3):
    """מוחק שבבי רשת קטנים שנשארו מנותקים בין החריצים (למשל בין טבעת החצים למקש ניווט).
    הם לא מחוברים לשום דבר, ובהדפסה היו נופלים או נשארים כלכלוך על המשטח."""
    bm = bmesh.new()
    bm.from_mesh(obj.data)
    bm.faces.ensure_lookup_table()
    seen, kill = set(), []
    for f in bm.faces:
        if f.index in seen:
            continue
        isl, stack = [], [f]
        seen.add(f.index)
        while stack:
            g = stack.pop()
            isl.append(g)
            for e in g.edges:
                for h in e.link_faces:
                    if h.index not in seen:
                        seen.add(h.index)
                        stack.append(h)
        vol = abs(sum(g.calc_center_median().dot(g.normal) * g.calc_area() for g in isl)) / 3
        if vol < max_mm3:
            kill += isl
    if kill:
        verts = {v for g in kill for v in g.verts}
        bmesh.ops.delete(bm, geom=list(verts), context="VERTS")
        bm.to_mesh(obj.data)
        obj.data.update()
    bm.free()


def selfie_room(name, z):
    """המקום של גוף המצלמה הקדמית (key-test/pin-positions.csv): x > 17.0, y < -61.2, מתחת ל-z."""
    return slab(name, 17.0, 40, -90, selfie_y + 5.3, -1, z)


def build_keymat(caps):
    """כל המקשים (מספרים, ניווט, #) גוף אחד: רשת בעובי WEB_T צמודה לתחתית החזית, וכל מקש
    מחובר אליה ברצועה אחת - ציר. המקש מסתובב סביב הרצועה כשלוחצים, והכיפה שמתחתיו דוחפת אותו חזרה.
    טבעת החצים, OK ומקש העוצמה נשארים נפרדים: הטבעת צריכה להתנדנד ל-4 כיוונים, ה-OK יושב בתוכה,
    ומקש העוצמה בדופן הצד. מחזיר (מקלדת, ספרות, [נפרדים], עומסים)."""
    z0, z1, zh = SPLIT_Z - WEB_T, SPLIT_Z, SPLIT_Z - HINGE_T
    x1 = 26.15
    y_lo = -SKIRT_IN_L / 2 + 0.25
    # השורה התחתונה קרובה לקצה (KEYPAD_DROP): אם החריצים משאירים מתחתיהם פס דק מ-0.6, הרשת
    # נגמרת 0.3 מעל תחתית החריצים במקום להשאיר שבב
    slot_bot = min(k[2] - k[4] / 2 - WEB_SLOT for k in KEYS if k[6] == "key")
    if slot_bot - y_lo < 0.6:
        y_lo = slot_bot + 0.3
    y_hi = from_top(88.7 + NAV_DROP)      # 3.3: הזכוכית מגיעה עד מקשי הניווט, ולכן הרשת נגמרת לידם ולא מעליהם
    web = rr_prism("keymat", 2 * x1, y_hi - y_lo, max(IN_R - SKIRT_GAP_NOMINAL - SKIRT_T - 0.25, 0.5), z0, z1,
                   loc=(0, (y_lo + y_hi) / 2, 0))
    cutters, tabs, strain = [], [], {}
    s = WEB_SLOT
    for i, (lab, x, y, w, h, r, kind, nub) in enumerate(KEYS):
        if kind == "key":
            cutters.append(rr_prism(f"slot{i}", w + 2 * s, h + 2 * s, r + s, z0 - 1, z1 + 1, loc=(x, y, 0)))
            side, L = hinge_spec(lab, x)
            sg = 1 if side[0] == "+" else -1
            if side[1] == "x":
                e = x + sg * w / 2
                cutters.append(rr_prism(f"strip{i}", L, h + 2 * s, 0.05, z0 - 1, z1 + 1, loc=(e + sg * L / 2, y, 0)))
                tabs.append(rr_prism(f"hinge{i}", L + 0.6, HINGE_W, 0.3, zh, z1, loc=(e + sg * L / 2, y, 0)))
                dist = abs(e - (x + nub[0]))
            else:
                e = y + sg * h / 2
                tx = min(max(x + nub[0], x - w / 2 + HINGE_W / 2 + 0.6), x + w / 2 - HINGE_W / 2 - 0.6)
                cutters.append(rr_prism(f"strip{i}", w + 2 * s, L, 0.05, z0 - 1, z1 + 1, loc=(x, e + sg * L / 2, 0)))
                tabs.append(rr_prism(f"hinge{i}", HINGE_W, L + 0.6, 0.3, zh, z1, loc=(tx, e + sg * L / 2, 0)))
                dist = abs(e - (y + nub[1]))
            # כיפוף הרצועה: זווית = מהלך / מרחק הפין מהציר; מתיחה = עובי × זווית / (2 × אורך)
            strain[lab] = round(100 * HINGE_T * (KEY_TRAVEL / dist) / (2 * L), 2)
        elif kind == "open" and HASH["mode"] != "pill":     # בגלולה החריץ של # כבר כולל את העדשה
            rr = SELFIE_WIN / 2 + s
            cutters.append(rr_prism("selfie_slot", 2 * rr, 2 * rr, rr, z0 - 1, z1 + 1, loc=(x, y, 0)))
        elif kind == "dpad":
            rr = DPAD_R + FLANGE_MARGIN / 2 + 0.3
            cutters.append(rr_prism("dpad_slot", 2 * rr, 2 * rr, rr, z0 - 1, z1 + 1, loc=(x, y, 0)))
    # גוף המצלמה הקדמית יושב בפינה, מתחת לרשת: שם היא פתוחה
    cutters.append(selfie_room("web_room", z1 + 1))
    boolean(web, cutters, "DIFFERENCE")
    drop_small_islands(web, 20.0)
    keys, loose, legends = [], [], []
    for c in caps:
        for ch in list(c.children):
            mw = ch.matrix_world.copy()
            ch.parent = None
            ch.matrix_world = mw
            legends.append(ch)
        (keys if c.name.startswith("key_") else loose).append(c)
    boolean(web, tabs + keys, "UNION")
    boolean(web, [selfie_room("key_room", z1)], "DIFFERENCE")     # גם קצות הקשת של # לא יורדים אל גוף המצלמה
    clean_degenerate(web)
    for o in legends:
        bake(o)
    leg = join_objs(legends, "keymat_legends") if legends else None
    return web, leg, loose, strain


def bake(obj):
    obj.data.transform(obj.matrix_world)
    obj.matrix_world = Matrix.Identity(4)


def join_objs(objs, name):
    for o in bpy.context.scene.objects:
        if o is not None:
            o.select_set(o in objs)
    bpy.context.view_layer.objects.active = objs[0]
    bpy.ops.object.join()
    out = bpy.context.view_layer.objects.active
    out.name = name
    return out


def bbox(obj):
    vs = [obj.matrix_world @ v.co for v in obj.data.vertices]
    return [min(v[i] for v in vs) for i in range(3)], [max(v[i] for v in vs) for i in range(3)]


def a1_plate(parts):
    """parts: [(שם, אובייקט, להפוך?, עמודה, [נלווים])]. מסובב (הפנים למטה), מניח על המשטח ומסדר
    בשלוש עמודות במגש 180×180. נלווים (הספרות) זזים יחד עם החלק."""
    flip = Matrix.Rotation(math.pi, 4, "Y")
    for name, obj, do_flip, col, extra in parts:
        for o in [obj] + extra:
            if do_flip:
                o.matrix_world = flip @ o.matrix_world
            bake(o)
    cols = {}
    for p in parts:
        cols.setdefault(p[3], []).append(p)
    size = {}
    for p in parts:
        mn, mx = bbox(p[1])
        size[p[0]] = (mx[0] - mn[0], mx[1] - mn[1])
    # בכל עמודה: שורות מלמעלה למטה. OK ומקש העוצמה נכנסים לשורה של טבעת החצים
    col_rows = {}
    for c, ps in cols.items():
        rows = []
        for p in ps:
            if rows and p[0] in ("ok_key", "volume_rocker"):
                rows[-1].append(p)
            else:
                rows.append([p])
        col_rows[c] = rows
    col_w = {c: max(sum(size[p[0]][0] for p in row) + A1_SPACING * (len(row) - 1) for row in rows)
             for c, rows in col_rows.items()}
    col_h = {c: sum(max(size[p[0]][1] for p in row) for row in rows) + A1_SPACING * (len(rows) - 1)
             for c, rows in col_rows.items()}
    order = sorted(col_rows)
    total_w = sum(col_w[c] for c in order) + A1_SPACING * (len(order) - 1)
    total_h = max(col_h.values())
    usable = A1_BED - 2 * A1_MARGIN
    assert total_w <= usable and total_h <= usable, f"המגש לא נכנס ב-A1 mini: {total_w:.1f} x {total_h:.1f}"
    x = (A1_BED - total_w) / 2
    for c in order:
        y = (A1_BED + total_h) / 2
        for row in col_rows[c]:
            rh = max(size[p[0]][1] for p in row)
            xx = x
            for name, obj, _, _, extra in row:
                mn, mx = bbox(obj)
                d = Vector((xx - mn[0], y - rh - mn[1] + (rh - size[name][1]) / 2, -mn[2]))
                for o in [obj] + extra:
                    o.data.transform(Matrix.Translation(d))
                xx += size[name][0] + A1_SPACING
            y -= rh + A1_SPACING
        x += col_w[c] + A1_SPACING
    return dict(plate_mm=[round(total_w, 1), round(total_h, 1)], bed_mm=[A1_BED, A1_BED])


def write_3mf(path, items):
    """3MF פשוט: כל חלק אובייקט; מקלדת + ספרות = אובייקט אחד עם שני חלקים (לצבע שני ב-Bambu Studio)."""
    import zipfile
    res, build, oid = [], [], 0

    def mesh_obj(obj, name):
        nonlocal oid
        oid += 1
        bm = bmesh.new()
        bm.from_mesh(obj.data)
        bm.transform(obj.matrix_world)
        bmesh.ops.triangulate(bm, faces=bm.faces)
        bm.verts.index_update()
        vs = "".join(f'<vertex x="{v.co.x:.4f}" y="{v.co.y:.4f}" z="{v.co.z:.4f}"/>' for v in bm.verts)
        ts = "".join(f'<triangle v1="{f.verts[0].index}" v2="{f.verts[1].index}" v3="{f.verts[2].index}"/>'
                     for f in bm.faces)
        bm.free()
        res.append(f'<object id="{oid}" type="model" name="{name}"><mesh><vertices>{vs}</vertices>'
                   f'<triangles>{ts}</triangles></mesh></object>')
        return oid

    for name, obj, extra in items:
        if extra is None:
            build.append(mesh_obj(obj, name))
        else:
            a, b = mesh_obj(obj, name), mesh_obj(extra, name + "_legends")
            oid += 1
            res.append(f'<object id="{oid}" type="model" name="{name}"><components>'
                       f'<component objectid="{a}"/><component objectid="{b}"/></components></object>')
            build.append(oid)
    model = ('<?xml version="1.0" encoding="UTF-8"?>'
             '<model unit="millimeter" xml:lang="en-US" '
             'xmlns="http://schemas.microsoft.com/3dmanufacturing/core/2015/02">'
             f'<resources>{"".join(res)}</resources><build>'
             + "".join(f'<item objectid="{i}"/>' for i in build) + "</build></model>")
    with zipfile.ZipFile(path, "w", zipfile.ZIP_DEFLATED) as z:
        z.writestr("[Content_Types].xml",
                   '<?xml version="1.0" encoding="UTF-8"?><Types '
                   'xmlns="http://schemas.openxmlformats.org/package/2006/content-types">'
                   '<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>'
                   '<Default Extension="model" ContentType="application/vnd.ms-package.3dmanufacturing-3dmodel+xml"/>'
                   '</Types>')
        z.writestr("_rels/.rels",
                   '<?xml version="1.0" encoding="UTF-8"?><Relationships '
                   'xmlns="http://schemas.openxmlformats.org/package/2006/relationships">'
                   '<Relationship Target="/3D/3dmodel.model" Id="rel0" '
                   'Type="http://schemas.microsoft.com/3dmanufacturing/2013/01/3dmodel"/></Relationships>')
        z.writestr("3D/3dmodel.model", model)


def main_a1():
    out = os.path.join(HERE, "out", "a1_mini")
    os.makedirs(out, exist_ok=True)
    back = build_back_housing()
    front = build_front_housing()
    caps = build_keys_in_place()
    keymat, legends, loose, strain = build_keymat(caps)
    by = {o.name.split(".")[0]: o for o in loose}
    ring, ok, rocker = by["dpad_ring"], by["ok_key"], by["volume_rocker"]
    rocker.matrix_world = Matrix.Identity(4)     # צורת ההדפסה: לפי הצירים המקומיים, הצד החיצוני ב-+z
    islands = count_islands(keymat)
    solid = {n: count_islands(o) for n, o in (("back", back), ("front", front))}   # חייב להיות 1
    parts = [
        ("back_housing", back, not BACK_FLAT, 0, []),     # הפתח למטה: העיגול והסמל למעלה, נקיים מתמיכות
        ("front_housing", front, True, 1, []),
        ("keymat", keymat, True, 0, [legends] if legends else []),
        ("dpad_ring", ring, True, 1, []),
        ("ok_key", ok, True, 1, []),
        ("volume_rocker", rocker, True, 1, []),
    ]
    # 3.4: ברוחב 59.5 הכול כבר לא נכנס למגש אחד. מגש לגוף ומגש למקשים
    plates = dict(housing=parts[:2], keys=parts[2:])
    layout = {k: a1_plate(ps) for k, ps in plates.items()}
    report = dict(dims=dict(outer=[BODY_W, BODY_L, BODY_T], split_z=round(SEAM_Z, 2)),
                  hash_key=HASH, grid=grid_report(), layout=layout,
                  keymat_islands=islands, housing_islands=solid, hinge_strain_pct=strain,
                  design_issues=check_design())
    for name, obj, *_ in parts:
        report[name] = check_mesh(obj)
    if legends:
        report["keymat_legends"] = check_mesh(legends)
    stl = {}
    for name, obj, *_ in parts:
        stl[name] = os.path.join(out, f"a1_{name}.stl")
        export_stl(obj, stl[name])
    if legends:
        stl["keymat_legends"] = os.path.join(out, "a1_keymat_legends.stl")
        export_stl(legends, stl["keymat_legends"])
    # STL אחד לכל מגש (בלי מילוי הספרות - החריטה נשארת ריקה, צבע אחד), ו-3MF
    report["3mf"] = {}
    for k, ps in plates.items():
        copies = []
        for name, obj, *_ in ps:
            c = obj.copy()
            c.data = obj.data.copy()
            bpy.context.scene.collection.objects.link(c)
            copies.append(c)
        allp = join_objs(copies, f"a1_{k}_all")
        stl[f"{k}_all"] = os.path.join(out, f"a1_mini_{k}_plate_all.stl")
        export_stl(allp, stl[f"{k}_all"])
        bpy.data.objects.remove(allp, do_unlink=True)
        report["3mf"][k] = os.path.join(out, f"a1_mini_{k}_plate.3mf")
        write_3mf(report["3mf"][k], [(n, o, legends if n == "keymat" else None) for n, o, *_ in ps])
    report["stl"] = stl
    keys_ok = all(report[n]["ok"] for n, *_ in parts)
    report["ok"] = keys_ok and islands == 1 and set(solid.values()) == {1} and not report["design_issues"] and max(strain.values()) < 1.2
    with open(os.path.join(out, "report.json"), "w", encoding="utf-8") as f:
        json.dump(report, f, ensure_ascii=False, indent=2)
    print(json.dumps({k: report[k] for k in ("layout", "keymat_islands", "housing_islands", "hinge_strain_pct", "design_issues", "ok")},
                     ensure_ascii=False, indent=2))
    if not report["ok"]:
        print("!!! A1 mini: יש בעיה - לבדוק את report.json לפני הדפסה")


FIT_ONLY = os.environ.get("V3_FIT_ONLY") == "1"
# 25.10: כל הרצועה התחתונה (שתי הפינות, USB, מיקרופון, # וחלון הסלפי) - בודקים גם את הכיפה של # ואת העדשה
FIT_KEYS = {"7", "8", "9", "*", "0", "#"}
FIT_BOX = dict(x0=-BODY_W / 2 - 1, x1=BODY_W / 2 + 1, y0=-BODY_L / 2 - 1, y1=-49.0)


def fit_test(back, front, keys):
    """#43: פינה תחתונה-שמאלית בלבד (חזית + גב + 3 מקשים) להדפסה מהירה. #44: גרסה לכל SKIRT_GAP."""
    tag = f"gap{int(round(SKIRT_GAP * 100)):03d}"
    out = {}
    b = FIT_BOX
    for name, obj in (("front", front), ("back", back)):
        c = obj.copy()
        c.data = obj.data.copy()
        bpy.context.scene.collection.objects.link(c)
        box = rr_prism("fit_box", b["x1"] - b["x0"], b["y1"] - b["y0"], 0.5, -5, BODY_T + 5,
                       loc=((b["x0"] + b["x1"]) / 2, (b["y0"] + b["y1"]) / 2, 0))
        boolean(c, [box], "INTERSECT")
        c.name = f"fit_{name}_{tag}"
        path = os.path.join(OUT, f"fit_test_{name}_{tag}.stl")
        export_stl(c, path)
        out[name] = dict(stl=path, mesh=check_mesh(c))
        bpy.data.objects.remove(c, do_unlink=True)
    plate = print_plate([k for k in keys if not k.name.startswith(("volume", "dpad", "ok"))])
    out["keys"] = os.path.join(OUT, f"fit_test_keys_{tag}.stl")
    export_stl(plate, out["keys"])
    out["keys_mesh"] = check_mesh(plate)
    out["legends"] = os.path.join(OUT, f"fit_test_keys_legends_clear_{tag}.stl")
    export_stl(LEGEND_PLATE, out["legends"])
    out["legends_mesh"] = check_mesh(LEGEND_PLATE)
    return out


def main():
    clear_scene()
    if A1MINI:
        main_a1()
        return
    if FIT_ONLY:
        back = build_back_housing()
        front = build_front_housing()
        keys = build_keys_in_place()
        res = fit_test(back, front, keys)
        with open(os.path.join(OUT, f"fit_test_gap{int(round(SKIRT_GAP * 100)):03d}.json"), "w", encoding="utf-8") as f:
            json.dump(res, f, ensure_ascii=False, indent=2)
        print(json.dumps(res, ensure_ascii=False))
        return
    back = build_back_housing()
    front = build_front_housing()
    keys = build_keys_in_place()
    plate = print_plate(keys)
    preview = build_internals_preview()

    report = dict(
        dims=dict(outer=[BODY_W, BODY_L, BODY_T], split_z=round(SEAM_Z, 2)),
        grid=grid_report(),
        back_housing=check_mesh(back),
        front_housing=check_mesh(front),
        keycaps=check_mesh(plate),
        keycaps_legends_clear=check_mesh(LEGEND_PLATE),
        design_issues=check_design(),
    )
    stl = {
        "back_housing": os.path.join(OUT, "qin_f22_pro_back_housing.stl"),
        "front_housing": os.path.join(OUT, "qin_f22_pro_front_housing.stl"),
        "keycaps": os.path.join(OUT, "qin_f22_pro_keycaps.stl"),
    }
    export_stl(back, stl["back_housing"])
    export_stl(front, stl["front_housing"])
    export_stl(plate, stl["keycaps"])
    stl["keycaps_legends_clear"] = os.path.join(OUT, "qin_f22_pro_keycaps_legends_clear.stl")
    export_stl(LEGEND_PLATE, stl["keycaps_legends_clear"])
    LEGEND_PLATE.hide_render = True
    report["stl"] = stl
    print(json.dumps(report, ensure_ascii=False, indent=2))
    if os.environ.get("V3_NO_RENDER") != "1":
        report["renders"] = render_views(back, front, keys, preview, plate)

    blend = os.path.join(OUT, "qin_f22_pro_housing.blend")
    bpy.ops.wm.save_as_mainfile(filepath=blend)
    report["blend"] = blend
    with open(os.path.join(OUT, "report.json"), "w", encoding="utf-8") as f:
        json.dump(report, f, ensure_ascii=False, indent=2)
    if not all(report[k]["ok"] for k in ("back_housing", "front_housing", "keycaps")):
        print("!!! רשת לא תקינה - לבדוק את report.json לפני הדפסה")


if __name__ == "__main__":
    main()
