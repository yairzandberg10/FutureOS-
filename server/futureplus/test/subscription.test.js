// מכונת המצבים של המנוי: כל מעבר, ותקופת ה-grace. הרצה: node --test

import { test } from "node:test";
import assert from "node:assert/strict";
import { effectiveState, accessUntil, startTrial, grant, cancel, resume, revoke, policy } from "../src/subscription.js";
import { setup, DAY } from "../scripts/fixtures.mjs";

const pol = policy({ TRIAL_DAYS: "30", GRACE_DAYS: "7", FAMILY_MAX_DEVICES: "4" });
const T = Date.UTC(2027, 0, 1);

test("policy defaults and overrides", () => {
  assert.deepEqual(policy({}), { trialDays: 30, graceDays: 7, maxDevices: { individual: 1, family: 4 } });
  assert.equal(policy({ TRIAL_DAYS: "0" }).trialDays, 0);
  assert.equal(policy({ FAMILY_MAX_DEVICES: "5" }).maxDevices.family, 5);
});

test("none -> trial -> expired, with no grace after a trial", () => {
  assert.equal(effectiveState(null, T, pol), "none");
  const sub = startTrial(null, T, pol);
  assert.equal(effectiveState(sub, T, pol), "trial");
  assert.equal(effectiveState(sub, T + 30 * DAY - 1, pol), "trial");
  assert.equal(effectiveState(sub, T + 30 * DAY, pol), "expired");
  assert.equal(accessUntil(sub, T, pol), T + 30 * DAY);
});

test("a trial can start only once, and not when TRIAL_DAYS is 0", () => {
  const sub = startTrial(null, T, pol);
  assert.throws(() => startTrial(sub, T, pol), { code: "trial_not_available" });
  assert.throws(() => startTrial(null, T, { ...pol, trialDays: 0 }), { code: "trial_not_available" });
});

test("active -> grace -> expired as time passes", () => {
  const sub = grant(null, T, pol, { days: 30, plan: "individual" });
  assert.equal(effectiveState(sub, T + 29 * DAY, pol), "active");
  assert.equal(effectiveState(sub, T + 30 * DAY, pol), "grace");
  assert.equal(effectiveState(sub, T + 37 * DAY - 1, pol), "grace");
  assert.equal(effectiveState(sub, T + 37 * DAY, pol), "expired");
  assert.equal(accessUntil(sub, T, pol), T + 37 * DAY);
  assert.equal(accessUntil(sub, T + 40 * DAY, pol), 0);
});

test("grant during a trial keeps the trial days; early renewal keeps the remaining days", () => {
  const tr = startTrial(null, T, pol);
  const paid = grant(tr, T + 10 * DAY, pol, { days: 365, plan: "individual" });
  assert.equal(paid.kind, "paid");
  assert.equal(paid.period_end, T + 30 * DAY + 365 * DAY);
  const renewed = grant(paid, T + 100 * DAY, pol, { days: 30, plan: "individual" });
  assert.equal(renewed.period_end, paid.period_end + 30 * DAY);
});

test("grant in grace continues from period_end (grace days are not free); after expiry it starts now", () => {
  const sub = grant(null, T, pol, { days: 30, plan: "individual" });
  const inGrace = grant(sub, T + 33 * DAY, pol, { days: 30, plan: "individual" });
  assert.equal(inGrace.period_end, T + 60 * DAY);
  assert.equal(effectiveState(inGrace, T + 33 * DAY, pol), "active");
  const late = grant(sub, T + 50 * DAY, pol, { days: 30, plan: "family" });
  assert.equal(late.period_end, T + 80 * DAY);
  assert.equal(late.plan, "family");
});

test("cancel keeps access until period_end, with no grace afterwards; resume undoes it", () => {
  const sub = grant(null, T, pol, { days: 30, plan: "individual" });
  const c = cancel(sub, T + 5 * DAY, pol);
  assert.equal(effectiveState(c, T + 5 * DAY, pol), "cancelled");
  assert.equal(effectiveState(c, T + 30 * DAY, pol), "expired");
  assert.equal(accessUntil(c, T + 5 * DAY, pol), T + 30 * DAY);
  const r = resume(c, T + 6 * DAY, pol);
  assert.equal(effectiveState(r, T + 31 * DAY, pol), "grace");
  assert.throws(() => resume(c, T + 31 * DAY, pol), { code: "not_resumable" });
});

test("cancel from a trial, from grace, and from states that can't be cancelled", () => {
  const tr = cancel(startTrial(null, T, pol), T + DAY, pol);
  assert.equal(effectiveState(tr, T + DAY, pol), "cancelled");
  assert.equal(effectiveState(resume(tr, T + 2 * DAY, pol), T + 2 * DAY, pol), "trial");
  const sub = grant(null, T, pol, { days: 30, plan: "individual" });
  assert.equal(effectiveState(cancel(sub, T + 32 * DAY, pol), T + 32 * DAY, pol), "expired");
  assert.throws(() => cancel(null, T, pol), { code: "not_cancellable" });
  assert.throws(() => cancel(sub, T + 60 * DAY, pol), { code: "not_cancellable" });
  assert.throws(() => cancel(tr, T + 2 * DAY, pol), { code: "not_cancellable" });
});

test("revoke expires immediately from any state", () => {
  for (const sub of [startTrial(null, T, pol), grant(null, T, pol, { days: 30, plan: "family" })]) {
    const r = revoke(sub, T + DAY);
    assert.equal(effectiveState(r, T + DAY, pol), "expired");
    assert.equal(accessUntil(r, T + DAY, pol), 0);
  }
  assert.throws(() => revoke(null, T), { code: "no_subscription" });
});

test("grant validates days and plan", () => {
  assert.throws(() => grant(null, T, pol, { days: 0, plan: "individual" }), { code: "bad_days" });
  assert.throws(() => grant(null, T, pol, { days: 1.5, plan: "individual" }), { code: "bad_days" });
  assert.throws(() => grant(null, T, pol, { days: 30, plan: "gold" }), { code: "bad_plan" });
});

// ---------- אותם מעברים דרך ה-API ----------

test("API: trial, cancel, resume and expiry are reflected in the entitlement", async () => {
  const s = await setup();
  const p = await s.phone();
  let ent = await s.entitlement(p);
  assert.equal(ent.state, "none");
  assert.equal(ent.trial_available, true);

  const tr = await p.call("/v1/plus/trial", { method: "POST" });
  assert.equal(tr.status, 201);
  const body = await tr.json();
  assert.match(body.recovery_code, /^\d{4}(-\d{4}){5}$/);
  assert.equal(JSON.parse(body.entitlement).state, "trial");

  assert.equal((await p.call("/v1/plus/cancel", { method: "POST" })).status, 200);
  assert.equal((await s.entitlement(p)).state, "cancelled");
  assert.equal((await p.call("/v1/plus/resume", { method: "POST" })).status, 200);
  assert.equal((await s.entitlement(p)).state, "trial");

  s.advance(30 * DAY);
  await p.login();
  ent = await s.entitlement(p);
  assert.equal(ent.state, "expired");
  assert.deepEqual(ent.features, []);
  assert.equal(ent.trial_available, false);
  assert.equal((await p.call("/v1/plus/trial", { method: "POST" })).status, 409);
});

test("API: a paid account goes to grace, still has features, then expires", async () => {
  const s = await setup();
  const p = await s.phone();
  const [code] = await s.makeCodes({ days: 30 });
  assert.equal((await p.call("/v1/plus/redeem", { method: "POST", body: { code } })).status, 200);
  s.advance(31 * DAY);
  await p.login();
  let ent = await s.entitlement(p);
  assert.equal(ent.state, "grace");
  assert.equal(ent.renew_needed, true);
  assert.deepEqual(ent.features, ["backup", "priority_updates"]);
  s.advance(7 * DAY);
  await p.login();
  ent = await s.entitlement(p);
  assert.equal(ent.state, "expired");
  assert.deepEqual(ent.features, []);
});

test("API: only the owner can cancel", async () => {
  const s = await setup();
  const p = await s.phone();
  assert.equal((await p.call("/v1/plus/cancel", { method: "POST" })).status, 404);
});

test("API: admin revoke and grant", async () => {
  const s = await setup();
  const p = await s.phone();
  await p.call("/v1/plus/trial", { method: "POST" });
  const { account_id } = await s.entitlement(p);
  assert.equal((await s.admin(`/admin/accounts/${account_id}/revoke`, { method: "POST" })).status, 200);
  assert.equal((await s.entitlement(p)).state, "expired");
  const g = await s.admin(`/admin/accounts/${account_id}/grant`, { method: "POST", body: { days: 10 } });
  assert.equal(g.status, 200);
  assert.equal((await s.entitlement(p)).state, "active");
  const info = await (await s.admin(`/admin/accounts/${account_id}`)).json();
  assert.deepEqual(info.events.map((e) => e.event).sort(), ["expired_by_admin", "granted_by_admin", "trial_started"]);
  const stats = await (await s.admin("/admin/stats")).json();
  assert.equal(stats.states.active, 1);
});
