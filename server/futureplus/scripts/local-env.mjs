// סביבה מקומית בלי Cloudflare ובלי npm install: D1 מעל node:sqlite. משמש את הבדיקות (node --test).
// מריץ את כל קובצי migrations/*.sql לפי הסדר, כמו `wrangler d1 migrations apply`. דורש Node 22.5 ומעלה.

import { DatabaseSync } from "node:sqlite";
import { readFileSync, readdirSync } from "node:fs";
import { dirname, join } from "node:path";
import { fileURLToPath } from "node:url";

const ROOT = join(dirname(fileURLToPath(import.meta.url)), "..");
const MIGRATIONS = join(ROOT, "migrations");

const clean = (args) => args.map((a) => (a === undefined ? null : typeof a === "boolean" ? Number(a) : a));

class Stmt {
  constructor(db, sql, args = []) {
    this.db = db;
    this.sql = sql;
    this.args = args;
  }
  bind(...args) {
    return new Stmt(this.db, this.sql, clean(args));
  }
  async first(column) {
    const row = this.db.prepare(this.sql).get(...this.args);
    if (!row) return null;
    const plain = { ...row };
    return column ? plain[column] : plain;
  }
  async all() {
    return { success: true, results: this.db.prepare(this.sql).all(...this.args).map((r) => ({ ...r })) };
  }
  async run() {
    const info = this.db.prepare(this.sql).run(...this.args);
    return { success: true, meta: { changes: Number(info.changes) } };
  }
}

export class LocalD1 {
  constructor(path = ":memory:") {
    this.db = new DatabaseSync(path);
    this.db.exec("PRAGMA foreign_keys = ON");
    for (const f of readdirSync(MIGRATIONS).filter((n) => n.endsWith(".sql")).sort()) {
      this.db.exec(readFileSync(join(MIGRATIONS, f), "utf8"));
    }
  }
  prepare(sql) {
    return new Stmt(this.db, sql);
  }
  // D1 מריץ batch כטרנזקציה אחת: כשל באמצע מבטל הכול
  async batch(stmts) {
    this.db.exec("BEGIN");
    try {
      const out = [];
      for (const s of stmts) out.push(await s.run());
      this.db.exec("COMMIT");
      return out;
    } catch (e) {
      this.db.exec("ROLLBACK");
      throw e;
    }
  }
}

/** env מלא לבדיקות. overrides דורס משתני סביבה; CLOCK (פונקציה) מזיז את השעון. */
export function makeEnv(overrides = {}) {
  return {
    DB: new LocalD1(),
    ENVIRONMENT: "local",
    ...overrides,
  };
}

export { ROOT };
