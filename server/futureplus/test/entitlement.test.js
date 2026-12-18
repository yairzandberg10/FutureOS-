// מסמך הזכאות שהטלפון מבקש ובודק גם בלי רשת, ועוד: הגבלות קצב, שחזור, מחיקה. הרצה: node --test

import { test } from "node:test";
import assert from "node:assert/strict";
import { setup, DAY } from "../scripts/fixtures.mjs";
import { verifyEntitlement, evaluateOffline } from "../src/entitlement.js";
import { b64 } from "../src/util.js";

test("the entitlement is signed and verifies with the public key that ships in Settings", async () => {
  const s = await setup();
  const p = await s.phone();
  await p.call("/v1/plus/trial", { method: "POST" });
  const { entitlement, sig } = await (await p.call("/v1/plus/entitlement")).json();
  const ent = await verifyEntitlement(s.keys.publicB64, entitlement, sig);
  assert.equal(ent.device_id, p.id);
  assert.equal(ent.state, "trial");
  assert.equal(ent.server_time, s.clock.t);
  assert.equal(ent.valid_until, s.clock.t + 14 * DAY);
  // שינוי של תו אחד = חתימה לא תקינה
  assert.equal(await verifyEntitlement(s.keys.publicB64, entitlement.replace('"trial"', '"active"'), sig), null);
});

test("the entitlement carries no personal data", async () => {
  const s = await setup();
  const p = await s.phone();
  await p.call("/v1/plus/trial", { method: "POST" });
  const ent = await s.entitlement(p);
  assert.deepEqual(Object.keys(ent).sort(), [
    "access_until", "account_id", "device_id", "features", "linked_device_id", "max_devices", "members", "next_check_s", "period_end", "plan",
    "renew_needed", "role", "server_time", "state", "trial_available", "v", "valid_until",
  ]);
});

test("the entitlement names the phone's device id on the feedback server, for the backup gate", async () => {
  const s = await setup();
  const fb = "11111111-2222-3333-4444-555555555555";
  const p = await s.phone({ linked_device_id: fb });
  assert.equal((await s.entitlement(p)).linked_device_id, fb);
  const bad = await s.call("/v1/plus/register", { method: "POST", body: { pubkey: (await s.phone({ ip: "10.0.0.7" })).pubkey + "", linked_device_id: "x" } });
  assert.equal(bad.status, 400);
});

test("rate-limit counters never store an IP address", async () => {
  const s = await setup();
  await s.phone({ ip: "192.0.2.77" });
  const { results } = await s.env.DB.prepare("SELECT key FROM counters").all();
  assert.ok(results.length > 0);
  for (const r of results) assert.ok(!r.key.includes("192.0.2"), r.key);
});

test("without the signing key the server refuses rather than send an unsigned answer", async () => {
  const s = await setup({ ENTITLEMENT_SIGNING_KEY: "" });
  const p = await s.phone();
  assert.equal((await p.call("/v1/plus/entitlement")).status, 503);
});

test("the entitlement check is rate limited per device", async () => {
  const s = await setup({ ENTITLEMENT_PER_DAY: "3" });
  const p = await s.phone();
  const statuses = [];
  for (let i = 0; i < 4; i++) statuses.push((await p.call("/v1/plus/entitlement")).status);
  assert.deepEqual(statuses, [200, 200, 200, 429]);
});

test("register and token issue are rate limited", async () => {
  const s = await setup({ REGISTER_PER_HOUR: "2", TOKEN_FAILS_PER_NET_HOUR: "2" });
  await s.phone({ ip: "198.51.100.1" });
  await s.phone({ ip: "198.51.100.1" });
  const pair = await crypto.subtle.generateKey({ name: "ECDSA", namedCurve: "P-256" }, true, ["sign", "verify"]);
  const pubkey = Buffer.from(await crypto.subtle.exportKey("spki", pair.publicKey)).toString("base64");
  const res = await s.call("/v1/plus/register", { method: "POST", body: { pubkey }, headers: { "cf-connecting-ip": "198.51.100.1" } });
  assert.equal(res.status, 429);

  // טוקן אחד לדקה למכשיר, לפי ה-ts החתום (בלי מונה ב-D1)
  const p = await s.phone({ ip: "198.51.100.2" });
  const ts = s.clock.t + 1000;
  const fast = await s.call("/v1/plus/token", { method: "POST", body: { device_id: p.id, ts, sig: b64(await p.sign(ts)) } });
  assert.equal(fast.status, 429);
  // חתימות שגויות נספרות לפי רשת
  const bad = [];
  for (let i = 1; i <= 3; i++) {
    const t2 = s.clock.t + i * 61 * 1000;
    const r = await s.call("/v1/plus/token", { method: "POST", body: { device_id: p.id, ts: t2, sig: b64(new Uint8Array(64)) } });
    bad.push(r.status);
  }
  assert.deepEqual(bad, [401, 401, 429]);
});

test("the daily token answer also carries the signed entitlement", async () => {
  const s = await setup();
  const p = await s.phone();
  await p.call("/v1/plus/trial", { method: "POST" });
  s.advance(DAY);
  const ts = s.clock.t;
  const res = await s.call("/v1/plus/token", { method: "POST", body: { device_id: p.id, ts, sig: b64(await p.sign(ts)) } });
  const body = await res.json();
  assert.ok(body.token);
  const ent = await verifyEntitlement(s.keys.publicB64, body.entitlement, body.sig);
  assert.equal(ent.state, "trial");
  assert.equal(ent.server_time, ts);
});

// ---------- ההחלטה בטלפון בלי רשת ----------

test("offline: features work until access_until, grace is computed on the phone", async () => {
  const s = await setup();
  const p = await s.phone();
  const [code] = await s.makeCodes({ days: 30 });
  await p.call("/v1/plus/redeem", { method: "POST", body: { code } });
  const ent = await s.entitlement(p);
  const t = s.clock.t;
  assert.equal(evaluateOffline(ent, { deviceId: p.id, phoneNow: t + DAY }).state, "active");
  // חלון התוקף של המסמך (14 יום) נגמר לפני המנוי: צריך בדיקה מול השרת
  assert.equal(evaluateOffline(ent, { deviceId: p.id, phoneNow: t + 15 * DAY }).state, "needs_check");

  // מסמך שנשלף ביום 29 מראה grace ביום 31 ותפוגה ביום 37, בלי רשת
  s.advance(29 * DAY);
  await p.login();
  const late = await s.entitlement(p);
  const g = evaluateOffline(late, { deviceId: p.id, phoneNow: t + 31 * DAY });
  assert.equal(g.state, "grace");
  assert.equal(g.entitled, true);
  assert.equal(g.renew_needed, true);
  const e = evaluateOffline(late, { deviceId: p.id, phoneNow: t + 37 * DAY });
  assert.equal(e.entitled, false);
  assert.equal(e.state, "expired");
});

test("offline: turning the phone clock back does not extend access", async () => {
  const s = await setup();
  const p = await s.phone();
  await p.call("/v1/plus/trial", { method: "POST" });
  s.advance(29 * DAY);
  await p.login();
  const ent = await s.entitlement(p); // server_time = יום 29
  // השעון בטלפון הוחזר ליום 1, אבל server_time מהמסמך הוא הרצפה
  const r = evaluateOffline(ent, { deviceId: p.id, phoneNow: s.clock.t - 28 * DAY });
  assert.equal(r.now, ent.server_time);
  // ואחרי סוף הניסיון לפי זמן אמין (NITZ), אין גישה גם אם השעון מראה עבר
  const after = evaluateOffline(ent, { deviceId: p.id, phoneNow: 0, lastTrustedTime: s.clock.t + 2 * DAY });
  assert.equal(after.entitled, false);
});

test("offline: a document for another device, or no subscription, gives nothing", async () => {
  const s = await setup();
  const a = await s.phone();
  const ent = await s.entitlement(a);
  assert.equal(evaluateOffline(ent, { deviceId: a.id, phoneNow: s.clock.t }).state, "none");
  assert.equal(evaluateOffline(ent, { deviceId: "someone-else", phoneNow: s.clock.t }).state, "invalid");
  assert.equal(evaluateOffline(null, { deviceId: a.id, phoneNow: s.clock.t }).entitled, false);
});

// ---------- שחזור בטלפון חדש ומחיקה ----------

test("a new phone takes over the account with the recovery code; the old phone is cut off", async () => {
  const s = await setup();
  const old = await s.phone();
  const [code] = await s.makeCodes({ days: 365 });
  const { recovery_code } = await (await old.call("/v1/plus/redeem", { method: "POST", body: { code } })).json();
  const { account_id } = await s.entitlement(old);

  const fresh = await s.phone({ ip: "10.0.0.9" });
  assert.equal((await fresh.call("/v1/plus/recover", { method: "POST", body: { recovery_code: "0000-0000-0000-0000-0000-0000" } })).status, 404);
  const res = await fresh.call("/v1/plus/recover", { method: "POST", body: { recovery_code: recovery_code.replace(/-/g, "") } });
  assert.equal(res.status, 200);
  const body = await res.json();
  assert.notEqual(body.recovery_code, recovery_code);
  const ent = JSON.parse(body.entitlement);
  assert.equal(ent.account_id, account_id);
  assert.equal(ent.role, "owner");
  assert.equal(ent.state, "active");
  // הטוקן של הטלפון הישן בוטל, והקוד הישן לא עובד יותר
  assert.equal((await old.call("/v1/plus/entitlement")).status, 401);
  await old.login();
  assert.equal((await s.entitlement(old)).account_id, null);
  assert.equal((await old.call("/v1/plus/recover", { method: "POST", body: { recovery_code } })).status, 404);
});

test("DELETE /me: an owner alone removes everything; an owner with family hands over ownership", async () => {
  const s = await setup();
  const solo = await s.phone();
  await solo.call("/v1/plus/trial", { method: "POST" });
  assert.equal((await solo.call("/v1/plus/me", { method: "DELETE" })).status, 204);
  for (const table of ["devices", "accounts", "subscriptions", "plus_events"]) {
    assert.equal((await s.env.DB.prepare(`SELECT COUNT(*) AS n FROM ${table}`).first()).n, 0, table);
  }
  assert.equal((await solo.call("/v1/plus/entitlement")).status, 401);

  const owner = await s.phone({ ip: "10.0.0.2" });
  const [code] = await s.makeCodes({ plan: "family" });
  await owner.call("/v1/plus/redeem", { method: "POST", body: { code } });
  const { code: inv } = await (await owner.call("/v1/plus/family/invite", { method: "POST" })).json();
  const kid = await s.phone({ ip: "10.0.0.3" });
  await kid.call("/v1/plus/family/join", { method: "POST", body: { code: inv } });
  assert.equal((await owner.call("/v1/plus/me", { method: "DELETE" })).status, 204);
  const ent = await s.entitlement(kid);
  assert.equal(ent.role, "owner");
  assert.equal(ent.state, "active");
  assert.equal(ent.members, 1);
});

test("unknown paths are 404 and health needs no token", async () => {
  const s = await setup();
  assert.equal((await s.call("/v1/plus/health")).status, 200);
  const p = await s.phone();
  assert.equal((await p.call("/v1/plus/nope")).status, 404);
  assert.equal((await s.call("/v1/other")).status, 404);
});
