// קודי הפעלה: יצירה, מימוש, חד-פעמיות, תפוגה, הקלדה רשלנית, מרוץ, ניחושים. הרצה: node --test

import { test } from "node:test";
import assert from "node:assert/strict";
import { setup, DAY } from "../scripts/fixtures.mjs";

test("admin creates codes; only hashes are stored", async () => {
  const s = await setup();
  const codes = await s.makeCodes({ count: 3, plan: "family", days: 365, batch: "launch" });
  assert.equal(codes.length, 3);
  for (const c of codes) assert.match(c, /^\d{4}(-\d{4}){4}$/);
  const { results } = await s.env.DB.prepare("SELECT code_hash FROM activation_codes").all();
  const plain = codes.map((c) => c.replace(/-/g, ""));
  for (const r of results) assert.ok(!plain.includes(r.code_hash));
  const batches = await (await s.admin("/admin/codes")).json();
  assert.deepEqual(batches.batches.map((b) => [b.batch, b.created, b.redeemed]), [["launch", 3, 0]]);
});

test("admin endpoints need the admin token (or Cloudflare Access)", async () => {
  const s = await setup();
  const res = await s.call("/admin/codes", { method: "POST", body: { count: 1, plan: "individual", days: 30 } });
  assert.equal(res.status, 503); // Access לא מוגדר, ובלי הטוקן המקומי
  const wrong = await s.call("/admin/codes", { headers: { "x-admin-token": "nope" } });
  assert.equal(wrong.status, 503);
  const prod = await setup({ ENVIRONMENT: "production" });
  assert.equal((await prod.admin("/admin/codes")).status, 503); // הטוקן המקומי לא עובד בפרודקשן
});

test("admin validates code parameters", async () => {
  const s = await setup();
  for (const body of [
    { count: 0, plan: "individual", days: 30 },
    { count: 501, plan: "individual", days: 30 },
    { count: 1, plan: "gold", days: 30 },
    { count: 1, plan: "individual", days: 0 },
    { count: 1, plan: "individual", days: 30, batch: "a b/c" },
  ]) {
    assert.equal((await s.admin("/admin/codes", { method: "POST", body })).status, 400, JSON.stringify(body));
  }
});

test("redeeming a code creates an account, activates it, and returns a recovery code once", async () => {
  const s = await setup();
  const p = await s.phone();
  const [code] = await s.makeCodes({ days: 365 });
  const res = await p.call("/v1/plus/redeem", { method: "POST", body: { code } });
  assert.equal(res.status, 200);
  const body = await res.json();
  assert.ok(body.recovery_code);
  const ent = JSON.parse(body.entitlement);
  assert.equal(ent.state, "active");
  assert.equal(ent.role, "owner");
  assert.equal(ent.period_end, s.clock.t + 365 * DAY);
  // קוד שני לאותו חשבון: בלי קוד שחזור חדש, והימים מצטברים
  const [second] = await s.makeCodes({ days: 30 });
  const again = await (await p.call("/v1/plus/redeem", { method: "POST", body: { code: second } })).json();
  assert.equal(again.recovery_code, undefined);
  assert.equal(JSON.parse(again.entitlement).period_end, s.clock.t + 395 * DAY);
});

test("a code works once, on one device only", async () => {
  const s = await setup();
  const a = await s.phone();
  const b = await s.phone({ ip: "10.0.0.2" });
  const [code] = await s.makeCodes();
  assert.equal((await a.call("/v1/plus/redeem", { method: "POST", body: { code } })).status, 200);
  const res = await b.call("/v1/plus/redeem", { method: "POST", body: { code } });
  assert.equal(res.status, 410);
  assert.equal((await res.json()).error, "code_used");
  assert.equal((await s.entitlement(b)).state, "none");
  assert.equal((await s.entitlement(b)).account_id, null);
});

test("two devices redeeming the same code at the same moment: exactly one wins", async () => {
  const s = await setup();
  const phones = [await s.phone(), await s.phone({ ip: "10.0.0.2" }), await s.phone({ ip: "10.0.0.3" })];
  const [code] = await s.makeCodes();
  const statuses = await Promise.all(phones.map((p) => p.call("/v1/plus/redeem", { method: "POST", body: { code } }).then((r) => r.status)));
  assert.deepEqual(statuses.sort(), [200, 410, 410]);
  const accounts = await s.env.DB.prepare("SELECT COUNT(*) AS n FROM accounts").first();
  assert.equal(accounts.n, 1);
  const subs = await s.env.DB.prepare("SELECT COUNT(*) AS n FROM subscriptions").first();
  assert.equal(subs.n, 1);
});

test("an expired code can't be redeemed", async () => {
  const s = await setup();
  const p = await s.phone();
  const [code] = await s.makeCodes({ valid_days: 10 });
  s.advance(10 * DAY);
  await p.login();
  const res = await p.call("/v1/plus/redeem", { method: "POST", body: { code } });
  assert.equal(res.status, 410);
  assert.equal((await res.json()).error, "code_expired");
});

test("typing is forgiving: spaces or no separators at all", async () => {
  const s = await setup();
  const p = await s.phone();
  const [code] = await s.makeCodes();
  const sloppy = ` ${code.replace(/-/g, " ")} `;
  assert.equal((await p.call("/v1/plus/redeem", { method: "POST", body: { code: sloppy } })).status, 200);
});

test("unknown and malformed codes", async () => {
  const s = await setup();
  const p = await s.phone();
  assert.equal((await p.call("/v1/plus/redeem", { method: "POST", body: { code: "0000-0000-0000-0000-0000" } })).status, 404);
  assert.equal((await p.call("/v1/plus/redeem", { method: "POST", body: { code: "1234" } })).status, 400);
  assert.equal((await p.call("/v1/plus/redeem", { method: "POST", body: { code: "ABCD-0000-0000-0000-0000" } })).status, 400);
});

test("guessing codes is rate limited per device", async () => {
  const s = await setup();
  const p = await s.phone();
  const statuses = [];
  for (let i = 0; i < 6; i++) {
    const res = await p.call("/v1/plus/redeem", { method: "POST", body: { code: `0000-0000-0000-0000-000${i}` } });
    statuses.push(res.status);
  }
  assert.deepEqual(statuses, [404, 404, 404, 404, 404, 429]);
  // גם קוד אמיתי חסום עד סוף החלון
  const [code] = await s.makeCodes();
  assert.equal((await p.call("/v1/plus/redeem", { method: "POST", body: { code } })).status, 429);
  s.advance(60 * 60 * 1000);
  assert.equal((await p.call("/v1/plus/redeem", { method: "POST", body: { code } })).status, 200);
});

test("guessing is also limited per network, across many fake devices", async () => {
  const s = await setup({ REDEEM_PER_NET_DAY: "4" });
  const statuses = [];
  for (let i = 0; i < 5; i++) {
    const p = await s.phone({ ip: "203.0.113.9" });
    statuses.push((await p.call("/v1/plus/redeem", { method: "POST", body: { code: "0000-0000-0000-0000-0000" } })).status);
  }
  assert.deepEqual(statuses, [404, 404, 404, 404, 429]);
});

test("a family member can't redeem; an individual code can't shrink a family with members", async () => {
  const s = await setup();
  const owner = await s.phone();
  const member = await s.phone({ ip: "10.0.0.2" });
  const [fam] = await s.makeCodes({ plan: "family" });
  await owner.call("/v1/plus/redeem", { method: "POST", body: { code: fam } });
  const { code: invite } = await (await owner.call("/v1/plus/family/invite", { method: "POST" })).json();
  assert.equal((await member.call("/v1/plus/family/join", { method: "POST", body: { code: invite } })).status, 200);
  const [ind] = await s.makeCodes({ plan: "individual" });
  assert.equal((await member.call("/v1/plus/redeem", { method: "POST", body: { code: ind } })).status, 403);
  const res = await owner.call("/v1/plus/redeem", { method: "POST", body: { code: ind } });
  assert.equal(res.status, 409);
  assert.equal((await res.json()).error, "family_has_members");
  // הקוד לא נוצל בגלל הסירוב
  const row = await s.env.DB.prepare("SELECT COUNT(redeemed_at) AS n FROM activation_codes WHERE plan = 'individual'").first();
  assert.equal(row.n, 0);
});

test("checkout says payments are not configured; the webhook path doesn't exist", async () => {
  const s = await setup();
  const p = await s.phone();
  const res = await p.call("/v1/plus/checkout", { method: "POST", body: { plan: "individual" } });
  assert.equal(res.status, 501);
  assert.equal((await res.json()).error, "payments_not_configured");
  assert.equal((await s.call("/webhooks/payments", { method: "POST", body: {} })).status, 404);
});

test("a payment provider event (future) is applied once, even if delivered twice", async () => {
  const { PROVIDERS, applyPaymentEvent } = await import("../src/payments.js");
  const s = await setup({ PAYMENT_PROVIDER: "fake" });
  const p = await s.phone();
  await p.call("/v1/plus/trial", { method: "POST" });
  const { account_id } = await s.entitlement(p);
  PROVIDERS.fake = {
    name: "fake",
    async parseWebhook(request) {
      return request.json();
    },
  };
  try {
    const ev = { event_id: "evt_1", account_id, type: "paid", plan: "individual", days: 30 };
    assert.equal((await s.call("/webhooks/payments", { method: "POST", body: ev })).status, 200);
    const dup = await applyPaymentEvent(s.env, "fake", ev);
    assert.equal(dup.duplicate, true);
    const ent = await s.entitlement(p);
    assert.equal(ent.state, "active");
    assert.equal(ent.period_end, s.clock.t + 60 * DAY); // 30 ימי ניסיון + 30 בתשלום, פעם אחת בלבד
  } finally {
    delete PROVIDERS.fake;
  }
});
