// זהות המכשיר: רישום עם מפתח ציבורי, הנפקת טוקן קצר-מועד, ואימות כל בקשה.
//
// 1. הטלפון יוצר זוג מפתחות ECDSA P-256 ב-Android Keystore (המפתח הפרטי לא יוצא מהחומרה),
//    ושולח את המפתח הציבורי: POST /v1/plus/register {pubkey, model?} -> {device_id}.
// 2. פעם ביום (הסנכרון היומי) הטלפון חותם על "futureplus-token|<device_id>|<ts>" ושולח
//    POST /v1/plus/token {device_id, ts, sig} -> {token, expires_at, entitlement, sig}.
//    התשובה כוללת גם את מסמך הזכאות החתום, כך שהבדיקה היומית היא בקשה אחת וכתיבה אחת ל-D1.
//    ts חייב להיות קרוב לשעון השרת וגדול מה-ts הקודם, כך שחתימה שנגנבה לא עובדת פעמיים.
// 3. כל שאר הבקשות: Authorization: Bearer <token>. הטוקן חתום ב-HMAC-SHA256 (סוד TOKEN_SECRET),
//    קשור ל-device_id ול-token_gen. הגדלת token_gen (מחיקה, הסרה ממשפחה, שחזור) מבטלת אותו מיד.
//
// בשרת אין סוד ששייך למכשיר: גם מי שקורא את כל ה-D1 לא יכול להתחזות לטלפון.

import {
  HttpError, json, readJson, clock, newId, sha256Hex, base64url, base64urlDecode,
  b64decode, requireQuota, clientNet, intVar, MINUTE, HOUR, DAY,
} from "./util.js";
import { entitlementFor } from "./accounts.js";

const ID_RE = /^[0-9a-f-]{36}$/;
const MODEL_RE = /^[\w.\-+ ()]{0,64}$/;
const TOKEN_SKEW_MS = 10 * MINUTE;

export function tokenMessage(deviceId, ts) {
  return `futureplus-token|${deviceId}|${ts}`;
}

async function importPublicKey(spkiB64) {
  if (typeof spkiB64 !== "string" || spkiB64.length < 80 || spkiB64.length > 200) throw new HttpError(400, "bad_pubkey");
  try {
    return await crypto.subtle.importKey("spki", b64decode(spkiB64), { name: "ECDSA", namedCurve: "P-256" }, false, ["verify"]);
  } catch {
    throw new HttpError(400, "bad_pubkey");
  }
}

/**
 * Android Keystore מחזיר חתימת ECDSA בקידוד DER, ו-WebCrypto מצפה ל-r||s (64 בתים).
 * מקבלים את שניהם: 64 בתים = כבר r||s, אחרת מפרקים DER.
 */
export function signatureToRaw(sig) {
  if (sig.length === 64) return sig;
  if (sig.length < 8 || sig[0] !== 0x30 || sig[1] !== sig.length - 2) throw new HttpError(401, "bad_signature");
  let off = 2;
  const out = new Uint8Array(64);
  for (let part = 0; part < 2; part++) {
    if (sig[off] !== 0x02) throw new HttpError(401, "bad_signature");
    const len = sig[off + 1];
    let int = sig.slice(off + 2, off + 2 + len);
    off += 2 + len;
    while (int.length > 32 && int[0] === 0) int = int.slice(1);
    if (int.length > 32) throw new HttpError(401, "bad_signature");
    out.set(int, part * 32 + (32 - int.length));
  }
  if (off !== sig.length) throw new HttpError(401, "bad_signature");
  return out;
}

/** POST /v1/plus/register {pubkey, model?, linked_device_id?} -> {device_id} */
export async function register(request, env) {
  // הרישום פתוח (אין עדיין הוכחה שהמכשיר הוא טלפון FutureOS אמיתי, ר' design.md), ולכן
  // מגבילים לפי רשת. מכשיר מזויף לא מקבל כלום בחינם: אין לו מנוי, וניסיון הוא פעם אחת למכשיר.
  const net = clientNet(request);
  await requireQuota(env, "register", net, intVar(env, "REGISTER_PER_HOUR", 20), HOUR);
  await requireQuota(env, "register_day", net, intVar(env, "REGISTER_PER_DAY", 40), DAY);

  const body = await readJson(request, 2048);
  await importPublicKey(body.pubkey);
  const model = body.model == null || body.model === "" ? null : body.model;
  if (model !== null && (typeof model !== "string" || !MODEL_RE.test(model))) throw new HttpError(400, "bad_model");

  // המזהה של אותו טלפון בשרת המשוב, כדי ששער הגיבוי שם יוכל לבדוק שמסמך הזכאות שייך לו
  const linked = body.linked_device_id == null || body.linked_device_id === "" ? null : body.linked_device_id;
  if (linked !== null && (typeof linked !== "string" || !ID_RE.test(linked))) throw new HttpError(400, "bad_linked_device_id");

  const pubkeyHash = await sha256Hex(body.pubkey);
  const existing = await env.DB.prepare("SELECT id FROM devices WHERE pubkey_hash = ?1").bind(pubkeyHash).first();
  if (existing) throw new HttpError(409, "already_registered");

  const id = newId();
  const t = clock(env);
  await env.DB.prepare(
    "INSERT INTO devices (id, pubkey_hash, pubkey, model, linked_device_id, created_at, last_seen) VALUES (?1, ?2, ?3, ?4, ?5, ?6, ?6)",
  )
    .bind(id, pubkeyHash, body.pubkey, model, linked, t)
    .run();
  return json({ device_id: id }, 201);
}

async function hmacKey(env) {
  const secret = env.TOKEN_SECRET;
  if (typeof secret !== "string" || secret.length < 32) throw new HttpError(503, "tokens_disabled");
  return crypto.subtle.importKey("raw", new TextEncoder().encode(secret), { name: "HMAC", hash: "SHA-256" }, false, [
    "sign",
    "verify",
  ]);
}

export async function signToken(env, payload) {
  const body = base64url(new TextEncoder().encode(JSON.stringify(payload)));
  const mac = await crypto.subtle.sign("HMAC", await hmacKey(env), new TextEncoder().encode(`v1.${body}`));
  return `v1.${body}.${base64url(mac)}`;
}

/** POST /v1/plus/token {device_id, ts, sig} -> {token, expires_at, entitlement, sig} */
export async function issueToken(request, env) {
  const body = await readJson(request, 2048);
  const deviceId = body.device_id;
  const ts = body.ts;
  if (typeof deviceId !== "string" || !ID_RE.test(deviceId)) throw new HttpError(400, "bad_device_id");
  if (!Number.isSafeInteger(ts)) throw new HttpError(400, "bad_ts");
  if (typeof body.sig !== "string" || body.sig.length > 200) throw new HttpError(400, "bad_signature");

  const t = clock(env);
  if (Math.abs(ts - t) > TOKEN_SKEW_MS) throw new HttpError(401, "clock_skew");

  const device = await env.DB.prepare("SELECT id, pubkey, token_gen, last_token_ts FROM devices WHERE id = ?1")
    .bind(deviceId)
    .first();
  if (!device) throw new HttpError(401, "unauthorized");
  if (ts <= device.last_token_ts) throw new HttpError(401, "replayed");
  // הגבלת קצב בלי כתיבה נוספת ל-D1: טוקן אחד לכל TOKEN_MIN_INTERVAL_S לכל מכשיר, לפי ה-ts החתום
  if (ts < device.last_token_ts + intVar(env, "TOKEN_MIN_INTERVAL_S", 60) * 1000) throw new HttpError(429, "rate_limited");

  let ok = false;
  try {
    const sig = signatureToRaw(b64decode(body.sig));
    const key = await importPublicKey(device.pubkey);
    ok = await crypto.subtle.verify({ name: "ECDSA", hash: "SHA-256" }, key, sig, new TextEncoder().encode(tokenMessage(deviceId, ts)));
  } catch {
    ok = false;
  }
  if (!ok) {
    // רק כישלונות נספרים (כתיבה ל-D1 רק כשמישהו מנסה לנחש), לפי רשת
    await requireQuota(env, "token_fail", clientNet(request), intVar(env, "TOKEN_FAILS_PER_NET_HOUR", 30), HOUR);
    throw new HttpError(401, "unauthorized");
  }

  // התנאי ב-WHERE סוגר מרוץ: שתי בקשות עם אותו ts, רק אחת מעדכנת
  const res = await env.DB.prepare("UPDATE devices SET last_token_ts = ?1, last_seen = ?2 WHERE id = ?3 AND last_token_ts < ?1")
    .bind(ts, t, deviceId)
    .run();
  if (!res.meta.changes) throw new HttpError(401, "replayed");

  const expiresAt = t + intVar(env, "TOKEN_TTL_HOURS", 24) * HOUR;
  const token = await signToken(env, { d: deviceId, g: device.token_gen, e: expiresAt });
  // הבדיקה היומית של הטלפון היא הבקשה הזו בלבד: הטוקן ומסמך הזכאות באותה תשובה
  // בלי מפתח חתימה (שרת שלא הוגדר עד הסוף) הטוקן עדיין מונפק, בלי המסמך
  const ent = env.ENTITLEMENT_SIGNING_KEY ? await entitlementFor(env, deviceId) : {};
  return json({ token, expires_at: expiresAt, ...ent });
}

/** מאמת Authorization: Bearer <token>. מחזיר את שורת המכשיר, או זורק 401. */
export async function authenticate(request, env) {
  const auth = request.headers.get("authorization") || "";
  const m = /^Bearer (v1\.([A-Za-z0-9_-]{10,400})\.([A-Za-z0-9_-]{43}))$/.exec(auth);
  if (!m) throw new HttpError(401, "unauthorized");
  const ok = await crypto.subtle.verify("HMAC", await hmacKey(env), base64urlDecode(m[3]), new TextEncoder().encode(`v1.${m[2]}`));
  if (!ok) throw new HttpError(401, "unauthorized");
  let payload;
  try {
    payload = JSON.parse(new TextDecoder().decode(base64urlDecode(m[2])));
  } catch {
    throw new HttpError(401, "unauthorized");
  }
  if (!payload || typeof payload.d !== "string" || !Number.isSafeInteger(payload.e)) throw new HttpError(401, "unauthorized");
  if (clock(env) >= payload.e) throw new HttpError(401, "token_expired");

  const device = await env.DB.prepare(
    "SELECT id, account_id, role, token_gen, trial_used, joined_at FROM devices WHERE id = ?1",
  )
    .bind(payload.d)
    .first();
  if (!device || device.token_gen !== payload.g) throw new HttpError(401, "unauthorized");
  return device;
}

