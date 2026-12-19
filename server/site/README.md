# אתר Future Phone ורשימת ההמתנה

Cloudflare Worker אחד, בתוכנית החינמית של Cloudflare (Workers + D1), בלי שרת בתשלום:

- `/` האתר עם אנימציית הגלילה (`public/index.html`), ו-`/privacy.html`.
- `POST /api/waitlist` שומר נרשם: שם, נייד, מייל, יישוב, בשביל מי, כמה טלפונים, והאישור שסומן. אותו נייד פעמיים מעדכן את הרשומה. עד 5 הרשמות בשעה מכל רשת, שדה מלכודת לבוטים, ובקשות מאתרים אחרים נחסמות.
- `/admin/` אפליקציית ניהול לטלפון (אפשר להוסיף למסך הבית): כל הנרשמים, חיפוש, חיוג ו-SMS בלחיצה, ייצוא CSV ומחיקה. כניסה בסיסמה (`ADMIN_PASSWORD`) נותנת עוגיית סשן HttpOnly, Secure, SameSite=Strict ל-30 יום. אחרי 10 סיסמאות שגויות בשעה מאותה רשת הכניסה נחסמת לשעה, והחלפת הסיסמה בשרת מנתקת את כל הסשנים.

## אבטחה

- קפצ'ה Cloudflare Turnstile (חינם), שנבדקת בשרת לפני כל שמירה. אם Cloudflare לא עונה, ההרשמה נדחית.
- שדה מלכודת לבוטים, ועד 5 הרשמות בשעה מכל רשת.
- בדיקת קלט ואורכים בשרת, והשאילתות ל-D1 עם פרמטרים בלבד (יש בדיקה שמוודאת את זה).
- בלי CORS: בקשות מאתרים אחרים נחסמות, גם להרשמה וגם לניהול.
- כותרות אבטחה: CSP, HSTS, X-Frame-Options, Referrer-Policy, Permissions-Policy.
- טלפונים ומיילים יוצאים רק בתשובה לניהול אחרי כניסה, ובאפליקציה הם מוצגים כטקסט בלבד (escape). ה-CSV מוגן מנוסחאות.

## בדיקה מקומית (בלי חשבונות ובלי npm install, Node 22.5 ומעלה)

```bash
node --test
```

```bash
ADMIN_PASSWORD=local-test-password node scripts/dev-server.mjs
```

ואז `http://127.0.0.1:8788/` לאתר ו-`http://127.0.0.1:8788/admin/` לניהול.

## עלייה לאוויר

1. להוסיף ב-GitHub סוד בשם `WAITLIST_ADMIN_PASSWORD` (לפחות 12 תווים).
2. קפצ'ה: ב-Cloudflare Dashboard > Turnstile > Add widget, שם `Future Phone`, Hostname `futureos-site.<התת-דומיין שלך>.workers.dev`, Widget mode `Managed`. ב-GitHub: את Site Key שמים כמשתנה (Variables) בשם `TURNSTILE_SITE_KEY`, ואת Secret Key כסוד (Secrets) בשם `TURNSTILE_SECRET_KEY`.
3. להריץ את Actions > Deploy site. האתר עולה ב-`futureos-site.<התת-דומיין שלך>.workers.dev`, והניהול ב-`/admin/` שם.
