// עזרים לבדיקות: env עם מפתחות אמיתיים, שעון שאפשר להזיז, וטלפון מדומה עם מפתח ECDSA משלו.

import assert from "node:assert/strict";
import worker from "../src/index.js";
import { makeEnv } from "./local-env.mjs";
import { tokenMessage } from "../src/devices.js";
import { b64 } from "../src/util.js";

export const BASE = "http://test.local";
export const T0 = Date.UTC(2027, 0, 1, 9, 0, 0);
export const DAY = 24 * 60 * 60 * 1000;

let signingPair;
async function entitlementKeys() {
  if (!signingPair) {
    const pair = await crypto.subtle.generateKey({ name: "ECDSA", namedCurve: "P-256" }, true, ["sign", "verify"]);
    signingPair = {
      privateB64: b64(await crypto.subtle.exportKey("pkcs8", pair.privateKey)),
      publicB64: b64(await crypto.subtle.exportKey("spki", pair.publicKey)),
    };
  }
  return signingPair;
}

/** env חדש עם D1 ריק, שעון ב-T0, ומפתחות. מחזיר גם פונקציות לשליטה בזמן. */
export async function setup(overrides = {}) {
  const keys = await entitlementKeys();
  const clock = { t: T0 };
  const env = makeEnv({
    CLOCK: () => clock.t,
    TOKEN_SECRET: "test-secret-".padEnd(48, "x"),
    ENTITLEMENT_SIGNING_KEY: keys.privateB64,
    LOCAL_ADMIN_TOKEN: "admin-test-token",
    ...overrides,
  });
  const call = (path, { method = "GET", body, headers = {} } = {}) =>
    worker.fetch(
      new Request(BASE + path, {
        method,
        headers: { "content-type": "application/json", ...headers },
        body: body === undefined ? undefined : typeof body === "string" ? body : JSON.stringify(body),
      }),
      env,
    );
  const advance = (ms) => {
    clock.t += ms;
  };
  const admin = (path, opts = {}) => call(path, { ...opts, headers: { "x-admin-token": "admin-test-token", ...(opts.headers || {}) } });

  /** טלפון: מפתח משלו, רישום, טוקן. */
  async function phone({ ip = "10.0.0.1", model = "Qin F22 Pro", linked_device_id } = {}) {
    const pair = await crypto.subtle.generateKey({ name: "ECDSA", namedCurve: "P-256" }, true, ["sign", "verify"]);
    const pubkey = b64(await crypto.subtle.exportKey("spki", pair.publicKey));
    const reg = await call("/v1/plus/register", { method: "POST", body: { pubkey, model, linked_device_id }, headers: { "cf-connecting-ip": ip } });
    assert.equal(reg.status, 201, await reg.clone().text());
    const { device_id } = await reg.json();
    let lastTs = 0;
    const p = {
      id: device_id,
      pubkey,
      pair,
      ip,
      headers: {},
      async sign(ts) {
        const sig = await crypto.subtle.sign({ name: "ECDSA", hash: "SHA-256" }, pair.privateKey, new TextEncoder().encode(tokenMessage(device_id, ts)));
        return new Uint8Array(sig);
      },
      async login() {
        const ts = Math.max(clock.t, lastTs + 60 * 1000);
        lastTs = ts;
        const res = await call("/v1/plus/token", { method: "POST", body: { device_id, ts, sig: b64(await p.sign(ts)) } });
        assert.equal(res.status, 200, await res.clone().text());
        const { token } = await res.json();
        p.headers = { authorization: `Bearer ${token}`, "cf-connecting-ip": ip };
        return token;
      },
      call(path, opts = {}) {
        return call(path, { ...opts, headers: { ...p.headers, ...(opts.headers || {}) } });
      },
    };
    await p.login();
    return p;
  }

  async function makeCodes({ count = 1, plan = "individual", days = 365, valid_days = 90, batch = "test" } = {}) {
    const res = await admin("/admin/codes", { method: "POST", body: { count, plan, days, valid_days, batch } });
    assert.equal(res.status, 201, await res.clone().text());
    return (await res.json()).codes;
  }

  async function entitlement(p) {
    const res = await p.call("/v1/plus/entitlement");
    assert.equal(res.status, 200, await res.clone().text());
    const body = await res.json();
    return JSON.parse(body.entitlement);
  }

  return { env, call, admin, advance, clock, phone, makeCodes, entitlement, keys };
}
