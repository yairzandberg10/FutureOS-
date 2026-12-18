// עזרים משותפים: תשובות JSON, base64, hash, השוואה בזמן קבוע, שעון, ומונים לחלונות זמן.
// עותק מותאם של server/feedback/src/util.js: שני ה-Workers נפרסים בנפרד ולא חולקים קוד.

export class HttpError extends Error {
  constructor(status, code, message = code) {
    super(message);
    this.status = status;
    this.code = code;
  }
}

export function json(body, status = 200, headers = {}) {
  return new Response(JSON.stringify(body), {
    status,
    headers: { "content-type": "application/json; charset=utf-8", "cache-control": "no-store", ...headers },
  });
}

export function errorResponse(err) {
  if (err instanceof HttpError) return json({ error: err.code }, err.status);
  // שגיאה לא צפויה: לא מחזירים פרטים ללקוח
  console.error("unexpected", err && err.stack ? err.stack : String(err));
  return json({ error: "internal" }, 500);
}

/** קורא גוף JSON עם תקרת גודל. גוף גדול מדי או לא תקין = 413/400. */
export async function readJson(request, maxBytes) {
  const declared = Number(request.headers.get("content-length") || 0);
  if (declared > maxBytes) throw new HttpError(413, "too_large");
  const buf = await request.arrayBuffer();
  if (buf.byteLength > maxBytes) throw new HttpError(413, "too_large");
  try {
    const value = JSON.parse(new TextDecoder().decode(buf));
    if (value === null || typeof value !== "object" || Array.isArray(value)) throw new Error("not an object");
    return value;
  } catch {
    throw new HttpError(400, "bad_json");
  }
}

/**
 * השעון של הבקשה. בבדיקות env.CLOCK היא פונקציה שמחזירה זמן מדומה. ב-Cloudflare משתני סביבה
 * הם תמיד מחרוזות, ולכן אי אפשר להזיז את השעון בפרודקשן דרך wrangler.toml.
 */
export function clock(env) {
  return typeof env.CLOCK === "function" ? env.CLOCK() : Date.now();
}

export function newId() {
  return crypto.randomUUID();
}

export function base64url(bytes) {
  let s = "";
  for (const b of new Uint8Array(bytes)) s += String.fromCharCode(b);
  return btoa(s).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
}

export function base64urlDecode(text) {
  const s = text.replace(/-/g, "+").replace(/_/g, "/");
  return Uint8Array.from(atob(s + "===".slice((s.length + 3) % 4)), (c) => c.charCodeAt(0));
}

export function b64(bytes) {
  let s = "";
  for (const b of new Uint8Array(bytes)) s += String.fromCharCode(b);
  return btoa(s);
}

export function b64decode(text) {
  return Uint8Array.from(atob(text.replace(/\s+/g, "")), (c) => c.charCodeAt(0));
}

export async function sha256Hex(text) {
  const data = typeof text === "string" ? new TextEncoder().encode(text) : text;
  const digest = await crypto.subtle.digest("SHA-256", data);
  return [...new Uint8Array(digest)].map((b) => b.toString(16).padStart(2, "0")).join("");
}

/** השוואת מחרוזות באורך זהה בלי לדלוף זמן לפי מיקום ההבדל הראשון. */
export function timingSafeEqual(a, b) {
  if (typeof a !== "string" || typeof b !== "string" || a.length !== b.length) return false;
  let diff = 0;
  for (let i = 0; i < a.length; i++) diff |= a.charCodeAt(i) ^ b.charCodeAt(i);
  return diff === 0;
}

// כל הקודים ספרות בלבד: הטלפון בלי מסך מגע ובלי מקלדת מלאה, ואות במקלדת T9 דורשת כמה לחיצות.

/** קוד של length ספרות אקראיות (דגימה בלי הטיה: בתים 250-255 נזרקים). */
export function randomDigits(length) {
  let out = "";
  while (out.length < length) {
    for (const b of crypto.getRandomValues(new Uint8Array(length * 2))) {
      if (b < 250 && out.length < length) out += String(b % 10);
    }
  }
  return out;
}

/** מנרמל קוד שהמשתמש הקליד: בלי רווחים ומקפים, ספרות בלבד, באורך המדויק. null אם לא תקין. */
export function normalizeCode(input, length) {
  if (typeof input !== "string" || input.length > 64) return null;
  const s = input.replace(/[\s-]/g, "");
  return s.length === length && /^[0-9]+$/.test(s) ? s : null;
}

/** מפצל קוד לקבוצות לתצוגה: 1234-5678-... */
export function formatCode(code, group = 4) {
  return code.match(new RegExp(`.{1,${group}}`, "g")).join("-");
}

/**
 * מגדיל מונה של חלון זמן ומחזיר true אם עדיין בתוך המגבלה.
 * כל קריאה היא כתיבה אחת ל-D1, ולכן מגבילים רק נתיבים שבאמת צריך (ר' design.md, עומס).
 */
export async function takeQuota(env, kind, subject, limit, windowMs) {
  const t = clock(env);
  const windowStart = Math.floor(t / windowMs) * windowMs;
  // המפתח שומר hash ולא את הכתובת עצמה: כתובת IP לא נכתבת ל-D1 אף פעם
  const key = `${kind}:${(await sha256Hex(`${kind}|${subject}`)).slice(0, 24)}:${windowStart}`;
  const row = await env.DB.prepare(
    `INSERT INTO counters (key, count, expires_at) VALUES (?1, 1, ?2)
     ON CONFLICT(key) DO UPDATE SET count = count + 1
     RETURNING count`,
  )
    .bind(key, windowStart + windowMs)
    .first();
  if (Math.random() < 0.01) {
    await env.DB.prepare("DELETE FROM counters WHERE expires_at < ?1").bind(t).run();
  }
  return row.count <= limit;
}

export async function requireQuota(env, kind, subject, limit, windowMs) {
  if (!(await takeQuota(env, kind, subject, limit, windowMs))) throw new HttpError(429, "rate_limited");
}

/** מפתח הרשת של הלקוח: IPv4 מלא, או קידומת /64 ב-IPv6 (כמו בשרת המשוב). */
export function clientNet(request) {
  const ip = (request.headers.get("cf-connecting-ip") || "").trim().toLowerCase();
  if (!ip) return "unknown";
  if (!ip.includes(":")) return ip;
  const [head, tail = ""] = ip.split("::");
  const left = head ? head.split(":") : [];
  const right = tail ? tail.split(":") : [];
  const groups = ip.includes("::") ? [...left, ...Array(Math.max(0, 8 - left.length - right.length)).fill("0"), ...right] : left;
  return groups.slice(0, 4).map((g) => g.replace(/^0+(?=.)/, "")).join(":") + "::/64";
}

/** מספר שלם ממשתנה סביבה, עם ברירת מחדל. */
export function intVar(env, name, fallback) {
  const n = Number(env[name]);
  return Number.isFinite(n) && env[name] !== undefined && env[name] !== "" ? n : fallback;
}

export const MINUTE = 60 * 1000;
export const HOUR = 60 * MINUTE;
export const DAY = 24 * HOUR;
