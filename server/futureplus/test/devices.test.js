// רישום מכשיר, הנפקת טוקן ואימות. הרצה: node --test (בלי npm install; Node 22.5+)

import { test } from "node:test";
import assert from "node:assert/strict";
import { setup, DAY } from "../scripts/fixtures.mjs";
import { signatureToRaw, tokenMessage } from "../src/devices.js";
import { b64 } from "../src/util.js";

/** r||s -> DER, כמו ש-Android Keystore מחזיר. */
function rawToDer(raw) {
  const int = (bytes) => {
    let b = [...bytes];
    while (b.length > 1 && b[0] === 0 && b[1] < 0x80) b.shift();
    if (b[0] >= 0x80) b = [0, ...b];
    return [0x02, b.length, ...b];
  };
  const body = [...int(raw.slice(0, 32)), ...int(raw.slice(32))];
  return new Uint8Array([0x30, body.length, ...body]);
}

test("register stores the public key, and a signed token opens device endpoints", async () => {
  const s = await setup();
  const p = await s.phone();
  const row = await s.env.DB.prepare("SELECT * FROM devices WHERE id = ?1").bind(p.id).first();
  assert.equal(row.pubkey, p.pubkey);
  assert.match(row.pubkey_hash, /^[0-9a-f]{64}$/);
  const res = await p.call("/v1/plus/entitlement");
  assert.equal(res.status, 200);
});

test("the same public key can't be registered twice", async () => {
  const s = await setup();
  const p = await s.phone();
  const again = await s.call("/v1/plus/register", { method: "POST", body: { pubkey: p.pubkey } });
  assert.equal(again.status, 409);
});

test("register refuses a key that isn't a P-256 public key", async () => {
  const s = await setup();
  for (const pubkey of [undefined, "", "A".repeat(120), 42]) {
    const res = await s.call("/v1/plus/register", { method: "POST", body: { pubkey } });
    assert.equal(res.status, 400);
  }
});

test("a token needs a signature by the device's own key", async () => {
  const s = await setup();
  const a = await s.phone();
  const b = await s.phone({ ip: "10.0.0.2" });
  const ts = s.clock.t + 61 * 1000;
  // החתימה של B על ההודעה של A
  const sig = await crypto.subtle.sign({ name: "ECDSA", hash: "SHA-256" }, b.pair.privateKey, new TextEncoder().encode(tokenMessage(a.id, ts)));
  const res = await s.call("/v1/plus/token", { method: "POST", body: { device_id: a.id, ts, sig: b64(sig) } });
  assert.equal(res.status, 401);
});

test("a DER signature from Android Keystore is accepted", async () => {
  const s = await setup();
  const p = await s.phone();
  const ts = s.clock.t + 61 * 1000;
  const raw = await p.sign(ts);
  const der = rawToDer(raw);
  assert.notEqual(der.length, 64);
  assert.deepEqual(signatureToRaw(der), raw);
  const res = await s.call("/v1/plus/token", { method: "POST", body: { device_id: p.id, ts, sig: b64(der) } });
  assert.equal(res.status, 200);
});

test("a replayed signature or a ts that didn't go up is refused", async () => {
  const s = await setup();
  const p = await s.phone();
  const ts = s.clock.t + 61 * 1000;
  const body = { device_id: p.id, ts, sig: b64(await p.sign(ts)) };
  assert.equal((await s.call("/v1/plus/token", { method: "POST", body })).status, 200);
  assert.equal((await s.call("/v1/plus/token", { method: "POST", body })).status, 401);
  const older = ts - 1;
  assert.equal((await s.call("/v1/plus/token", { method: "POST", body: { device_id: p.id, ts: older, sig: b64(await p.sign(older)) } })).status, 401);
});

test("a signature with a clock far from the server's is refused", async () => {
  const s = await setup();
  const p = await s.phone();
  const ts = s.clock.t + 11 * 60 * 1000;
  const res = await s.call("/v1/plus/token", { method: "POST", body: { device_id: p.id, ts, sig: b64(await p.sign(ts)) } });
  assert.equal(res.status, 401);
  assert.equal((await res.json()).error, "clock_skew");
});

test("missing, tampered and expired tokens are refused", async () => {
  const s = await setup();
  const p = await s.phone();
  assert.equal((await s.call("/v1/plus/entitlement")).status, 401);
  const [v, body, mac] = p.headers.authorization.slice(7).split(".");
  const other = JSON.parse(Buffer.from(body, "base64url").toString());
  other.d = "00000000-0000-0000-0000-000000000000";
  const forged = `${v}.${Buffer.from(JSON.stringify(other)).toString("base64url")}.${mac}`;
  assert.equal((await s.call("/v1/plus/entitlement", { headers: { authorization: `Bearer ${forged}` } })).status, 401);
  s.advance(DAY + 1);
  const res = await p.call("/v1/plus/entitlement");
  assert.equal(res.status, 401);
  assert.equal((await res.json()).error, "token_expired");
  await p.login();
  assert.equal((await p.call("/v1/plus/entitlement")).status, 200);
});

test("bumping token_gen revokes tokens that were already issued", async () => {
  const s = await setup();
  const p = await s.phone();
  await s.env.DB.prepare("UPDATE devices SET token_gen = token_gen + 1 WHERE id = ?1").bind(p.id).run();
  assert.equal((await p.call("/v1/plus/entitlement")).status, 401);
});

test("without TOKEN_SECRET no token is issued", async () => {
  const s = await setup({ TOKEN_SECRET: "" });
  const pair = await crypto.subtle.generateKey({ name: "ECDSA", namedCurve: "P-256" }, true, ["sign", "verify"]);
  const pubkey = b64(await crypto.subtle.exportKey("spki", pair.publicKey));
  const { device_id } = await (await s.call("/v1/plus/register", { method: "POST", body: { pubkey } })).json();
  const ts = s.clock.t;
  const sig = await crypto.subtle.sign({ name: "ECDSA", hash: "SHA-256" }, pair.privateKey, new TextEncoder().encode(tokenMessage(device_id, ts)));
  const res = await s.call("/v1/plus/token", { method: "POST", body: { device_id, ts, sig: b64(sig) } });
  assert.equal(res.status, 503);
});
