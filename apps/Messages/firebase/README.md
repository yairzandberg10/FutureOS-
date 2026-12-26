# צ'אט FutureOS: הקמת השרת

צ'אט FutureOS שולח הודעות בין מכשירי FutureOS דרך האינטרנט, כמו וואטסאפ. ההודעות מוצפנות מקצה לקצה, ויש "נמסר", "נקרא", "מקליד..." ותמונות באיכות מלאה. לכל נמען אחר, או כשאין רשת, ההודעה יוצאת כ-SMS/MMS כרגיל.

עד שמוסיפים את `google-services.json`, Messages עובדת בדיוק כמו קודם.

## מה השרת רואה
רק מי שלח למי ומתי. התוכן מוצפן במכשיר השולח למפתח של הנמען (P-256 ECDH, מפתח זמני לכל הודעה, AES-256-GCM) וחתום במפתח החתימה של השולח. המפתחות הפרטיים יושבים ב-AndroidKeyStore ולא יוצאים מהמכשיר. אחרי שהנמען מקבל הודעה, היא נמחקת מהשרת. מה שלא נאסף נמחק אוטומטית אחרי 30 יום (Firestore TTL).

## מה מוגדר בפועל (נובמבר 2026)
- הצ'אט רץ על פרויקט ה-Firebase של הניווט, `futureos-navigation` (תוכנית Spark, חינם). האפליקציה `com.future.messages` רשומה בו עם טביעות SHA-1/SHA-256 של מפתח ה-debug.
- Authentication: כניסה אנונימית (Phone של Firebase דורש תוכנית בתשלום ולא בשימוש). המספרים מאומתים במכשירים ב-SMS: אימות עצמי (SMS אחד לעצמך בהפעלה) ולחיצת יד עם כל איש קשר (ר' `chatcore`, FutureChat.kt). Firestore: `(default)` ב-`europe-west1`, עם `firestore.rules` מכאן ועוד שני חוקי קריאה של הניווט בסופם (קובץ חוקים אחד לפרויקט).
- `google-services.json` נכנס לבניית ה-release מהסוד `MESSAGES_GOOGLE_SERVICES_JSON` בריפו (ר' `.github/workflows/release-apks.yml`).
- בלי תוכנית Blaze (בתשלום), ולכן בלי Storage ובלי Cloud Function:
  - תמונות בצ'אט נשמרות מוצפנות ב-Firestore עצמו, בחלקים של עד 700KB (`media/{נמען}/parts/{id}_{n}`), ונמחקות אחרי שהנמען שמר אותן.
  - במקום Push, `ChatService` מחזיק את ההאזנה לתור פתוחה גם כש-Messages סגורה, בלי התראה קבועה: FutureUI (או FutureSystemUI ב-ROM) מתחברת אליו (`ChatKeeper`), ולכן המערכת לא סוגרת אותו. כל חצי שעה יש גם משיכה, למקרה שהחיבור נפל בשקט (כ-48 קריאות ביום לטלפון, מתוך 50,000 ביום לכל הפרויקט בתוכנית החינמית).
  - טלפון אנדרואיד רגיל (`apps/Messages/touch`) מתעורר ב-Web Push שהשולח מבקש ישר מ-Google (`ChatWake.kt`). אין שרת, אין מפתח של הפרויקט, ואין מה להגדיר בקונסולה.

## הקמה (פעם אחת)
1. ב-https://console.firebase.google.com יוצרים פרויקט חדש. **מומלץ פרויקט נפרד מהניווט**, כי חוקי ה-Firestore של כל פרויקט הם קובץ אחד.
2. מוסיפים אפליקציית Android עם השם `com.future.messages`, ומוסיפים לה את טביעות ה-SHA-1 וה-SHA-256 של מפתח החתימה:
   ```bash
   keytool -list -v -keystore %USERPROFILE%\.android\debug.keystore -alias androiddebugkey -storepass android
   ```
   בלי טביעות האצבע, אימות הטלפון ייפול ל-reCAPTCHA בדפדפן, ובמכשיר מקשים אין איך לפתור אותו.
3. מורידים את `google-services.json` ושמים אותו ב-`Messages/app/`. הקובץ לא נכנס ל-git.
4. Authentication → Sign-in method: מפעילים **Phone**.
5. יוצרים Firestore (אזור `europe-west1`) ו-Storage.
6. עוברים לתוכנית **Blaze**. היא נדרשת ל-Cloud Function של ה-Push, ובשימוש אישי העלות היא אגורות.
7. פורסים מהתיקייה הזו:
   ```bash
   cd Messages/firebase/functions && npm install && cd .. && firebase use --add && firebase deploy
   ```
   `firebase deploy` מעלה את החוקים (firestore.rules, storage.rules), את ה-TTL (firestore.indexes.json) ואת הפונקציה `pushOnMessage`.
8. בונים ומתקינים את Messages. במסך ההודעות, כפתור המנעול פותח את "צ'אט FutureOS": מקלידים מספר, והקוד נקלט לבד.

## מבנה הנתונים
| נתיב | תוכן | מי ניגש |
|---|---|---|
| `users/{uid}` | מספר ושני מפתחות ציבוריים | כל משתמש מאומת קורא, רק הבעלים כותב |
| `phones/{e164}` | uid | בדיקת "האם רשום". אין אפשרות לרשום מספר שלא אומת |
| `private/{uid}` | טוקן FCM | רק הפונקציה |
| `inbox/{uid}/messages/{id}` | מעטפה מוצפנת | השולח יוצר (מזוהה לפי החשבון), רק הנמען קורא ומוחק |
| storage `media/{uid}/{id}` | תמונה מוצפנת | רק הנמען קורא ומוחק |
