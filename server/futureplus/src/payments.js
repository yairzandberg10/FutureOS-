// תשלומים: עוד אין ספק תשלומים מחובר. זה הממשק שספק עתידי ימלא, ובינתיים
// הדרך היחידה להפעיל מנוי היא קוד הפעלה (accounts.js: redeem) או מנהל (admin.js).
//
// ממשק ספק (PaymentProvider):
//   name                               מזהה קצר, למשל "tranzila" או "cardcom"
//   createCheckout(env, {account_id, plan, period})  -> {url}
//        דף תשלום אצל הספק. הטלפון לא מציג דפדפן, ולכן בפועל: SMS עם קישור לתשלום מטלפון אחר,
//        או תשלום בחנות/באתר שמנפיק קוד הפעלה. זו החלטה של יאיר (design.md, "החלטות").
//   parseWebhook(request, env)         -> {event_id, account_id, type: "paid"|"cancelled"|"refunded", plan, days}
//        חייב לאמת את החתימה של הספק לפני שמחזיר משהו. אירוע לא מאומת = זורק 401.
//
// השרת לא שומר אף פעם מספר כרטיס, שם או כתובת: רק account_id, סוג אירוע ותאריך.

import { HttpError, json, clock } from "./util.js";
import { policy, grant, cancel, revoke } from "./subscription.js";
import { loadAccountState, upsertSubStmt, eventStmt } from "./accounts.js";

/** ספקים רשומים לפי שם. ריק בכוונה. */
export const PROVIDERS = {};

export function getProvider(env) {
  const name = env.PAYMENT_PROVIDER || "none";
  if (name === "none") return null;
  const provider = PROVIDERS[name];
  if (!provider) throw new HttpError(503, "payments_misconfigured");
  return provider;
}

/** POST /v1/plus/checkout {plan, period} - בינתיים תמיד 501: "השתמש בקוד הפעלה". */
export async function checkout(request, env, device) {
  const provider = getProvider(env);
  if (!provider) throw new HttpError(501, "payments_not_configured");
  if (!device.account_id || device.role !== "owner") throw new HttpError(403, "not_owner");
  const body = await request.json().catch(() => ({}));
  return json(await provider.createCheckout(env, { account_id: device.account_id, plan: body.plan, period: body.period }));
}

/** POST /webhooks/payments - בלי ספק: 404, כאילו הנתיב לא קיים. */
export async function webhook(request, env) {
  const provider = getProvider(env);
  if (!provider) throw new HttpError(404, "not_found");
  const event = await provider.parseWebhook(request, env);
  return json(await applyPaymentEvent(env, provider.name, event));
}

/** מחיל אירוע תשלום מאומת על המנוי. אותו event_id פעמיים = לא עושה כלום. */
export async function applyPaymentEvent(env, providerName, ev) {
  if (!ev || typeof ev.event_id !== "string" || typeof ev.account_id !== "string") throw new HttpError(400, "bad_event");
  const t = clock(env);
  const first = await env.DB.prepare(
    "INSERT OR IGNORE INTO payment_events (provider, event_id, account_id, type, at) VALUES (?1, ?2, ?3, ?4, ?5)",
  )
    .bind(providerName, ev.event_id, ev.account_id, ev.type, t)
    .run();
  if (!first.meta.changes) return { ok: true, duplicate: true };

  const { account, sub } = await loadAccountState(env, ev.account_id);
  if (!account) throw new HttpError(404, "no_account");
  const pol = policy(env);
  let next;
  if (ev.type === "paid") next = grant(sub, t, pol, { days: ev.days, plan: ev.plan });
  else if (ev.type === "cancelled") next = cancel(sub, t, pol);
  else if (ev.type === "refunded") next = revoke(sub, t);
  else throw new HttpError(400, "bad_event");
  await env.DB.batch([
    upsertSubStmt(env, ev.account_id, next, `payment:${providerName}`, t),
    eventStmt(env, ev.account_id, "payment", ev.type, t),
  ]);
  return { ok: true };
}
