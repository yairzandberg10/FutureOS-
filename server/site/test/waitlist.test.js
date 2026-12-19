import { test } from "node:test";
import assert from "node:assert/strict";
import worker, { normPhone } from "../src/index.js";
import { makeEnv } from "../scripts/local-env.mjs";

const PW = "correct-horse-battery-1";
const base = "https://site.example";
const post = (env, body, { ip = "1.1.1.1", origin = base, type = "application/json" } = {}) =>
  worker.fetch(new Request(base + "/api/waitlist", { method: "POST", headers: { "content-type": type, "cf-connecting-ip": ip, ...(origin ? { origin } : {}) }, body: typeof body === "string" ? body : JSON.stringify(body) }), env);
const login = (env, pw, ip = "9.9.9.9", origin = base) =>
  worker.fetch(new Request(base + "/api/admin/login", { method: "POST", headers: { "content-type": "application/json", "cf-connecting-ip": ip, ...(origin ? { origin } : {}) }, body: JSON.stringify({ password: pw }) }), env);
const cookieFrom = (r) => (r.headers.get("set-cookie") || "").split(";")[0];
// נכנס עם הסיסמה ומביא את הרשימה עם עוגיית הסשן. pw ריק = בלי עוגייה בכלל.
async function adminGet(env, pw, ip = "9.9.9.9") {
  let cookie = "";
  if (pw) {
    const l = await login(env, pw, ip);
    if (l.status !== 200) return l;
    cookie = cookieFrom(l);
  }
  return worker.fetch(new Request(base + "/api/admin/waitlist", { headers: { "cf-connecting-ip": ip, ...(cookie ? { cookie } : {}) } }), env);
}
const good = { name: "דנה כהן", phone: "050-123-4567", email: "dana@example.com", city: "מעלה לבונה", for_whom: "בשבילי", qty: "2", consent: true };

test("phone numbers are normalised", () => {
  assert.equal(normPhone("050-123-4567"), "0501234567");
  assert.equal(normPhone("+972 50 123 4567"), "0501234567");
  assert.equal(normPhone("02-1234567"), null);
  assert.equal(normPhone("abc"), null);
});

test("a signup is saved and the owner sees it, with every field", async () => {
  const env = makeEnv({ ADMIN_PASSWORD: PW });
  const r = await post(env, good);
  assert.equal(r.status, 201);
  const a = await adminGet(env, PW);
  assert.equal(a.status, 200);
  const j = await a.json();
  assert.equal(j.count, 1);
  assert.equal(j.phones, 2);
  const row = j.rows[0];
  assert.deepEqual([row.name, row.phone, row.email, row.city, row.for_whom, row.qty], ["דנה כהן", "0501234567", "dana@example.com", "מעלה לבונה", "בשבילי", 2]);
  assert.ok(row.consent_at && row.consent_version);
  assert.equal(a.headers.get("cache-control"), "no-store");
});

test("the same phone twice updates the entry instead of adding one", async () => {
  const env = makeEnv({ ADMIN_PASSWORD: PW });
  await post(env, good);
  const r = await post(env, { ...good, phone: "+972501234567", city: "ירושלים" }, { ip: "2.2.2.2" });
  assert.deepEqual(await r.json(), { ok: true, already: true });
  const j = await (await adminGet(env, PW)).json();
  assert.equal(j.count, 1);
  assert.equal(j.rows[0].city, "ירושלים");
});

test("missing consent, name or phone is refused and nothing is saved", async () => {
  const env = makeEnv({ ADMIN_PASSWORD: PW });
  for (const bad of [{ ...good, consent: false }, { ...good, consent: "true" }, { ...good, name: "" }, { ...good, phone: "123" }, { ...good, email: "x@" }]) {
    assert.equal((await post(env, bad)).status, 400);
  }
  assert.equal((await (await adminGet(env, PW)).json()).count, 0);
});

test("bots that fill the hidden field get ok but are not saved", async () => {
  const env = makeEnv({ ADMIN_PASSWORD: PW });
  const r = await post(env, { ...good, website: "spam.example" });
  assert.equal(r.status, 200);
  assert.equal((await (await adminGet(env, PW)).json()).count, 0);
});

test("other sites cannot post, and non-JSON is refused", async () => {
  const env = makeEnv({ ADMIN_PASSWORD: PW });
  assert.equal((await post(env, good, { origin: "https://evil.example" })).status, 403);
  assert.equal((await post(env, good, { origin: "null" })).status, 403);
  assert.equal((await post(env, "name=x", { type: "application/x-www-form-urlencoded" })).status, 415);
  assert.equal((await post(env, "{bad")).status, 400);
});

test("more than 5 signups an hour from one network are refused", async () => {
  const env = makeEnv({ ADMIN_PASSWORD: PW });
  for (let i = 0; i < 5; i++) assert.equal((await post(env, { ...good, phone: "05012345" + (10 + i) }, { ip: "3.3.3.3" })).status, 201);
  assert.equal((await post(env, { ...good, phone: "0501234599" }, { ip: "3.3.3.3" })).status, 429);
  assert.equal((await post(env, { ...good, phone: "0501234599" }, { ip: "4.4.4.4" })).status, 201);
});

test("the list is hidden from anyone without the password", async () => {
  const env = makeEnv({ ADMIN_PASSWORD: PW });
  await post(env, good);
  for (const r of [await adminGet(env, ""), await adminGet(env, "wrong-password-123"), await adminGet(env, PW + "x")]) {
    assert.equal(r.status, 401);
    const t = await r.text();
    assert.ok(!t.includes("0501234567") && !t.includes("דנה"));
  }
});

test("guessing the password is blocked after 10 tries an hour", async () => {
  const env = makeEnv({ ADMIN_PASSWORD: PW });
  for (let i = 0; i < 10; i++) assert.equal((await adminGet(env, "guess" + i, "5.5.5.5")).status, 401);
  assert.equal((await adminGet(env, PW, "5.5.5.5")).status, 429);
  assert.equal((await adminGet(env, PW, "6.6.6.6")).status, 200);
});

test("with no password set on the server, the list stays locked", async () => {
  const env = makeEnv({});
  await post(env, good);
  const r = await adminGet(env, "");
  assert.equal(r.status, 503);
  assert.ok(!(await r.text()).includes("0501234567"));
});

test("the owner can delete an entry", async () => {
  const env = makeEnv({ ADMIN_PASSWORD: PW });
  await post(env, good);
  const id = (await (await adminGet(env, PW)).json()).rows[0].id;
  const cookie = cookieFrom(await login(env, PW));
  const del = (c, origin = base) => worker.fetch(new Request(`${base}/api/admin/waitlist/${id}`, { method: "DELETE", headers: { ...(c ? { cookie: c } : {}), origin } }), env);
  assert.equal((await del("")).status, 401);
  assert.equal((await del("fo_admin=" + "x".repeat(43))).status, 401);
  assert.equal((await del(cookie, "https://evil.example")).status, 403);
  assert.equal((await (await del(cookie)).json()).deleted, 1);
  assert.equal((await (await adminGet(env, PW)).json()).count, 0);
});

test("the site, privacy page and admin app are served", async () => {
  const env = makeEnv({ ADMIN_PASSWORD: PW });
  for (const p of ["/", "/privacy.html", "/admin/", "/admin/manifest.webmanifest", "/admin/icon-192.png", "/admin/sw.js"]) {
    assert.equal((await worker.fetch(new Request(base + p), env)).status, 200, p);
  }
  assert.equal((await worker.fetch(new Request(base + "/api/waitlist"), env)).status, 405);
  const admin = await (await worker.fetch(new Request(base + "/admin/"), env)).text();
  assert.ok(!admin.includes("0501234567"));
});

test("the session cookie is HttpOnly, Secure, SameSite=Strict, and logout ends it", async () => {
  const env = makeEnv({ ADMIN_PASSWORD: PW });
  const l = await login(env, PW);
  const sc = l.headers.get("set-cookie");
  for (const part of ["HttpOnly", "Secure", "SameSite=Strict", "Path=/api/admin"]) assert.ok(sc.includes(part), part);
  const cookie = cookieFrom(l);
  const out = await worker.fetch(new Request(base + "/api/admin/logout", { method: "POST", headers: { cookie, origin: base } }), env);
  assert.equal(out.status, 200);
  const after = await worker.fetch(new Request(base + "/api/admin/waitlist", { headers: { cookie } }), env);
  assert.equal(after.status, 401);
});

test("changing the server password ends all old sessions", async () => {
  const env = makeEnv({ ADMIN_PASSWORD: PW });
  const cookie = cookieFrom(await login(env, PW));
  env.ADMIN_PASSWORD = "a-new-password-2027";
  const r = await worker.fetch(new Request(base + "/api/admin/waitlist", { headers: { cookie } }), env);
  assert.equal(r.status, 401);
});

test("login from another site is refused", async () => {
  const env = makeEnv({ ADMIN_PASSWORD: PW });
  assert.equal((await login(env, PW, "9.9.9.9", "https://evil.example")).status, 403);
});

test("API answers carry security headers and no CORS permission", async () => {
  const env = makeEnv({ ADMIN_PASSWORD: PW });
  const r = await post(env, good);
  assert.equal(r.headers.get("access-control-allow-origin"), null);
  assert.match(r.headers.get("strict-transport-security"), /max-age=31536000/);
  assert.match(r.headers.get("content-security-policy"), /frame-ancestors 'none'/);
  const pre = await worker.fetch(new Request(base + "/api/waitlist", { method: "OPTIONS", headers: { origin: "https://evil.example" } }), env);
  assert.equal(pre.status, 405);
  assert.equal(pre.headers.get("access-control-allow-origin"), null);
});

test("signup answers never echo phone numbers or emails", async () => {
  const env = makeEnv({ ADMIN_PASSWORD: PW });
  for (const r of [await post(env, good), await post(env, good, { ip: "7.7.7.7" })]) {
    const t = await r.text();
    assert.ok(!t.includes("050") && !t.includes("dana@"), t);
  }
  const cfg = await (await worker.fetch(new Request(base + "/api/config"), env)).text();
  assert.ok(!cfg.includes("050"));
});

test("names with HTML are stored as plain text", async () => {
  const env = makeEnv({ ADMIN_PASSWORD: PW });
  await post(env, { ...good, name: "<img src=x onerror=alert(1)>" });
  const row = (await (await adminGet(env, PW)).json()).rows[0];
  assert.equal(row.name, "<img src=x onerror=alert(1)>"); // נשמר כטקסט; אפליקציית הניהול מציגה אותו עם escape
});

test("with Turnstile keys set, a signup needs a token that Cloudflare accepts", async () => {
  const env = makeEnv({ ADMIN_PASSWORD: PW, TURNSTILE_SECRET_KEY: "secret-x", TURNSTILE_SITE_KEY: "site-x" });
  const real = globalThis.fetch;
  const seen = [];
  globalThis.fetch = async (url, init) => {
    seen.push(String(url));
    const token = init.body.get("response");
    assert.equal(init.body.get("secret"), "secret-x");
    return new Response(JSON.stringify({ success: token === "good-token" }));
  };
  try {
    assert.equal((await post(env, good)).status, 403);
    assert.equal((await post(env, { ...good, turnstile: "bad-token" }, { ip: "8.8.8.8" })).status, 403);
    assert.equal((await post(env, { ...good, turnstile: "good-token" }, { ip: "8.8.4.4" })).status, 201);
    assert.ok(seen.every((u) => u === "https://challenges.cloudflare.com/turnstile/v0/siteverify"));
    const cfg = await (await worker.fetch(new Request(base + "/api/config"), env)).json();
    assert.equal(cfg.turnstileSiteKey, "site-x");
  } finally {
    globalThis.fetch = real;
  }
  assert.equal((await (await adminGet(env, PW)).json()).count, 1);
});

test("if Cloudflare's check cannot be reached, the signup is refused, not let through", async () => {
  const env = makeEnv({ ADMIN_PASSWORD: PW, TURNSTILE_SECRET_KEY: "secret-x" });
  const real = globalThis.fetch;
  globalThis.fetch = async () => { throw new Error("network down"); };
  try {
    assert.equal((await post(env, { ...good, turnstile: "any" })).status, 403);
  } finally {
    globalThis.fetch = real;
  }
});

test("all database queries use bound parameters", async () => {
  const { readFileSync } = await import("node:fs");
  const src = readFileSync(new URL("../src/index.js", import.meta.url), "utf8");
  const sqls = [...src.matchAll(/prepare\(\s*([`"])([\s\S]*?)\1/g)];
  assert.ok(sqls.length >= 8);
  for (const [, q, sql] of sqls) assert.ok(q === '"' && !sql.includes("${"), sql);
});
