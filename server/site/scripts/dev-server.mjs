// שרת פיתוח מקומי: node scripts/dev-server.mjs [port]. סיסמת ניהול מקומית מ-ADMIN_PASSWORD בסביבה.
import { createServer } from "node:http";
import { mkdirSync } from "node:fs";
import { join } from "node:path";
import worker from "../src/index.js";
import { makeEnv, ROOT } from "./local-env.mjs";

const port = Number(process.argv[2] || 8788);
mkdirSync(join(ROOT, ".local"), { recursive: true });
const env = makeEnv({ ADMIN_PASSWORD: process.env.ADMIN_PASSWORD || "" }, join(ROOT, ".local", "dev.sqlite"));
createServer(async (req, res) => {
  const chunks = [];
  for await (const c of req) chunks.push(c);
  const request = new Request(`http://${req.headers.host}${req.url}`, {
    method: req.method,
    headers: { ...req.headers, "cf-connecting-ip": req.headers["x-test-ip"] || req.socket.remoteAddress },
    body: ["GET", "HEAD"].includes(req.method) ? undefined : Buffer.concat(chunks),
  });
  const r = await worker.fetch(request, env);
  res.writeHead(r.status, Object.fromEntries(r.headers));
  res.end(Buffer.from(await r.arrayBuffer()));
}).listen(port, "127.0.0.1", () => console.log(`Future site dev server: http://127.0.0.1:${port}/`));
