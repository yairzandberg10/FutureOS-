// הזכאות (entitlement): מסמך JSON חתום ב-ECDSA P-256 שאומר לטלפון מה מגיע לו ועד מתי.
//
// הטלפון שומר את המסמך ואת החתימה, ובודק אותם גם בלי רשת (evaluateOffline). המפתח הציבורי
// נכנס לבניית Settings (כמו future.update.pubkey של העדכונים), והמפתח הפרטי הוא הסוד
// ENTITLEMENT_SIGNING_KEY של ה-Worker. אותו מסמך חתום יכול לשמש גם את שרת המשוב כדי לבדוק
// שמכשיר זכאי להעלות גיבוי, בלי מסד משותף (ר' design.md, "גיבוי").
//
// פורמט: {entitlement: "<JSON כמחרוזת>", sig: "<base64 של r||s>"}. מאמתים את המחרוזת כמו שהיא,
// ורק אחר כך מפענחים אותה. זה אותו פורמט כמו ה-manifest של העדכונים.

import { HttpError, b64, b64decode, DAY } from "./util.js";
import { ENTITLED, accessUntil, effectiveState } from "./subscription.js";

export const ENTITLEMENT_VERSION = 1;
const DEFAULT_FEATURES = "backup,priority_updates";

let keyCache = { raw: null, key: null };
async function signingKey(env) {
  const raw = env.ENTITLEMENT_SIGNING_KEY;
  if (!raw) throw new HttpError(503, "entitlements_disabled");
  if (keyCache.raw === raw) return keyCache.key;
  const key = await crypto.subtle.importKey("pkcs8", b64decode(raw), { name: "ECDSA", namedCurve: "P-256" }, false, ["sign"]);
  keyCache = { raw, key };
  return key;
}

export function features(env) {
  return String(env.PLUS_FEATURES ?? DEFAULT_FEATURES)
    .split(",")
    .map((s) => s.trim())
    .filter((s) => /^[a-z_]{1,32}$/.test(s));
}

/** בונה את מסמך הזכאות של מכשיר. sub ו-account יכולים להיות null (אין מנוי). */
export function buildEntitlement(env, pol, { device, sub, memberCount, now }) {
  const state = effectiveState(sub, now, pol);
  const entitled = ENTITLED.has(state);
  const offlineDays = Number(env.OFFLINE_DAYS || 14);
  return {
    v: ENTITLEMENT_VERSION,
    device_id: device.id,
    // שרת המשוב בודק שהשדה הזה שווה למכשיר שמעלה את הגיבוי (design.md, "גיבוי")
    linked_device_id: device.linked_device_id || null,
    account_id: device.account_id || null,
    role: device.role || null,
    plan: sub ? sub.plan : null,
    state,
    features: entitled ? features(env) : [],
    period_end: sub ? sub.period_end : 0,
    access_until: accessUntil(sub, now, pol),
    renew_needed: state === "grace" || (state === "cancelled" && sub.period_end - now < 7 * DAY),
    trial_available: !device.trial_used && !sub && pol.trialDays > 0,
    members: memberCount,
    max_devices: sub ? pol.maxDevices[sub.plan] : 1,
    server_time: now,
    // אחרי התאריך הזה המסמך לא מספיק לבד: הטלפון צריך לבדוק שוב מול השרת
    valid_until: now + offlineDays * DAY,
    next_check_s: 24 * 60 * 60,
  };
}

export async function signEntitlement(env, ent) {
  const text = JSON.stringify(ent);
  const sig = await crypto.subtle.sign({ name: "ECDSA", hash: "SHA-256" }, await signingKey(env), new TextEncoder().encode(text));
  return { entitlement: text, sig: b64(sig) };
}

/**
 * אימות חתימה, כמו שהטלפון (ושרת המשוב) עושים. publicKeyB64 = SPKI של P-256 ב-base64.
 * מחזיר את המסמך המפוענח, או null אם החתימה לא תקינה.
 */
export async function verifyEntitlement(publicKeyB64, text, sigB64) {
  try {
    const key = await crypto.subtle.importKey("spki", b64decode(publicKeyB64), { name: "ECDSA", namedCurve: "P-256" }, false, ["verify"]);
    const ok = await crypto.subtle.verify({ name: "ECDSA", hash: "SHA-256" }, key, b64decode(sigB64), new TextEncoder().encode(text));
    if (!ok) return null;
    const ent = JSON.parse(text);
    return ent && ent.v === ENTITLEMENT_VERSION ? ent : null;
  } catch {
    return null;
  }
}

/**
 * ההחלטה בטלפון בלי רשת. זה המימוש המחייב שקוד ה-Kotlin ב-Settings צריך לשכפל (ועם אותן בדיקות).
 *
 * deviceId          המזהה של הטלפון עצמו. מסמך של מכשיר אחר לא תקף.
 * phoneNow          השעון של הטלפון. אפשר להזיז אותו אחורה, ולכן:
 * lastTrustedTime   הזמן המאוחר ביותר שהטלפון ראה ממקור אמין (server_time של מסמכים קודמים,
 *                   NITZ מהרשת הסלולרית). הזמן שבו משתמשים הוא המקסימום של שלושתם, כך
 *                   שהחזרת השעון אחורה לא מאריכה מנוי.
 */
export function evaluateOffline(ent, { deviceId, phoneNow, lastTrustedTime = 0 }) {
  if (!ent || ent.device_id !== deviceId) return { entitled: false, state: "invalid", features: [] };
  const now = Math.max(phoneNow, ent.server_time, lastTrustedTime);
  if (now > ent.valid_until) return { entitled: false, state: "needs_check", features: [], now };
  if (!ent.access_until || now >= ent.access_until) {
    return { entitled: false, state: ent.state === "none" ? "none" : "expired", features: [], now };
  }
  let state = ent.state;
  if (state === "active" && now >= ent.period_end) state = "grace";
  return { entitled: true, state, features: ent.features, renew_needed: state === "grace" || ent.renew_needed, now };
}
