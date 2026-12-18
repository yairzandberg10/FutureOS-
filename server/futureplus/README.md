# שרת Future+ (מנויים) של FutureOS

> **השרת הזה לא נפרס לשום מקום.** אין workflow שפורס אותו, ב-`wrangler.toml` יש `database_id` מדומה ו-`workers_dev = false`, ואין בו סודות. פריסה, יצירת מסד D1 והוספת בדיקות ל-CI רק אחרי אישור מפורש של יאיר, ואחרי שהוחלטו המחירים, תקופת הניסיון והתוכנית המשפחתית (מסמך העיצוב, סעיף "מה יאיר צריך להחליט").

Cloudflare Worker אחד עם D1, בשכבה החינמית בלבד: חשבון שקשור למכשיר (בלי אימייל), מנוי עם מצבים (ניסיון, פעיל, grace, מבוטל, פג), קודי הפעלה במקום ספק תשלומים, משפחה של עד 4 מכשירים, כל הקודים ספרות בלבד (מקלדת T9), ומסמך זכאות חתום שהטלפון בודק גם בלי רשת.

השרת נפרד מ-`server/feedback` (שם נפרס אוטומטית בכל push, ולכן לא נגעו בו). הגיבוי המוצפן נשאר שם. איך Future+ שולט בו: מסמך העיצוב, סעיף "גיבוי".

## מה יש כאן

| קובץ | מה הוא עושה |
|-|-|
| `src/index.js` | ניתוב הבקשות |
| `src/devices.js` | רישום מכשיר עם מפתח ציבורי, הנפקת טוקן בחתימת המכשיר, אימות טוקן |
| `src/subscription.js` | מכונת המצבים של המנוי (פונקציות טהורות) |
| `src/accounts.js` | ניסיון, מימוש קוד, ביטול וחידוש, שחזור בטלפון חדש, מחיקה |
| `src/family.js` | הזמנה, הצטרפות, עזיבה והסרה במשפחה |
| `src/entitlement.js` | מסמך הזכאות החתום, ו-`evaluateOffline`: ההחלטה בטלפון בלי רשת |
| `src/payments.js` | ממשק לספק תשלומים עתידי. היום: `501 payments_not_configured` |
| `src/admin.js` | יצירת קודי הפעלה, מצב חשבון, הענקה וביטול ידניים (Cloudflare Access) |
| `migrations/0001_init.sql` | הטבלאות ב-D1 |
| `scripts/local-env.mjs` | D1 מקומי מעל `node:sqlite`, לבדיקות |
| `scripts/fixtures.mjs` | טלפון מדומה עם מפתח משלו, ושעון שאפשר להזיז |
| `test/` | הבדיקות |

## בדיקות (בלי חשבונות ובלי `npm install`)

צריך Node 22.5 ומעלה.

```bash
node --test
```

## API

כל הנתיבים של מכשיר (חוץ מ-`register` ו-`token`) שולחים `Authorization: Bearer <token>`.

| נתיב | מה |
|-|-|
| `POST /v1/plus/register` | `{pubkey, model?}` (SPKI של P-256, base64) מחזיר `{device_id}` |
| `POST /v1/plus/token` | `{device_id, ts, sig}`: חתימת המכשיר על `futureplus-token\|<device_id>\|<ts>`. מחזיר `{token, expires_at, entitlement, sig}`. זו הבדיקה היומית |
| `GET /v1/plus/entitlement` | `{entitlement, sig}` מעודכן, למשל אחרי מימוש קוד |
| `POST /v1/plus/trial` | תקופת ניסיון, פעם אחת למכשיר. מחזיר גם `recovery_code` של 24 ספרות (פעם אחת) |
| `POST /v1/plus/redeem` | `{code}` קוד הפעלה של 20 ספרות (`1234-5678-...`). חד-פעמי |
| `POST /v1/plus/cancel`, `POST /v1/plus/resume` | ביטול חידוש, וביטול הביטול (בעלים) |
| `POST /v1/plus/recover` | `{recovery_code}`: טלפון חדש לוקח את החשבון, הישן מנותק |
| `POST /v1/plus/checkout` | היום תמיד 501: אין ספק תשלומים |
| `POST /v1/plus/family/invite` | קוד הזמנה של 10 ספרות, 48 שעות, חד-פעמי (בעלים, תוכנית משפחתית) |
| `POST /v1/plus/family/join` | `{code}` |
| `GET /v1/plus/family` | המכשירים בחשבון |
| `DELETE /v1/plus/family/members/<id>`, `POST /v1/plus/family/leave` | הסרה ועזיבה |
| `DELETE /v1/plus/me` | מחיקת המכשיר מ-Future+ (בעלים עם משפחה: הבעלות עוברת) |
| `POST /admin/codes` | `{count, plan, days, valid_days, batch}`: הקודים מוצגים פעם אחת בלבד |
| `GET /admin/codes`, `GET /admin/stats`, `GET /admin/accounts/<id>` | מצב |
| `POST /admin/accounts/<id>/grant`, `.../revoke` | הענקה וביטול ידניים |

## מה צריך כדי לפרוס (רק אחרי אישור)

1. `npx wrangler d1 create futureplus`, ולהעתיק את ה-`database_id` ל-`wrangler.toml`.
2. `npx wrangler d1 migrations apply futureplus --remote`
3. סודות, כל אחד בפקודה נפרדת, הערך מוקלד כשמתבקש: `npx wrangler secret put TOKEN_SECRET` ו-`npx wrangler secret put ENTITLEMENT_SIGNING_KEY` (זוג מפתחות P-256; המפתח הציבורי נכנס לבניית Settings).
4. Cloudflare Access על `/admin/*`, וערכי `ACCESS_TEAM_DOMAIN`, `ACCESS_AUD`, `ADMIN_EMAIL` ב-`wrangler.toml`.
5. job בדיקות ב-`build.yml` (הקטע המוצע במסמך העיצוב), ורק אחר כך workflow פריסה נפרד.
