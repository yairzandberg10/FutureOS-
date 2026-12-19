-- רשימת ההמתנה. הכול IF NOT EXISTS, כך שהרצה חוזרת לא מוחקת נתונים.
CREATE TABLE IF NOT EXISTS waitlist (
  id INTEGER PRIMARY KEY AUTOINCREMENT,
  name TEXT NOT NULL,
  phone TEXT NOT NULL UNIQUE,
  email TEXT,
  city TEXT,
  for_whom TEXT,
  qty INTEGER,
  consent_at TEXT NOT NULL,
  consent_version TEXT NOT NULL,
  created_at TEXT NOT NULL,
  updated_at TEXT NOT NULL
);
CREATE TABLE IF NOT EXISTS waitlist_hits (
  ip_hash TEXT NOT NULL,
  kind TEXT NOT NULL,
  ts INTEGER NOT NULL
);
CREATE INDEX IF NOT EXISTS waitlist_hits_ip ON waitlist_hits (ip_hash, kind, ts);
CREATE TABLE IF NOT EXISTS admin_sessions (
  token_hash TEXT PRIMARY KEY,
  pw_tag TEXT NOT NULL,
  created INTEGER NOT NULL,
  expires INTEGER NOT NULL
);
