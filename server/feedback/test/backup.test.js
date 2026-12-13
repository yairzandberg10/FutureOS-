// בדיקות לגיבוי המוצפן. הרצה: node --test

import { test, beforeEach } from "node:test";
import assert from "node:assert/strict";
import { createHash } from "node:crypto";
import worker from "../src/index.js";
import { KEEP_VERSIONS, MAX_BACKUP_BYTES } from "../src/backup.js";
import { makeEnv } from "../scripts/local-env.mjs";

const BASE = "http://test.local";
const ID = "0123456789abcdef0123456789abcdef";
const AUTH = "A".repeat(43);
let env;

beforeEach(() => {
  env = makeEnv({ ENVIRONMENT: "local" });
});

const call = (path, { method = "GET", body, headers = {} } = {}) =>
  worker.fetch(new Request(BASE + path, { method, headers, body }), env);

async function device() {
  const res = await call("/v1/register", { method: "POST", headers: { "content-type": "application/json" }, body: "{}" });
  const { device_id, token } = await res.json();
  return { authorization: `Bearer ${token}`, "x-device-id": device_id };
}

const blob = (n, seed = 1) => {
  const b = new Uint8Array(n);
  b.set([0x46, 0x42, 0x4b, 0x31]);
  for (let i = 4; i < n; i++) b[i] = (i * 31 + seed) % 256;
  return b;
};
const sha = (b) => createHash("sha256").update(b).digest("hex");

const put = (dev, bytes, { auth = AUTH, id = ID, shaHex = sha(bytes) } = {}) =>
  call(`/v1/backup/${id}`, { method: "PUT", body: bytes, headers: { ...dev, "x-backup-auth": auth, "x-backup-sha256": shaHex } });

test("upload, list and download round-trip, across more than one chunk", async () => {
  const dev = await device();
  const bytes = blob(1_300_000);
  const up = await put(dev, bytes);
  assert.equal(up.status, 201);
  assert.equal((await up.json()).version, 1);

  const listed = await call(`/v1/backup/${ID}`, { headers: { ...dev, "x-backup-auth": AUTH } });
  const { backups } = await listed.json();
  assert.equal(backups.length, 1);
  assert.equal(backups[0].size, bytes.byteLength);

  const got = await call(`/v1/backup/${ID}/1`, { headers: { ...dev, "x-backup-auth": AUTH } });
  assert.equal(got.status, 200);
  assert.deepEqual(new Uint8Array(await got.arrayBuffer()), bytes);
});

test("a new phone with the same code can read the backup", async () => {
  await put(await device(), blob(500));
  const other = await device();
  const listed = await call(`/v1/backup/${ID}`, { headers: { ...other, "x-backup-auth": AUTH } });
  assert.equal(listed.status, 200);
  assert.equal((await listed.json()).backups.length, 1);
});

test("a wrong secret can't read, write or delete", async () => {
  const dev = await device();
  await put(dev, blob(500));
  const wrong = "B".repeat(43);
  assert.equal((await call(`/v1/backup/${ID}`, { headers: { ...dev, "x-backup-auth": wrong } })).status, 401);
  assert.equal((await call(`/v1/backup/${ID}/1`, { headers: { ...dev, "x-backup-auth": wrong } })).status, 401);
  assert.equal((await put(dev, blob(500), { auth: wrong })).status, 401);
  assert.equal((await call(`/v1/backup/${ID}`, { method: "DELETE", headers: { ...dev, "x-backup-auth": wrong } })).status, 401);
});

test("needs a registered device", async () => {
  const res = await call(`/v1/backup/${ID}`, { headers: { "x-backup-auth": AUTH } });
  assert.equal(res.status, 401);
});

test("keeps only the last versions", async () => {
  const dev = await device();
  for (let i = 0; i < KEEP_VERSIONS + 2; i++) assert.equal((await put(dev, blob(600, i))).status, 201);
  const { backups } = await (await call(`/v1/backup/${ID}`, { headers: { ...dev, "x-backup-auth": AUTH } })).json();
  assert.deepEqual(backups.map((b) => b.version), [5, 4, 3]);
  assert.equal((await call(`/v1/backup/${ID}/1`, { headers: { ...dev, "x-backup-auth": AUTH } })).status, 404);
});

test("refuses a wrong hash, a file that isn't a backup, and one that is too big", async () => {
  const dev = await device();
  assert.equal((await put(dev, blob(500), { shaHex: "0".repeat(64) })).status, 400);
  const plain = new Uint8Array(500);
  assert.equal((await put(dev, plain)).status, 400);
  const big = blob(MAX_BACKUP_BYTES + 1);
  assert.equal((await put(dev, big)).status, 413);
});

test("delete removes everything", async () => {
  const dev = await device();
  await put(dev, blob(500));
  const del = await call(`/v1/backup/${ID}`, { method: "DELETE", headers: { ...dev, "x-backup-auth": AUTH } });
  assert.equal(del.status, 204);
  assert.equal((await call(`/v1/backup/${ID}`, { headers: { ...dev, "x-backup-auth": AUTH } })).status, 404);
});
