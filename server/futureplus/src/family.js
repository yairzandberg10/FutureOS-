// תוכנית משפחתית: עד FAMILY_MAX_DEVICES מכשירים (ברירת מחדל 4, כולל הבעלים) על מנוי אחד.
//
// הבעלים יוצר קוד הזמנה קצר (10 ספרות, 48 שעות, חד-פעמי) ומקריא אותו לבן המשפחה, שמקליד
// אותו בטלפון שלו במקשים. אין אימייל, אין מספר טלפון, אין רשימת אנשי קשר בשרת.
//
// POST   /v1/plus/family/invite             -> {code, expires_at}      (בעלים)
// POST   /v1/plus/family/join   {code}      -> מסמך זכאות               (מכשיר שמצטרף)
// GET    /v1/plus/family                    -> רשימת המכשירים בחשבון     (כל חבר)
// DELETE /v1/plus/family/members/<id>                                  (בעלים מסיר חבר)
// POST   /v1/plus/family/leave                                         (חבר עוזב)

import { HttpError, json, readJson, clock, sha256Hex, randomDigits, normalizeCode, formatCode, requireQuota, clientNet, intVar, HOUR, DAY } from "./util.js";
import { policy, effectiveState, ENTITLED } from "./subscription.js";
import { loadAccountState, requireOwner, dissolveIfIdle, entitlementFor, eventStmt } from "./accounts.js";

export const INVITE_CODE_LENGTH = 10; // 10 ספרות; מספיק כי הוא חי 48 שעות ומוגבל בניסיונות
const INVITE_TTL = 48 * HOUR;
const hashInvite = (code) => sha256Hex(`fp-invite|${code}`);

export async function createInvite(env, device) {
  requireOwner(device);
  const pol = policy(env);
  const t = clock(env);
  const { sub, members } = await loadAccountState(env, device.account_id);
  if (!sub || sub.plan !== "family") throw new HttpError(409, "not_family_plan");
  if (!ENTITLED.has(effectiveState(sub, t, pol))) throw new HttpError(409, "not_entitled");
  if (members.length >= pol.maxDevices.family) throw new HttpError(409, "family_full");
  await requireQuota(env, "invite", device.account_id, intVar(env, "INVITES_PER_DAY", 10), DAY);

  const code = randomDigits(INVITE_CODE_LENGTH);
  await env.DB.batch([
    // הזמנה פתוחה אחת בכל רגע: קוד חדש מבטל את הקודמים
    env.DB.prepare("DELETE FROM family_invites WHERE account_id = ?1").bind(device.account_id),
    env.DB.prepare("INSERT INTO family_invites (code_hash, account_id, expires_at, created_at) VALUES (?1, ?2, ?3, ?4)").bind(
      await hashInvite(code),
      device.account_id,
      t + INVITE_TTL,
      t,
    ),
  ]);
  return json({ code: formatCode(code, 5), expires_at: t + INVITE_TTL }, 201);
}

export async function joinFamily(request, env, device) {
  await requireQuota(env, "join", device.id, intVar(env, "JOIN_PER_HOUR", 5), HOUR);
  await requireQuota(env, "join_net", clientNet(request), intVar(env, "JOIN_PER_NET_DAY", 30), DAY);
  const body = await readJson(request, 1024);
  const code = normalizeCode(body.code, INVITE_CODE_LENGTH);
  if (!code) throw new HttpError(400, "bad_code");
  const codeHash = await hashInvite(code);
  const t = clock(env);
  const pol = policy(env);

  const invite = await env.DB.prepare("SELECT account_id, expires_at FROM family_invites WHERE code_hash = ?1").bind(codeHash).first();
  if (!invite || invite.expires_at <= t) throw new HttpError(404, "bad_code");
  if (device.account_id === invite.account_id) throw new HttpError(409, "already_member");

  const { sub, members } = await loadAccountState(env, invite.account_id);
  if (!sub || sub.plan !== "family" || !ENTITLED.has(effectiveState(sub, t, pol))) throw new HttpError(409, "not_entitled");
  const max = pol.maxDevices.family;
  if (members.length >= max) throw new HttpError(409, "family_full");

  const stmts = await dissolveIfIdle(env, device, t, pol);
  // התקרה נבדקת שוב בתוך הכתיבה, כך ששתי הצטרפויות במקביל לא עוברות את 4
  stmts.push(
    env.DB.prepare(
      `UPDATE devices SET account_id = ?1, role = 'member', joined_at = ?2
        WHERE id = ?3 AND (SELECT COUNT(*) FROM devices WHERE account_id = ?1) < ?4
          AND EXISTS (SELECT 1 FROM family_invites WHERE code_hash = ?5 AND expires_at > ?2)`,
    ).bind(invite.account_id, t, device.id, max, codeHash),
    env.DB.prepare("DELETE FROM family_invites WHERE code_hash = ?1").bind(codeHash),
  );
  const results = await env.DB.batch(stmts);
  if (!results[results.length - 2].meta.changes) throw new HttpError(409, "family_full");
  await env.DB.batch([eventStmt(env, invite.account_id, "member_joined", "", t)]);
  return json(await entitlementFor(env, device.id));
}

export async function listFamily(env, device) {
  if (!device.account_id) throw new HttpError(404, "no_account");
  const { sub, members } = await loadAccountState(env, device.account_id);
  return json({
    plan: sub ? sub.plan : null,
    max_devices: sub ? policy(env).maxDevices[sub.plan] : 1,
    members: members.map((m) => ({ device_id: m.id, role: m.role, model: m.model, joined_at: m.joined_at, me: m.id === device.id })),
  });
}

export async function removeMember(env, device, memberId) {
  requireOwner(device);
  if (memberId === device.id) throw new HttpError(409, "owner_cannot_leave");
  const res = await env.DB.prepare(
    "UPDATE devices SET account_id = NULL, role = NULL, joined_at = NULL WHERE id = ?1 AND account_id = ?2 AND role = 'member'",
  )
    .bind(memberId, device.account_id)
    .run();
  if (!res.meta.changes) throw new HttpError(404, "not_member");
  await env.DB.batch([eventStmt(env, device.account_id, "member_removed", "", clock(env))]);
  return new Response(null, { status: 204 });
}

export async function leaveFamily(env, device) {
  if (!device.account_id) throw new HttpError(404, "no_account");
  if (device.role === "owner") throw new HttpError(409, "owner_cannot_leave");
  await env.DB.batch([
    env.DB.prepare("UPDATE devices SET account_id = NULL, role = NULL, joined_at = NULL WHERE id = ?1").bind(device.id),
    eventStmt(env, device.account_id, "member_left", "", clock(env)),
  ]);
  return new Response(null, { status: 204 });
}
