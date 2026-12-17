-- סכמת D1 (SQLite) של שרת Future+. מסד נפרד בשם futureplus, לא המסד futureos של שרת המשוב.
-- הרצה (רק אחרי אישור של יאיר): wrangler d1 migrations apply futureplus --remote
-- מקומית ובבדיקות: scripts/local-env.mjs מריץ את כל הקבצים בתיקייה לפי הסדר.
--
-- עיקרון: מינימום מידע. אין אימייל, אין מספר טלפון, אין IMEI, אין שם. רק מזהים אקראיים,
-- מפתח ציבורי של המכשיר, ותאריכים של המנוי.

-- מכשיר = זהות. המפתח הפרטי נוצר ב-Android Keystore ולא יוצא מהטלפון; כאן רק המפתח הציבורי.
CREATE TABLE IF NOT EXISTS devices (
  id              TEXT PRIMARY KEY,            -- UUID שהשרת מנפיק
  pubkey_hash     TEXT NOT NULL UNIQUE,        -- SHA-256 של המפתח הציבורי (מונע רישום כפול של אותו מפתח)
  pubkey          TEXT NOT NULL,               -- SPKI של P-256, base64
  model           TEXT,
  linked_device_id TEXT,                       -- המזהה של אותו טלפון בשרת המשוב (לשער הגיבוי), אופציונלי
  account_id      TEXT REFERENCES accounts(id) ON DELETE SET NULL,
  role            TEXT,                        -- owner | member | NULL
  joined_at       INTEGER,
  token_gen       INTEGER NOT NULL DEFAULT 1,  -- הגדלה מבטלת את כל הטוקנים שהונפקו למכשיר
  last_token_ts   INTEGER NOT NULL DEFAULT 0,  -- ה-ts האחרון שנחתם; חייב לעלות (נגד שידור חוזר)
  trial_used      INTEGER NOT NULL DEFAULT 0,  -- תקופת ניסיון אחת לכל מכשיר, גם אחרי מחיקת חשבון
  created_at      INTEGER NOT NULL,
  last_seen       INTEGER NOT NULL
);
CREATE INDEX IF NOT EXISTS devices_account ON devices(account_id);

-- חשבון = מי שמחזיק מנוי. בעלים אחד, ובתוכנית משפחתית עד FAMILY_MAX_DEVICES מכשירים.
CREATE TABLE IF NOT EXISTS accounts (
  id              TEXT PRIMARY KEY,
  owner_device_id TEXT NOT NULL,
  recovery_hash   TEXT NOT NULL UNIQUE,        -- SHA-256 של קוד השחזור; הקוד עצמו מוצג פעם אחת בטלפון
  created_at      INTEGER NOT NULL
);

-- המנוי של החשבון. המצב האפקטיבי (trial/active/grace/cancelled/expired) מחושב בזמן קריאה
-- מ-status + kind + period_end (src/subscription.js), ולכן אין Cron ואין כתיבות "מעבר מצב".
CREATE TABLE IF NOT EXISTS subscriptions (
  account_id      TEXT PRIMARY KEY REFERENCES accounts(id) ON DELETE CASCADE,
  plan            TEXT NOT NULL,               -- individual | family
  status          TEXT NOT NULL,               -- active | cancelled | expired
  kind            TEXT NOT NULL,               -- trial | paid (מה מממן את התקופה הנוכחית)
  period_end      INTEGER NOT NULL,            -- עד מתי התקופה הנוכחית (ms)
  cancelled_at    INTEGER,
  source          TEXT NOT NULL,               -- trial | code | payment:<ספק> | admin
  updated_at      INTEGER NOT NULL
);

-- קודי הפעלה (במקום ספק תשלומים, בינתיים): 20 ספרות. רק hash נשמר; הקוד עצמו מוצג פעם אחת למנהל.
CREATE TABLE IF NOT EXISTS activation_codes (
  code_hash        TEXT PRIMARY KEY,
  plan             TEXT NOT NULL,              -- individual | family
  days             INTEGER NOT NULL,
  batch            TEXT NOT NULL DEFAULT '',   -- למשל "launch-2027-01" (מה נמכר איפה)
  expires_at       INTEGER NOT NULL,           -- עד מתי אפשר לממש
  created_at       INTEGER NOT NULL,
  redeemed_at      INTEGER,
  redeemed_account TEXT                        -- מזהה אקראי בלבד; נשאר אחרי מחיקת חשבון לביקורת
);
CREATE INDEX IF NOT EXISTS activation_codes_batch ON activation_codes(batch);

-- הזמנה למשפחה: 10 ספרות, חד-פעמי, תקף 48 שעות.
CREATE TABLE IF NOT EXISTS family_invites (
  code_hash       TEXT PRIMARY KEY,
  account_id      TEXT NOT NULL REFERENCES accounts(id) ON DELETE CASCADE,
  expires_at      INTEGER NOT NULL,
  created_at      INTEGER NOT NULL
);
CREATE INDEX IF NOT EXISTS family_invites_account ON family_invites(account_id);

-- יומן שינויים במנוי (לתמיכה ולבירור "למה אין לי גישה"). בלי תוכן, רק סוג ותאריך.
CREATE TABLE IF NOT EXISTS plus_events (
  id              INTEGER PRIMARY KEY AUTOINCREMENT,
  account_id      TEXT NOT NULL,
  event           TEXT NOT NULL,               -- trial_started | code_redeemed | cancelled | resumed | expired_by_admin | payment
  detail          TEXT NOT NULL DEFAULT '',    -- למשל "family/365"
  at              INTEGER NOT NULL
);
CREATE INDEX IF NOT EXISTS plus_events_account ON plus_events(account_id, at);

-- מונים לחלונות זמן (הגבלת קצב). אותו מבנה כמו בשרת המשוב, אבל המפתח מכיל hash ולא כתובת IP.
CREATE TABLE IF NOT EXISTS counters (
  key             TEXT PRIMARY KEY,
  count           INTEGER NOT NULL,
  expires_at      INTEGER NOT NULL
);

-- אירועים מספק תשלומים (כשיחובר). event_id של הספק מונע עיבוד כפול של אותו webhook.
CREATE TABLE IF NOT EXISTS payment_events (
  provider        TEXT NOT NULL,
  event_id        TEXT NOT NULL,
  account_id      TEXT NOT NULL,
  type            TEXT NOT NULL,               -- paid | cancelled | refunded
  at              INTEGER NOT NULL,
  PRIMARY KEY (provider, event_id)
);
