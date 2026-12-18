// API של המנהל (יאיר): יצירת קודי הפעלה, מצב חשבון, הענקה וביטול ידניים, סטטיסטיקה.
// מוגן ב-Cloudflare Access בדיוק כמו /admin של שרת המשוב: ה-Worker מאמת בעצמו את ה-JWT
// שמגיע ב-Cf-Access-Jwt-Assertion. מקומית בלבד (ENVIRONMENT=local): טוקן קבוע ב-X-Admin-Token.
//
// POST /admin/codes {count, plan, days, valid_days, batch}  -> {codes: [...]}  (הקודים מוצגים פעם אחת בלבד)
// GET  /admin/codes                                          -> כמה נוצרו/מומשו בכל batch
// GET  /admin/accounts/<id>                                  -> מנוי, מצב, מכשירים, יומן
// POST /admin/accounts/<id>/grant {days, plan}               -> מוסיף ימים (פיצוי, תמיכה)
// POST /admin/accounts/<id>/revoke                           -> מצב expired מיד (החזר כספי, הונאה)
// GET  /admin/stats                                          -> כמה חשבונות בכל מצב

import { HttpError, json, readJson, clock, randomDigits, formatCode, timingSafeEqual, base64urlDecode, DAY } from "./util.js";
import { policy, effectiveState, grant, revoke, PLANS, STATES } from "./subscription.js";
import { ACTIVATION_CODE_LENGTH, hashActivationCode, loadAccountState, upsertSubStmt, eventStmt } from "./accounts.js";

const BATCH_RE = /^[\w.-]{0,40}$/;
const ID_RE = /^[0-9a-f-]{36}$/;
let jwksCache = { at: 0, keys: [] };

async function accessKeys(env) {
  if (Date.now() - jwksCache.at < 10 * 60 * 1000 && jwksCache.keys.length) return jwksCache.keys;
  const res = await fetch(`https://${env.ACCESS_TEAM_DOMAIN}/cdn-cgi/access/certs`);
  if (!res.ok) throw new HttpError(503, "access_certs_unavailable");
  jwksCache = { at: Date.now(), keys: (await res.json()).keys || [] };
  return jwksCache.keys;
}

export async function requireAdmin(request, env) {
  if (env.ENVIRONMENT === "local" && env.LOCAL_ADMIN_TOKEN) {
    if (timingSafeEqual(request.headers.get("x-admin-token") || "", env.LOCAL_ADMIN_TOKEN)) return "local-admin";
  }
  if (!env.ACCESS_TEAM_DOMAIN || !env.ACCESS_AUD || !env.ADMIN_EMAIL) throw new HttpError(503, "admin_disabled");
  const parts = (request.headers.get("cf-access-jwt-assertion") || "").split(".");
  if (parts.length !== 3) throw new HttpError(401, "unauthorized");
  let header;
  let payload;
  try {
    header = JSON.parse(new TextDecoder().decode(base64urlDecode(parts[0])));
    payload = JSON.parse(new TextDecoder().decode(base64urlDecode(parts[1])));
  } catch {
    throw new HttpError(401, "unauthorized");
  }
  if (header.alg !== "RS256") throw new HttpError(401, "unauthorized");
  const jwk = (await accessKeys(env)).find((k) => k.kid === header.kid);
  if (!jwk) throw new HttpError(401, "unauthorized");
  const key = await crypto.subtle.importKey("jwk", jwk, { name: "RSASSA-PKCS1-v1_5", hash: "SHA-256" }, false, ["verify"]);
  const ok = await crypto.subtle.verify("RSASSA-PKCS1-v1_5", key, base64urlDecode(parts[2]), new TextEncoder().encode(`${parts[0]}.${parts[1]}`));
  const aud = Array.isArray(payload.aud) ? payload.aud : [payload.aud];
  const nowS = Math.floor(Date.now() / 1000);
  if (!ok || !aud.includes(env.ACCESS_AUD) || !(payload.exp > nowS)) throw new HttpError(401, "unauthorized");
  if (String(payload.email || "").toLowerCase() !== env.ADMIN_EMAIL.toLowerCase()) throw new HttpError(403, "forbidden");
  return payload.email;
}

export async function handleAdmin(request, env, path) {
  await requireAdmin(request, env);
  const method = request.method;
  if (path === "/admin/codes" && method === "POST") return createCodes(request, env);
  if (path === "/admin/codes" && method === "GET") return codeBatches(env);
  if (path === "/admin/stats" && method === "GET") return stats(env);
  const m = /^\/admin\/accounts\/([0-9a-f-]{36})(?:\/(grant|revoke))?$/.exec(path);
  if (m && ID_RE.test(m[1])) {
    if (!m[2] && method === "GET") return accountInfo(env, m[1]);
    if (m[2] === "grant" && method === "POST") return adminGrant(request, env, m[1]);
    if (m[2] === "revoke" && method === "POST") return adminRevoke(env, m[1]);
  }
  throw new HttpError(404, "not_found");
}

async function createCodes(request, env) {
  const body = await readJson(request, 2048);
  const count = body.count;
  const days = body.days;
  const validDays = body.valid_days ?? 365;
  const batch = body.batch ?? "";
  if (!Number.isInteger(count) || count < 1 || count > 500) throw new HttpError(400, "bad_count");
  if (!PLANS.includes(body.plan)) throw new HttpError(400, "bad_plan");
  if (!Number.isInteger(days) || days < 1 || days > 3660) throw new HttpError(400, "bad_days");
  if (!Number.isInteger(validDays) || validDays < 1 || validDays > 1830) throw new HttpError(400, "bad_valid_days");
  if (typeof batch !== "string" || !BATCH_RE.test(batch)) throw new HttpError(400, "bad_batch");

  const t = clock(env);
  const codes = [];
  const stmts = [];
  for (let i = 0; i < count; i++) {
    const code = randomDigits(ACTIVATION_CODE_LENGTH);
    codes.push(formatCode(code));
    stmts.push(
      env.DB.prepare(
        "INSERT INTO activation_codes (code_hash, plan, days, batch, expires_at, created_at) VALUES (?1, ?2, ?3, ?4, ?5, ?6)",
      ).bind(await hashActivationCode(code), body.plan, days, batch, t + validDays * DAY, t),
    );
  }
  await env.DB.batch(stmts);
  return json({ codes, plan: body.plan, days, batch, expires_at: t + validDays * DAY }, 201);
}

async function codeBatches(env) {
  const { results } = await env.DB.prepare(
    `SELECT batch, plan, days, COUNT(*) AS created, COUNT(redeemed_at) AS redeemed, MIN(expires_at) AS expires_at
       FROM activation_codes GROUP BY batch, plan, days ORDER BY batch`,
  ).all();
  return json({ batches: results });
}

async function accountInfo(env, id) {
  const { account, sub, members } = await loadAccountState(env, id);
  if (!account) throw new HttpError(404, "not_found");
  const { results: events } = await env.DB.prepare("SELECT event, detail, at FROM plus_events WHERE account_id = ?1 ORDER BY at DESC LIMIT 50")
    .bind(id)
    .all();
  return json({ account, subscription: sub, state: effectiveState(sub, clock(env), policy(env)), members, events });
}

async function adminGrant(request, env, id) {
  const body = await readJson(request, 1024);
  const { account, sub } = await loadAccountState(env, id);
  if (!account) throw new HttpError(404, "not_found");
  const t = clock(env);
  const next = grant(sub, t, policy(env), { days: body.days, plan: body.plan ?? sub?.plan ?? "individual" });
  await env.DB.batch([upsertSubStmt(env, id, next, "admin", t), eventStmt(env, id, "granted_by_admin", `${next.plan}/${body.days}d`, t)]);
  return json({ subscription: next, state: effectiveState(next, t, policy(env)) });
}

async function adminRevoke(env, id) {
  const { account, sub } = await loadAccountState(env, id);
  if (!account) throw new HttpError(404, "not_found");
  const t = clock(env);
  const next = revoke(sub, t);
  await env.DB.batch([upsertSubStmt(env, id, next, sub.source, t), eventStmt(env, id, "expired_by_admin", "", t)]);
  return json({ subscription: next, state: "expired" });
}

async function stats(env) {
  const t = clock(env);
  const pol = policy(env);
  const counts = Object.fromEntries(STATES.map((s) => [s, 0]));
  const { results } = await env.DB.prepare("SELECT plan, status, kind, period_end FROM subscriptions").all();
  for (const sub of results) counts[effectiveState(sub, t, pol)]++;
  const devices = await env.DB.prepare("SELECT COUNT(*) AS n FROM devices").first();
  return json({ states: counts, subscriptions: results.length, devices: devices.n });
}
