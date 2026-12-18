// נקודת הכניסה של ה-Worker של Future+. לא נפרס (ר' README.md).
//
// /v1/plus/register, /v1/plus/token  בלי טוקן (רישום והנפקת טוקן בחתימת המכשיר)
// /v1/plus/*                          טוקן מכשיר (devices.js)
// /admin/*                            Cloudflare Access (admin.js)
// /webhooks/payments                  ספק תשלומים, כשיהיה (payments.js)
//
// אין Cron: מעברי המצב של המנוי מחושבים בזמן קריאה (subscription.js).

import { HttpError, json, errorResponse } from "./util.js";
import { register, issueToken, authenticate } from "./devices.js";
import { getEntitlement, trial, redeem, cancel, resume, recover, deleteMe } from "./accounts.js";
import { createInvite, joinFamily, listFamily, removeMember, leaveFamily } from "./family.js";
import { checkout, webhook } from "./payments.js";
import { handleAdmin } from "./admin.js";

export async function handle(request, env) {
  const url = new URL(request.url);
  const path = url.pathname.replace(/\/+$/, "") || "/";
  const method = request.method;

  if (path === "/v1/plus/health" && method === "GET") return json({ ok: true });
  if (path === "/v1/plus/register" && method === "POST") return register(request, env);
  if (path === "/v1/plus/token" && method === "POST") return issueToken(request, env);
  if (path === "/webhooks/payments" && method === "POST") return webhook(request, env);
  if (path.startsWith("/admin/")) return handleAdmin(request, env, path);

  if (path.startsWith("/v1/plus/")) {
    const device = await authenticate(request, env);
    switch (`${method} ${path}`) {
      case "GET /v1/plus/entitlement":
        return getEntitlement(env, device);
      case "POST /v1/plus/trial":
        return trial(env, device);
      case "POST /v1/plus/redeem":
        return redeem(request, env, device);
      case "POST /v1/plus/cancel":
        return cancel(env, device);
      case "POST /v1/plus/resume":
        return resume(env, device);
      case "POST /v1/plus/recover":
        return recover(request, env, device);
      case "POST /v1/plus/checkout":
        return checkout(request, env, device);
      case "DELETE /v1/plus/me":
        return deleteMe(env, device);
      case "POST /v1/plus/family/invite":
        return createInvite(env, device);
      case "POST /v1/plus/family/join":
        return joinFamily(request, env, device);
      case "GET /v1/plus/family":
        return listFamily(env, device);
      case "POST /v1/plus/family/leave":
        return leaveFamily(env, device);
    }
    const member = /^\/v1\/plus\/family\/members\/([0-9a-f-]{36})$/.exec(path);
    if (member && method === "DELETE") return removeMember(env, device, member[1]);
  }
  throw new HttpError(404, "not_found");
}

export default {
  async fetch(request, env) {
    try {
      return await handle(request, env);
    } catch (err) {
      return errorResponse(err);
    }
  },
};
