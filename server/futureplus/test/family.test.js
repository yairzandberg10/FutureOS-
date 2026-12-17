// תוכנית משפחתית: הזמנה, הצטרפות, תקרת 4 מכשירים, עזיבה והסרה. הרצה: node --test

import { test } from "node:test";
import assert from "node:assert/strict";
import { setup, DAY } from "../scripts/fixtures.mjs";

async function familyOwner(s, opts = {}) {
  const owner = await s.phone();
  const [code] = await s.makeCodes({ plan: "family", ...opts });
  assert.equal((await owner.call("/v1/plus/redeem", { method: "POST", body: { code } })).status, 200);
  return owner;
}

async function invite(owner) {
  const res = await owner.call("/v1/plus/family/invite", { method: "POST" });
  assert.equal(res.status, 201, await res.clone().text());
  return (await res.json()).code;
}

test("a member joins with the owner's invite and gets the same features", async () => {
  const s = await setup();
  const owner = await familyOwner(s);
  const kid = await s.phone({ ip: "10.0.0.2" });
  const code = await invite(owner);
  assert.match(code, /^\d{5}-\d{5}$/);
  const res = await kid.call("/v1/plus/family/join", { method: "POST", body: { code } });
  assert.equal(res.status, 200);
  const ent = JSON.parse((await res.json()).entitlement);
  assert.equal(ent.role, "member");
  assert.equal(ent.state, "active");
  assert.equal(ent.members, 2);
  assert.equal(ent.max_devices, 4);
  assert.deepEqual(ent.features, ["backup", "priority_updates"]);
  const list = await (await kid.call("/v1/plus/family")).json();
  assert.deepEqual(list.members.map((m) => m.role), ["owner", "member"]);
  assert.equal(list.members.find((m) => m.me).device_id, kid.id);
});

test("a family is capped at 4 devices including the owner", async () => {
  const s = await setup();
  const owner = await familyOwner(s);
  for (let i = 0; i < 3; i++) {
    const m = await s.phone({ ip: `10.0.1.${i}` });
    assert.equal((await m.call("/v1/plus/family/join", { method: "POST", body: { code: await invite(owner) } })).status, 200);
  }
  const res = await owner.call("/v1/plus/family/invite", { method: "POST" });
  assert.equal(res.status, 409);
  assert.equal((await res.json()).error, "family_full");
});

test("the cap holds even when invites were issued before the family filled up", async () => {
  const s = await setup({ FAMILY_MAX_DEVICES: "2" });
  const owner = await familyOwner(s);
  const code = await invite(owner);
  const a = await s.phone({ ip: "10.0.0.2" });
  const b = await s.phone({ ip: "10.0.0.3" });
  // a ו-b מנסים עם אותה הזמנה; רק אחד נכנס
  const statuses = await Promise.all([a, b].map((p) => p.call("/v1/plus/family/join", { method: "POST", body: { code } }).then((r) => r.status)));
  assert.equal(statuses.filter((x) => x === 200).length, 1);
  const n = await s.env.DB.prepare("SELECT COUNT(*) AS n FROM devices WHERE account_id IS NOT NULL").first();
  assert.equal(n.n, 2);
});

test("an invite is single-use and expires after 48 hours; a new invite replaces the old one", async () => {
  const s = await setup();
  const owner = await familyOwner(s);
  const code = await invite(owner);
  const a = await s.phone({ ip: "10.0.0.2" });
  const b = await s.phone({ ip: "10.0.0.3" });
  assert.equal((await a.call("/v1/plus/family/join", { method: "POST", body: { code } })).status, 200);
  assert.equal((await b.call("/v1/plus/family/join", { method: "POST", body: { code } })).status, 404);

  const old = await invite(owner);
  const fresh = await invite(owner);
  assert.equal((await b.call("/v1/plus/family/join", { method: "POST", body: { code: old } })).status, 404);
  s.advance(48 * 60 * 60 * 1000);
  await b.login();
  await owner.login();
  assert.equal((await b.call("/v1/plus/family/join", { method: "POST", body: { code: fresh } })).status, 404);
});

test("an individual plan, a trial, or an expired family can't invite", async () => {
  const s = await setup();
  const solo = await s.phone();
  const [code] = await s.makeCodes({ plan: "individual" });
  await solo.call("/v1/plus/redeem", { method: "POST", body: { code } });
  assert.equal((await solo.call("/v1/plus/family/invite", { method: "POST" })).status, 409);

  const tr = await s.phone({ ip: "10.0.0.2" });
  await tr.call("/v1/plus/trial", { method: "POST" });
  assert.equal((await tr.call("/v1/plus/family/invite", { method: "POST" })).status, 409);

  const owner = await familyOwner(s, { days: 10 });
  s.advance(18 * DAY);
  await owner.login();
  const res = await owner.call("/v1/plus/family/invite", { method: "POST" });
  assert.equal(res.status, 409);
  assert.equal((await res.json()).error, "not_entitled");
});

test("members lose access when the family subscription expires", async () => {
  const s = await setup();
  const owner = await familyOwner(s, { days: 10 });
  const kid = await s.phone({ ip: "10.0.0.2" });
  await kid.call("/v1/plus/family/join", { method: "POST", body: { code: await invite(owner) } });
  s.advance(17 * DAY + 1);
  await kid.login();
  const ent = await s.entitlement(kid);
  assert.equal(ent.state, "expired");
  assert.deepEqual(ent.features, []);
});

test("a device with its own active subscription can't join another family; an idle one can", async () => {
  const s = await setup();
  const owner = await familyOwner(s);
  const busy = await s.phone({ ip: "10.0.0.2" });
  await busy.call("/v1/plus/trial", { method: "POST" });
  const res = await busy.call("/v1/plus/family/join", { method: "POST", body: { code: await invite(owner) } });
  assert.equal(res.status, 409);
  assert.equal((await res.json()).error, "already_in_account");

  s.advance(31 * DAY); // הניסיון של busy פג
  await busy.login();
  await owner.login();
  assert.equal((await busy.call("/v1/plus/family/join", { method: "POST", body: { code: await invite(owner) } })).status, 200);
  assert.equal((await s.env.DB.prepare("SELECT COUNT(*) AS n FROM accounts").first()).n, 1);
});

test("the owner removes a member; a member leaves; the owner can't leave", async () => {
  const s = await setup();
  const owner = await familyOwner(s);
  const a = await s.phone({ ip: "10.0.0.2" });
  const b = await s.phone({ ip: "10.0.0.3" });
  await a.call("/v1/plus/family/join", { method: "POST", body: { code: await invite(owner) } });
  await b.call("/v1/plus/family/join", { method: "POST", body: { code: await invite(owner) } });

  assert.equal((await a.call(`/v1/plus/family/members/${b.id}`, { method: "DELETE" })).status, 403);
  assert.equal((await owner.call(`/v1/plus/family/members/${b.id}`, { method: "DELETE" })).status, 204);
  assert.equal((await s.entitlement(b)).state, "none");
  assert.equal((await owner.call(`/v1/plus/family/members/${b.id}`, { method: "DELETE" })).status, 404);
  assert.equal((await owner.call(`/v1/plus/family/members/${owner.id}`, { method: "DELETE" })).status, 409);

  assert.equal((await a.call("/v1/plus/family/leave", { method: "POST" })).status, 204);
  assert.equal((await s.entitlement(a)).account_id, null);
  assert.equal((await owner.call("/v1/plus/family/leave", { method: "POST" })).status, 409);
  assert.equal((await s.entitlement(owner)).members, 1);
});

test("joining is rate limited", async () => {
  const s = await setup();
  const p = await s.phone();
  const statuses = [];
  for (let i = 0; i < 6; i++) statuses.push((await p.call("/v1/plus/family/join", { method: "POST", body: { code: `00000-0000${i}` } })).status);
  assert.deepEqual(statuses, [404, 404, 404, 404, 404, 429]);
});
