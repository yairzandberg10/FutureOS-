# מפת התעבורה של FutureOS

לאן כל אפליקציה בטלפון מתחברת, ולמה. עודכן 12.12.2026 לפי הקוד ב-main.
כל אפליקציה שלא מופיעה כאן לא מבקשת הרשאת INTERNET בכלל.

| אפליקציה | לאן | למה | של Google? |
|---|---|---|---|
| Translate | שרתי ML Kit של Google | הורדת מודל שפה, פעם אחת לכל שפה. התרגום וזיהוי השפה רצים בטלפון. | כן, הורדה בלבד |
| Tools | אף אחד | סורק ה-QR וסורק הטקסט משתמשים במודלים שבתוך ה-APK. INTERNET מוסר מהמניפסט. | לא |
| Navigation | tiles.openfreemap.org, nominatim/overpass/routing של OpenStreetMap, router.project-osrm.org, api.transitous.org, gtfs.mot.gov.il, HERE (תנועה ומסלולים, עם מפתח) | מפות, חיפוש כתובות, מסלולים ותחבורה ציבורית | לא |
| Navigation | firestore, identitytoolkit, securetoken, firebasestorage (googleapis.com) | שמירת מקומות ומסלולים בחשבון, ופונקציות השרת | כן (REST, בלי ספריות Google) |
| Messages | Firebase Auth, Firestore, Cloud Messaging | הצ'אט של FutureOS. נבנה רק כשיש google-services.json, ובלעדיו האפליקציה היא SMS/MMS בלבד. | כן |
| Calendar | api.open-meteo.com | מזג האוויר ביומן | לא |
| Settings | שרת FutureOS (ro.futureos.api_base), futureos-dist-amxm.onrender.com, github.com (release apks) | עדכונים חתומים, מאגר החסימות החתום, משוב | לא |
| Settings, Wallpapers | picsum.photos | 90 תמונות רקע קבועות (Unsplash) | לא |

## מה כבר נסגר
- ML Kit ב-Tools וב-Translate לא שולח סטטיסטיקות שימוש ל-Google: ה-backend של data transport מוסר מהמניפסט, והאירועים נזרקים בטלפון.
- Tools לא יכולה לגשת לרשת בכלל.

## מה עוד תלוי ב-Google
- **הצ'אט ב-Messages**: Cloud Messaging (התראות דחיפה) עובד רק כשיש בטלפון Google Play Services. בלי זה ההודעות מגיעות רק כשהאפליקציה מסנכרנת בעצמה. כדי לנתק את Google לגמרי צריך שרת צ'אט משלנו, וזה פרויקט בפני עצמו.
- **Navigation**: החשבון והשמירה רצים על Firebase. אפשר להעביר לשרת FutureOS (Cloudflare) כשהשרת עולה.
- **Translate**: הורדת המודלים. אפשר לשים את המודלים של עברית ואנגלית בתוך ה-ROM, ואז אין שום פנייה ל-Google.
