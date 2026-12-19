// סביבה מקומית בלי Cloudflare ובלי npm install: D1 מעל node:sqlite, וקבצים סטטיים מתיקיית public.
import { DatabaseSync } from "node:sqlite";
import { readFileSync, existsSync, statSync } from "node:fs";
import { dirname, join, normalize, extname } from "node:path";
import { fileURLToPath } from "node:url";

export const ROOT = join(dirname(fileURLToPath(import.meta.url)), "..");
const clean = (a) => a.map((v) => (v === undefined ? null : typeof v === "boolean" ? Number(v) : v));
class Stmt {
  constructor(db, sql, args = []) { this.db = db; this.sql = sql; this.args = args; }
  bind(...a) { return new Stmt(this.db, this.sql, clean(a)); }
  async first(col) { const r = this.db.prepare(this.sql).get(...this.args); if (!r) return null; const o = { ...r }; return col ? o[col] : o; }
  async all() { return { success: true, results: this.db.prepare(this.sql).all(...this.args).map((r) => ({ ...r })) }; }
  async run() { const i = this.db.prepare(this.sql).run(...this.args); return { success: true, meta: { changes: Number(i.changes) } }; }
}
export class LocalD1 {
  constructor(path = ":memory:") { this.db = new DatabaseSync(path); this.db.exec(readFileSync(join(ROOT, "schema.sql"), "utf8")); }
  prepare(sql) { return new Stmt(this.db, sql); }
}
const TYPES = { ".html": "text/html; charset=utf-8", ".js": "text/javascript", ".png": "image/png", ".webmanifest": "application/manifest+json", ".txt": "text/plain" };
export class LocalAssets {
  async fetch(request) {
    let p = decodeURIComponent(new URL(request.url).pathname);
    if (p.endsWith("/")) p += "index.html";
    const f = normalize(join(ROOT, "public", p));
    if (!f.startsWith(join(ROOT, "public")) || !existsSync(f) || statSync(f).isDirectory()) return new Response("Not found", { status: 404 });
    return new Response(readFileSync(f), { headers: { "content-type": TYPES[extname(f)] || "application/octet-stream" } });
  }
}
export function makeEnv(vars = {}, dbPath = ":memory:") {
  return { DB: new LocalD1(dbPath), ASSETS: new LocalAssets(), ...vars };
}
