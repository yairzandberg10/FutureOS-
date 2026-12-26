# הודעות Future: גרסת ניסיון במגע

`com.future.messages.touch`, לטלפון אנדרואיד רגיל (12 ומעלה), כדי לנסות את צ'אט FutureOS בין שני מכשירים. **לא חלק מהטלפון שנמכר:** היא לא ב-ROM, לא בגרסה `apks` ולא ברשימת העדכונים. נבנית ונבדקת רק ב-`.github/workflows/messages-touch.yml`, וה-APK נשמר בטיוטת גרסה בשם `messages-touch-test`.

הצ'אט עצמו הוא אותו קוד של הטלפון, ב-`apps/Messages/chatcore`. מה ששונה נמצא ב-`ChatPlatform.kt` של כל צד:

| | Messages ב-FutureOS | גרסת המגע |
|---|---|---|
| איפה ההודעות | `content://sms`, כאפליקציית ה-SMS של הטלפון | באפליקציה עצמה (`LocalMessages`). אפליקציית ההודעות של הטלפון נשארת כמו שהיא |
| SMS של האימות | קוראת כל SMS | SMS Retriever של Google, בלי הרשאה לקרוא הודעות |
| כשהיא סגורה | FutureUI מחזיקה חיבור פתוח | Web Push ישר בין הטלפונים (`ChatWake`), וגיבוי של משיכה כל 15 דקות |

## למה אין הרשאת RECEIVE_SMS
Google Play Protect חוסם התקנה מקובץ של אפליקציה שמבקשת `RECEIVE_SMS` או `READ_SMS`. לכן תשובות ב-SMS רגיל מופיעות רק באפליקציית ההודעות של הטלפון, לא כאן.

## בדיקות
`test/two-phones.sh` מעלה שני אמולטורים: `touch_touch.py` (מגע מול מגע) ו-`phone_touch.py` (טלפון 640x960 במקשים, בלי שירותי Google, מול מגע). הסקריפטים כאן ולא ב-`.github/scripts`, כי שינוי שם בונה מחדש את כל האפליקציות.
