// גיבוי מוצפן של Future+. הטלפון מצפין (AES-256-GCM) לפני השליחה, והשרת שומר רק בייטים.
//
// הכתובת: /v1/backup/<id>, כש-<id> הוא 32 תווי hex שנגזרים בטלפון מקוד השחזור.
// כל בקשה צריכה טוקן מכשיר רגיל (מגבלות קצב) וגם X-Backup-Auth: סוד שנגזר מאותו קוד.
// השרת שומר רק SHA-256 של הסוד. ההעלאה הראשונה קובעת אותו, וכל השאר חייבות להתאים.
//
// PUT    /v1/backup/<id>            גוף = הקובץ המוצפן, X-Backup-Sha256 = hash שלו
// GET    /v1/backup/<id>            רשימת הגרסאות
// GET    /v1/backup/<id>/<version>  הקובץ המוצפן
// DELETE /v1/backup/<id>            מחיקת כל הגיבויים של הקוד

import { HttpError, json, now, sha256Hex, timingSafeEqual, takeQuota, DAY } from "./util.js";

export const MAX_BACKUP_BYTES = 8 * 1024 * 1024;
export const KEEP_VERSIONS = 3;
const CHUNK = 512 * 1024;
const ID_RE = /^[0-9a-f]{32}$/;
const AUTH_RE = /^[A-Za-z0-9_-]{43}$/;
const MAGIC = [0x46, 0x42, 0x4b, 0x31]; // "FBK1"

export function backupRoute(path) {
  const m = /^\/v1\/backup\/([0-9a-f]{32})(?:\/(\d{1,12}))?$/.exec(path);
  return m ? { id: m[1], version: m[2] == null ? null : Number(m[2]) } : null;
}

async function authorize(request, env, id, { create = false } = {}) {
  if (!ID_RE.test(id)) throw new HttpError(404, "not_found");
  const auth = request.headers.get("x-backup-auth") || "";
  if (!AUTH_RE.test(auth)) throw new HttpError(401, "unauthorized");
  const hash = await sha256Hex(auth);
  const account = await env.DB.prepare("SELECT id, auth_hash FROM backup_accounts WHERE id = ?1").bind(id).first();
  if (!account) {
    if (!create) throw new HttpError(404, "not_found");
    const t = now();
    await env.DB.prepare("INSERT INTO backup_accounts (id, auth_hash, created_at, updated_at) VALUES (?1, ?2, ?3, ?3)")
      .bind(id, hash, t)
      .run();
    return;
  }
  if (!timingSafeEqual(account.auth_hash, hash)) throw new HttpError(401, "unauthorized");
}

export async function handleBackup(request, env, device, { id, version }) {
  const method = request.method;
  if (method === "PUT" && version == null) return upload(request, env, device, id);
  if (method === "GET" && version == null) return list(request, env, id);
  if (method === "GET") return fetchVersion(request, env, id, version);
  if (method === "DELETE" && version == null) return remove(request, env, id);
  throw new HttpError(404, "not_found");
}

async function upload(request, env, device, id) {
  // שלוש העלאות ביום למכשיר ושש ביום לחשבון: גיבוי לילי ועוד כמה ידניים
  if (!(await takeQuota(env.DB, "backup_dev", device.id, Number(env.BACKUP_PER_DEVICE_DAY || 6), DAY))) {
    throw new HttpError(429, "rate_limited");
  }
  const declared = Number(request.headers.get("content-length") || 0);
  if (declared > MAX_BACKUP_BYTES) throw new HttpError(413, "too_large");
  const wantSha = (request.headers.get("x-backup-sha256") || "").toLowerCase();
  if (!/^[0-9a-f]{64}$/.test(wantSha)) throw new HttpError(400, "bad_sha256");

  await authorize(request, env, id, { create: true });
  if (!(await takeQuota(env.DB, "backup_acct", id, Number(env.BACKUP_PER_ACCOUNT_DAY || 6), DAY))) {
    throw new HttpError(429, "rate_limited");
  }

  const bytes = new Uint8Array(await request.arrayBuffer());
  if (bytes.byteLength > MAX_BACKUP_BYTES) throw new HttpError(413, "too_large");
  if (bytes.byteLength < 4 + 12 + 16 || MAGIC.some((b, i) => bytes[i] !== b)) throw new HttpError(400, "bad_format");
  const digest = new Uint8Array(await crypto.subtle.digest("SHA-256", bytes));
  const sha = [...digest].map((b) => b.toString(16).padStart(2, "0")).join("");
  if (sha !== wantSha) throw new HttpError(400, "sha256_mismatch");

  const last = await env.DB.prepare("SELECT MAX(version) AS v FROM backups WHERE account_id = ?1").bind(id).first();
  const nextVersion = (last && last.v ? last.v : 0) + 1;
  const t = now();
  const chunks = Math.ceil(bytes.byteLength / CHUNK);
  const stmts = [
    env.DB.prepare("INSERT INTO backups (account_id, version, size, sha256, chunks, created_at) VALUES (?1, ?2, ?3, ?4, ?5, ?6)")
      .bind(id, nextVersion, bytes.byteLength, sha, chunks, t),
  ];
  for (let i = 0; i < chunks; i++) {
    stmts.push(
      env.DB.prepare("INSERT INTO backup_chunks (account_id, version, idx, data) VALUES (?1, ?2, ?3, ?4)")
        .bind(id, nextVersion, i, bytes.slice(i * CHUNK, (i + 1) * CHUNK)),
    );
  }
  stmts.push(env.DB.prepare("UPDATE backup_accounts SET updated_at = ?1 WHERE id = ?2").bind(t, id));
  // משאירים רק את KEEP_VERSIONS האחרונות
  stmts.push(
    env.DB.prepare("DELETE FROM backup_chunks WHERE account_id = ?1 AND version <= ?2").bind(id, nextVersion - KEEP_VERSIONS),
    env.DB.prepare("DELETE FROM backups WHERE account_id = ?1 AND version <= ?2").bind(id, nextVersion - KEEP_VERSIONS),
  );
  await env.DB.batch(stmts);
  return json({ version: nextVersion, size: bytes.byteLength, sha256: sha, created_at: t }, 201);
}

async function list(request, env, id) {
  await authorize(request, env, id);
  const { results } = await env.DB.prepare(
    "SELECT version, size, sha256, created_at FROM backups WHERE account_id = ?1 ORDER BY version DESC",
  )
    .bind(id)
    .all();
  return json({ backups: results });
}

async function fetchVersion(request, env, id, version) {
  await authorize(request, env, id);
  const row = await env.DB.prepare("SELECT size, sha256, chunks FROM backups WHERE account_id = ?1 AND version = ?2")
    .bind(id, version)
    .first();
  if (!row) throw new HttpError(404, "not_found");
  const { results } = await env.DB.prepare(
    "SELECT data FROM backup_chunks WHERE account_id = ?1 AND version = ?2 ORDER BY idx",
  )
    .bind(id, version)
    .all();
  if (results.length !== row.chunks) throw new HttpError(500, "incomplete");
  const out = new Uint8Array(row.size);
  let off = 0;
  for (const r of results) {
    const part = r.data instanceof Uint8Array ? r.data : new Uint8Array(r.data);
    out.set(part, off);
    off += part.byteLength;
  }
  if (off !== row.size) throw new HttpError(500, "incomplete");
  return new Response(out, {
    status: 200,
    headers: { "content-type": "application/octet-stream", "cache-control": "no-store", "x-backup-sha256": row.sha256 },
  });
}

async function remove(request, env, id) {
  await authorize(request, env, id);
  await env.DB.batch([
    env.DB.prepare("DELETE FROM backup_chunks WHERE account_id = ?1").bind(id),
    env.DB.prepare("DELETE FROM backups WHERE account_id = ?1").bind(id),
    env.DB.prepare("DELETE FROM backup_accounts WHERE id = ?1").bind(id),
  ]);
  return new Response(null, { status: 204 });
}
