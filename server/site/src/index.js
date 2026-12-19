// Future Phone: רשימת המתנה (POST /api/waitlist) ואפליקציית ניהול (/admin/ + /api/admin/*).
// הקבצים הסטטיים (האתר, הפרטיות, הניהול) מוגשים מ-public. ה-Worker מטפל רק ב-/api/*.

const CONSENT_VERSION = "2026-12-19";
const SIGNUPS_PER_HOUR = 5;      // לכל רשת
const ADMIN_FAILS_PER_HOUR = 10; // ניסיונות סיסמה שגויים לכל רשת
const FOR_WHOM = ["בשבילי", "בשביל ילד או ילדה", "בשביל הורה", "בשביל מישהו אחר"];

const json = (data, status = 200, extra = {}) =>
  new Response(JSON.stringify(data), {
    status,
    headers: {
      "content-type": "application/json; charset=utf-8",
      "cache-control": "no-store",
      "x-content-type-options": "nosniff",
      "content-security-policy": "default-src 'none'; frame-ancestors 'none'",
      "strict-transport-security": "max-age=31536000; includeSubDomains",
      "referrer-policy": "no-referrer",
      ...extra,
    },
  });

const enc = new TextEncoder();
async function sha256(text) {
  const d = await crypto.subtle.digest("SHA-256", enc.encode(text));
  return [...new Uint8Array(d)].map((b) => b.toString(16).padStart(2, "0")).join("");
}
// השוואה בזמן קבוע: משווים hash של שני הצדדים, כך שגם האורך לא דולף
async function sameSecret(a, b) {
  const [x, y] = await Promise.all([sha256("pw:" + a), sha256("pw:" + b)]);
  let diff = 0;
  for (let i = 0; i < x.length; i++) diff |= x.charCodeAt(i) ^ y.charCodeAt(i);
  return diff === 0;
}
function netOf(request) {
  const ip = request.headers.get("cf-connecting-ip") || "";
  // IPv6: רשת /64, כי לכל מכשיר יש הרבה כתובות
  return ip.includes(":") ? ip.split(":").slice(0, 4).join(":") : ip;
}
async function tooMany(env, request, kind, limit) {
  const h = await sha256("net:" + (env.HASH_SALT || "futureos") + ":" + netOf(request));
  const since = Date.now() - 3600_000;
  const n = await env.DB.prepare("SELECT COUNT(*) AS n FROM waitlist_hits WHERE ip_hash=? AND kind=? AND ts>?").bind(h, kind, since).first("n");
  return { over: n >= limit, hash: h };
}
async function hit(env, hash, kind) {
  await env.DB.prepare("INSERT INTO waitlist_hits (ip_hash, kind, ts) VALUES (?,?,?)").bind(hash, kind, Date.now()).run();
  // ניקוי רשומות ישנות, כדי שהטבלה לא תגדל בלי סוף
  await env.DB.prepare("DELETE FROM waitlist_hits WHERE ts<?").bind(Date.now() - 2 * 86400_000).run();
}

const clip = (v, n) => (typeof v === "string" ? v.replace(/[\u0000-\u001f\u007f]/g, " ").trim().slice(0, n) : "");
export function normPhone(v) {
  let d = clip(v, 30).replace(/[^\d+]/g, "");
  if (d.startsWith("+972")) d = "0" + d.slice(4);
  else if (d.startsWith("972")) d = "0" + d.slice(3);
  if (/^05\d{8}$/.test(d) || /^\+\d{9,15}$/.test(d)) return d;
  return null;
}

// Cloudflare Turnstile (קפצ'ה חינמית). כשהמפתח הסודי מוגדר בשרת, אין הרשמה בלי טוקן תקין.
export async function turnstileOk(env, token, ip) {
  if (!env.TURNSTILE_SECRET_KEY) return true;
  if (typeof token !== "string" || !token || token.length > 2048) return false;
  const body = new FormData();
  body.append("secret", env.TURNSTILE_SECRET_KEY);
  body.append("response", token);
  if (ip) body.append("remoteip", ip);
  try {
    const r = await fetch("https://challenges.cloudflare.com/turnstile/v0/siteverify", { method: "POST", body });
    const j = await r.json();
    return j.success === true;
  } catch {
    return false;
  }
}

async function signup(request, env) {
  // רק מהאתר עצמו: דפדפן ששולח Origin של אתר אחר נחסם
  const origin = request.headers.get("origin");
  if (origin) {
    let host = "";
    try { host = new URL(origin).host; } catch {}
    if (host !== new URL(request.url).host) return json({ ok: false, error: "בקשה ממקור לא מוכר." }, 403);
  }
  if (!(request.headers.get("content-type") || "").includes("application/json")) return json({ ok: false, error: "בקשה לא תקינה." }, 415);
  const raw = await request.text();
  if (raw.length > 8000) return json({ ok: false, error: "בקשה גדולה מדי." }, 413);
  let b;
  try { b = JSON.parse(raw); } catch { return json({ ok: false, error: "בקשה לא תקינה." }, 400); }
  if (!b || typeof b !== "object") return json({ ok: false, error: "בקשה לא תקינה." }, 400);
  // שדה מלכודת לבוטים: אדם לא רואה אותו ולא ממלא אותו
  if (clip(b.website, 200)) return json({ ok: true });

  const name = clip(b.name, 80);
  const phone = normPhone(b.phone);
  const email = clip(b.email, 120);
  const city = clip(b.city, 60);
  const forWhom = FOR_WHOM.includes(b.for_whom) ? b.for_whom : null;
  const qtyN = Number.parseInt(b.qty, 10);
  const qty = qtyN >= 1 && qtyN <= 5 ? qtyN : null;
  if (name.length < 2) return json({ ok: false, error: "צריך שם מלא." }, 400);
  if (!phone) return json({ ok: false, error: "צריך מספר נייד, למשל 050-1234567." }, 400);
  if (email && !/^[^@\s]+@[^@\s]+\.[^@\s]+$/.test(email)) return json({ ok: false, error: "כתובת המייל לא שלמה." }, 400);
  if (b.consent !== true) return json({ ok: false, error: "כדי להצטרף צריך לסמן את האישור." }, 400);

  const rl = await tooMany(env, request, "signup", SIGNUPS_PER_HOUR);
  if (rl.over) return json({ ok: false, error: "היו הרבה ניסיונות מהרשת הזאת. אפשר לנסות שוב בעוד שעה." }, 429);
  await hit(env, rl.hash, "signup");
  if (!(await turnstileOk(env, b.turnstile, request.headers.get("cf-connecting-ip"))))
    return json({ ok: false, error: "בדיקת האבטחה לא עברה. אפשר לסמן אותה שוב ולשלוח." }, 403);

  const now = new Date().toISOString();
  const existing = await env.DB.prepare("SELECT id FROM waitlist WHERE phone=?").bind(phone).first("id");
  if (existing) {
    await env.DB.prepare("UPDATE waitlist SET name=?, email=?, city=?, for_whom=?, qty=?, consent_at=?, consent_version=?, updated_at=? WHERE id=?")
      .bind(name, email || null, city || null, forWhom, qty, now, CONSENT_VERSION, now, existing).run();
    return json({ ok: true, already: true });
  }
  await env.DB.prepare("INSERT INTO waitlist (name, phone, email, city, for_whom, qty, consent_at, consent_version, created_at, updated_at) VALUES (?,?,?,?,?,?,?,?,?,?)")
    .bind(name, phone, email || null, city || null, forWhom, qty, now, CONSENT_VERSION, now, now).run();
  return json({ ok: true }, 201);
}

// ניהול: כניסה בסיסמה יוצרת עוגיית סשן HttpOnly, Secure, SameSite=Strict. הסשן נשמר ב-D1 רק כ-hash,
// וקשור לסיסמה הנוכחית: החלפת הסיסמה בשרת מנתקת את כל הסשנים.
const SESSION_DAYS = 30;
const COOKIE = "fo_admin";
function cookieOf(request) {
  const m = (request.headers.get("cookie") || "").match(new RegExp("(?:^|;\\s*)" + COOKIE + "=([A-Za-z0-9_-]{20,100})"));
  return m ? m[1] : "";
}
function sameOrigin(request) {
  const o = request.headers.get("origin");
  if (!o) return true;
  try { return new URL(o).host === new URL(request.url).host; } catch { return false; }
}
async function pwTag(pw) { return (await sha256("tag:" + pw)).slice(0, 16); }

async function admin(request, env, path) {
  const pw = env.ADMIN_PASSWORD || "";
  if (pw.length < 12) return json({ ok: false, error: "הניהול עוד לא הוגדר: חסרה סיסמה בשרת." }, 503);
  if (!sameOrigin(request)) return json({ ok: false, error: "בקשה ממקור לא מוכר." }, 403);
  const tag = await pwTag(pw);

  if (path === "/api/admin/login" && request.method === "POST") {
    const rl = await tooMany(env, request, "admin-fail", ADMIN_FAILS_PER_HOUR);
    if (rl.over) return json({ ok: false, error: "יותר מדי ניסיונות. אפשר לנסות שוב בעוד שעה." }, 429);
    let given = "";
    try { given = String((JSON.parse((await request.text()).slice(0, 2000)) || {}).password || ""); } catch {}
    if (!given || !(await sameSecret(given, pw))) {
      await hit(env, rl.hash, "admin-fail");
      return json({ ok: false, error: "סיסמה שגויה." }, 401);
    }
    const raw = crypto.getRandomValues(new Uint8Array(32));
    const token = btoa(String.fromCharCode(...raw)).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
    const now = Date.now();
    await env.DB.prepare("DELETE FROM admin_sessions WHERE expires<?").bind(now).run();
    await env.DB.prepare("INSERT INTO admin_sessions (token_hash, pw_tag, created, expires) VALUES (?,?,?,?)")
      .bind(await sha256("s:" + token), tag, now, now + SESSION_DAYS * 86400_000).run();
    return json({ ok: true }, 200, {
      "set-cookie": `${COOKIE}=${token}; Path=/api/admin; Max-Age=${SESSION_DAYS * 86400}; HttpOnly; Secure; SameSite=Strict`,
    });
  }

  const token = cookieOf(request);
  const session = token
    ? await env.DB.prepare("SELECT token_hash FROM admin_sessions WHERE token_hash=? AND pw_tag=? AND expires>?").bind(await sha256("s:" + token), tag, Date.now()).first("token_hash")
    : null;
  if (!session) return json({ ok: false, error: "צריך להיכנס עם הסיסמה." }, 401);

  if (path === "/api/admin/logout" && request.method === "POST") {
    await env.DB.prepare("DELETE FROM admin_sessions WHERE token_hash=?").bind(session).run();
    return json({ ok: true }, 200, { "set-cookie": `${COOKIE}=; Path=/api/admin; Max-Age=0; HttpOnly; Secure; SameSite=Strict` });
  }
  if (path === "/api/admin/waitlist" && request.method === "GET") {
    const { results } = await env.DB.prepare(
      "SELECT id, name, phone, email, city, for_whom, qty, consent_at, consent_version, created_at, updated_at FROM waitlist ORDER BY id DESC LIMIT 5000"
    ).all();
    const phones = results.reduce((s, r) => s + (r.qty || 1), 0);
    return json({ ok: true, count: results.length, phones, rows: results });
  }
  const m = path.match(/^\/api\/admin\/waitlist\/(\d{1,12})$/);
  if (m && request.method === "DELETE") {
    const r = await env.DB.prepare("DELETE FROM waitlist WHERE id=?").bind(Number(m[1])).run();
    return json({ ok: true, deleted: r.meta?.changes || 0 });
  }
  return json({ ok: false, error: "לא נמצא." }, 404);
}

export default {
  async fetch(request, env) {
    const url = new URL(request.url);
    const path = url.pathname.replace(/\/+$/, "") || "/";
    try {
      if (path === "/api/config" && request.method === "GET") {
        // מפתח האתר של Turnstile הוא ציבורי מטבעו; הסודי נשאר בשרת
        return json({ turnstileSiteKey: env.TURNSTILE_SECRET_KEY ? env.TURNSTILE_SITE_KEY || "" : "" });
      }
      if (path === "/api/waitlist") {
        if (request.method !== "POST") return json({ ok: false, error: "לא נתמך." }, 405, { allow: "POST" });
        return await signup(request, env);
      }
      if (request.method === "OPTIONS") return json({ ok: false, error: "לא נתמך." }, 405);
      if (path.startsWith("/api/admin/")) return await admin(request, env, path);
      if (path.startsWith("/api/")) return json({ ok: false, error: "לא נמצא." }, 404);
      return env.ASSETS.fetch(request);
    } catch (e) {
      console.error(e);
      return json({ ok: false, error: "משהו לא עבד בשרת. אפשר לנסות שוב בעוד דקה." }, 500);
    }
  },
};
