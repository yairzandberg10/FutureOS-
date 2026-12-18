// חשבון ומנוי: ניסיון, מימוש קוד הפעלה, ביטול וחידוש, מסמך הזכאות, שחזור בטלפון חדש, מחיקה.
// כל הנתיבים כאן דורשים טוקן מכשיר (devices.js). החשבון נוצר בפעם הראשונה שצריך אותו
// (ניסיון או קוד), והמכשיר שיצר אותו הוא הבעלים. אין אימייל ואין טלפון.

import { HttpError, json, readJson, clock, newId, sha256Hex, randomDigits, normalizeCode, formatCode, requireQuota, clientNet, intVar, HOUR, DAY } from "./util.js";
import { policy, effectiveState, startTrial, grant, cancel as cancelSub, resume as resumeSub, ENTITLED } from "./subscription.js";
import { buildEntitlement, signEntitlement } from "./entitlement.js";

export const ACTIVATION_CODE_LENGTH = 20; // 20 ספרות (66 ביט), מוצג כ-XXXX-XXXX-XXXX-XXXX-XXXX
export const RECOVERY_CODE_LENGTH = 24; // 24 ספרות (80 ביט)

export const hashActivationCode = (code) => sha256Hex(`fp-code|${code}`);
export const hashRecoveryCode = (code) => sha256Hex(`fp-recovery|${code}`);

// ---------- גישה ל-D1 ----------

export async function loadAccountState(env, accountId) {
  if (!accountId) return { account: null, sub: null, members: [] };
  const [account, sub, members] = await Promise.all([
    env.DB.prepare("SELECT id, owner_device_id, created_at FROM accounts WHERE id = ?1").bind(accountId).first(),
    env.DB.prepare("SELECT * FROM subscriptions WHERE account_id = ?1").bind(accountId).first(),
    env.DB.prepare("SELECT id, role, model, joined_at FROM devices WHERE account_id = ?1 ORDER BY role = 'owner' DESC, joined_at, id").bind(accountId).all(),
  ]);
  return { account, sub, members: members.results };
}

/** תנאי SQL אופציונלי שמצמיד כתיבה לכך שקוד ההפעלה נוצל בבקשה הזו (ר' redeem). */
const always = () => ({ sql: "1", args: [] });

export function codeGuard(codeHash, accountId, t) {
  return (n) => ({
    sql: `EXISTS (SELECT 1 FROM activation_codes WHERE code_hash = ?${n} AND redeemed_account = ?${n + 1} AND redeemed_at = ?${n + 2})`,
    args: [codeHash, accountId, t],
  });
}

export function upsertSubStmt(env, accountId, sub, source, t, guard = always) {
  const g = guard(9);
  return env.DB.prepare(
    `INSERT INTO subscriptions (account_id, plan, status, kind, period_end, cancelled_at, source, updated_at)
     SELECT ?1, ?2, ?3, ?4, ?5, ?6, ?7, ?8 WHERE ${g.sql}
     ON CONFLICT(account_id) DO UPDATE SET plan = excluded.plan, status = excluded.status, kind = excluded.kind,
       period_end = excluded.period_end, cancelled_at = excluded.cancelled_at, source = excluded.source,
       updated_at = excluded.updated_at`,
  ).bind(accountId, sub.plan, sub.status, sub.kind, sub.period_end, sub.cancelled_at ?? null, source, t, ...g.args);
}

export function eventStmt(env, accountId, event, detail, t, guard = always) {
  const g = guard(5);
  return env.DB.prepare(`INSERT INTO plus_events (account_id, event, detail, at) SELECT ?1, ?2, ?3, ?4 WHERE ${g.sql}`).bind(
    accountId,
    event,
    detail,
    t,
    ...g.args,
  );
}

/** חשבון חדש שהמכשיר הוא הבעלים שלו. מחזיר את המשפטים לכתיבה ואת קוד השחזור (מוצג פעם אחת). */
async function newAccount(env, device, t, guard = always, id = newId()) {
  const recovery = randomDigits(RECOVERY_CODE_LENGTH);
  const g1 = guard(5);
  const g2 = guard(4);
  const stmts = [
    env.DB.prepare(`INSERT INTO accounts (id, owner_device_id, recovery_hash, created_at) SELECT ?1, ?2, ?3, ?4 WHERE ${g1.sql}`).bind(
      id,
      device.id,
      await hashRecoveryCode(recovery),
      t,
      ...g1.args,
    ),
    env.DB.prepare(
      `UPDATE devices SET account_id = ?1, role = 'owner', joined_at = ?2 WHERE id = ?3 AND account_id IS NULL AND ${g2.sql}`,
    ).bind(id, t, device.id, ...g2.args),
  ];
  return { id, recoveryCode: formatCode(recovery), stmts };
}

/**
 * חשבון ישן שהמכשיר הוא היחיד בו ואין בו גישה (אין מנוי או שפג) לא חוסם הצטרפות למשפחה או
 * שחזור: מוחקים אותו. כל מצב אחר (יש מנוי פעיל, או שיש עוד מכשירים) = 409.
 */
export async function dissolveIfIdle(env, device, now, pol) {
  if (!device.account_id) return [];
  const { sub, members } = await loadAccountState(env, device.account_id);
  if (members.length > 1 || ENTITLED.has(effectiveState(sub, now, pol))) throw new HttpError(409, "already_in_account");
  return [
    env.DB.prepare("UPDATE devices SET account_id = NULL, role = NULL, joined_at = NULL WHERE id = ?1").bind(device.id),
    env.DB.prepare("DELETE FROM plus_events WHERE account_id = ?1").bind(device.account_id),
    env.DB.prepare("DELETE FROM accounts WHERE id = ?1").bind(device.account_id),
  ];
}

export function requireOwner(device) {
  if (!device.account_id) throw new HttpError(404, "no_account");
  if (device.role !== "owner") throw new HttpError(403, "not_owner");
}

/** מסמך זכאות חתום, מהמצב הנוכחי ב-D1. */
export async function entitlementFor(env, deviceId) {
  const device = await env.DB.prepare("SELECT id, account_id, role, trial_used, linked_device_id FROM devices WHERE id = ?1")
    .bind(deviceId)
    .first();
  if (!device) throw new HttpError(401, "unauthorized");
  const { sub, members } = await loadAccountState(env, device.account_id);
  const ent = buildEntitlement(env, policy(env), { device, sub, memberCount: members.length, now: clock(env) });
  return signEntitlement(env, ent);
}

// ---------- נתיבים ----------

/** GET /v1/plus/entitlement - הבדיקה היומית של הטלפון. */
export async function getEntitlement(env, device) {
  await requireQuota(env, "entitlement", device.id, intVar(env, "ENTITLEMENT_PER_DAY", 48), DAY);
  return json(await entitlementFor(env, device.id));
}

/** POST /v1/plus/trial - תקופת ניסיון, פעם אחת למכשיר. */
export async function trial(env, device) {
  const pol = policy(env);
  const t = clock(env);
  if (device.trial_used) throw new HttpError(409, "trial_not_available");
  let accountId = device.account_id;
  let created = null;
  const stmts = [];
  if (accountId) {
    requireOwner(device);
    const { sub } = await loadAccountState(env, accountId);
    if (sub) throw new HttpError(409, "trial_not_available");
  } else {
    created = await newAccount(env, device, t);
    accountId = created.id;
    stmts.push(...created.stmts);
  }
  const sub = startTrial(null, t, pol);
  stmts.push(
    upsertSubStmt(env, accountId, sub, "trial", t),
    env.DB.prepare("UPDATE devices SET trial_used = 1 WHERE id = ?1").bind(device.id),
    eventStmt(env, accountId, "trial_started", `${pol.trialDays}d`, t),
  );
  await env.DB.batch(stmts);
  const out = await entitlementFor(env, device.id);
  return json(created ? { ...out, recovery_code: created.recoveryCode } : out, 201);
}

/**
 * POST /v1/plus/redeem {code} - מימוש קוד הפעלה (במקום תשלום, בינתיים).
 *
 * חד-פעמי גם במרוץ: הכתיבה הראשונה ב-batch מסמנת את הקוד כמנוצל רק אם עוד לא נוצל ולא פג,
 * וכל שאר הכתיבות (חשבון חדש, מנוי, יומן) מותנות בכך שהקוד סומן על ידי הבקשה הזו בדיוק.
 * D1 מריץ batch כטרנזקציה אחת, כך שאין מצב של "קוד נוצל ומנוי לא עודכן".
 */
export async function redeem(request, env, device) {
  // ניחוש קודים: 10^20 אפשרויות, ועוד מגבלה למכשיר ולרשת
  await requireQuota(env, "redeem", device.id, intVar(env, "REDEEM_PER_HOUR", 5), HOUR);
  await requireQuota(env, "redeem_net", clientNet(request), intVar(env, "REDEEM_PER_NET_DAY", 30), DAY);

  const body = await readJson(request, 1024);
  const code = normalizeCode(body.code, ACTIVATION_CODE_LENGTH);
  if (!code) throw new HttpError(400, "bad_code");
  const codeHash = await hashActivationCode(code);
  const t = clock(env);
  const pol = policy(env);

  const row = await env.DB.prepare("SELECT plan, days, expires_at, redeemed_at FROM activation_codes WHERE code_hash = ?1")
    .bind(codeHash)
    .first();
  if (!row) throw new HttpError(404, "bad_code");
  if (row.redeemed_at) throw new HttpError(410, "code_used");
  if (row.expires_at <= t) throw new HttpError(410, "code_expired");

  let accountId = device.account_id;
  let sub = null;
  let members = [];
  if (accountId) {
    requireOwner(device);
    ({ sub, members } = await loadAccountState(env, accountId));
    if (members.length > pol.maxDevices[row.plan]) throw new HttpError(409, "family_has_members");
  } else {
    accountId = newId(); // נקבע מראש כדי שהתנאי של הקוד יצביע על החשבון החדש
  }
  const next = grant(sub, t, pol, { days: row.days, plan: row.plan });
  const guard = codeGuard(codeHash, accountId, t);

  const stmts = [
    env.DB.prepare(
      "UPDATE activation_codes SET redeemed_at = ?1, redeemed_account = ?2 WHERE code_hash = ?3 AND redeemed_at IS NULL AND expires_at > ?1",
    ).bind(t, accountId, codeHash),
  ];
  let created = null;
  if (!device.account_id) {
    created = await newAccount(env, device, t, guard, accountId);
    stmts.push(...created.stmts);
  }
  stmts.push(upsertSubStmt(env, accountId, next, "code", t, guard), eventStmt(env, accountId, "code_redeemed", `${row.plan}/${row.days}d`, t, guard));
  const results = await env.DB.batch(stmts);
  if (!results[0].meta.changes) throw new HttpError(410, "code_used");

  const out = await entitlementFor(env, device.id);
  return json(created ? { ...out, recovery_code: created.recoveryCode } : out, 200);
}

/** POST /v1/plus/cancel - ביטול חידוש. הגישה נשארת עד סוף התקופה. */
export async function cancel(env, device) {
  requireOwner(device);
  const t = clock(env);
  const { sub } = await loadAccountState(env, device.account_id);
  const next = cancelSub(sub, t, policy(env));
  await env.DB.batch([upsertSubStmt(env, device.account_id, next, sub.source, t), eventStmt(env, device.account_id, "cancelled", "", t)]);
  return json(await entitlementFor(env, device.id));
}

/** POST /v1/plus/resume - ביטול הביטול, לפני סוף התקופה. */
export async function resume(env, device) {
  requireOwner(device);
  const t = clock(env);
  const { sub } = await loadAccountState(env, device.account_id);
  const next = resumeSub(sub, t, policy(env));
  await env.DB.batch([upsertSubStmt(env, device.account_id, next, sub.source, t), eventStmt(env, device.account_id, "resumed", "", t)]);
  return json(await entitlementFor(env, device.id));
}

/**
 * POST /v1/plus/recover {recovery_code} - טלפון חדש (או אחרי איפוס) לוקח את החשבון.
 * הטלפון הקודם של הבעלים מנותק מהחשבון וכל הטוקנים שלו מבוטלים. מונפק קוד שחזור חדש.
 */
export async function recover(request, env, device) {
  await requireQuota(env, "recover", device.id, intVar(env, "RECOVER_PER_HOUR", 5), HOUR);
  await requireQuota(env, "recover_net", clientNet(request), intVar(env, "RECOVER_PER_NET_DAY", 20), DAY);
  const body = await readJson(request, 1024);
  const code = normalizeCode(body.recovery_code, RECOVERY_CODE_LENGTH);
  if (!code) throw new HttpError(400, "bad_code");
  const account = await env.DB.prepare("SELECT id, owner_device_id FROM accounts WHERE recovery_hash = ?1")
    .bind(await hashRecoveryCode(code))
    .first();
  if (!account) throw new HttpError(404, "bad_code");

  const t = clock(env);
  const pol = policy(env);
  const stmts = [];
  if (device.account_id !== account.id) stmts.push(...(await dissolveIfIdle(env, device, t, pol)));
  const fresh = randomDigits(RECOVERY_CODE_LENGTH);
  if (account.owner_device_id !== device.id) {
    stmts.push(
      env.DB.prepare(
        "UPDATE devices SET account_id = NULL, role = NULL, joined_at = NULL, token_gen = token_gen + 1 WHERE id = ?1 AND account_id = ?2",
      ).bind(account.owner_device_id, account.id),
    );
  }
  stmts.push(
    env.DB.prepare("UPDATE devices SET account_id = ?1, role = 'owner', joined_at = COALESCE(joined_at, ?2) WHERE id = ?3").bind(
      account.id,
      t,
      device.id,
    ),
    env.DB.prepare("UPDATE accounts SET owner_device_id = ?1, recovery_hash = ?2 WHERE id = ?3").bind(
      device.id,
      await hashRecoveryCode(fresh),
      account.id,
    ),
    eventStmt(env, account.id, "recovered", "", t),
  );
  await env.DB.batch(stmts);
  return json({ ...(await entitlementFor(env, device.id)), recovery_code: formatCode(fresh) });
}

/**
 * DELETE /v1/plus/me - "מחק את המידע שלי" של Future+.
 * בעלים עם בני משפחה: הבעלות עוברת לבן המשפחה הוותיק, והמנוי ממשיך בשבילם.
 * בעלים לבד: החשבון, המנוי, ההזמנות והיומן נמחקים.
 */
export async function deleteMe(env, device) {
  const stmts = [];
  if (device.account_id) {
    const { members } = await loadAccountState(env, device.account_id);
    const others = members.filter((m) => m.id !== device.id);
    if (device.role === "owner" && others.length) {
      stmts.push(
        env.DB.prepare("UPDATE accounts SET owner_device_id = ?1 WHERE id = ?2").bind(others[0].id, device.account_id),
        env.DB.prepare("UPDATE devices SET role = 'owner' WHERE id = ?1").bind(others[0].id),
      );
    } else if (device.role === "owner") {
      stmts.push(
        env.DB.prepare("DELETE FROM plus_events WHERE account_id = ?1").bind(device.account_id),
        env.DB.prepare("UPDATE devices SET account_id = NULL WHERE id = ?1").bind(device.id),
        env.DB.prepare("DELETE FROM accounts WHERE id = ?1").bind(device.account_id),
      );
    }
  }
  stmts.push(env.DB.prepare("DELETE FROM devices WHERE id = ?1").bind(device.id));
  await env.DB.batch(stmts);
  return new Response(null, { status: 204 });
}
