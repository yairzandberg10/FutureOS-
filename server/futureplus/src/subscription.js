// מכונת המצבים של המנוי. פונקציות טהורות בלי D1, כדי שאפשר לבדוק כל מעבר לבד.
//
// מה נשמר: status (active | cancelled | expired), kind (trial | paid), period_end, plan.
// מה מחושב בזמן קריאה (effectiveState):
//
//   none       אין מנוי בכלל
//   trial      status=active, kind=trial, לפני period_end
//   active     status=active, kind=paid,  לפני period_end
//   grace      status=active, kind=paid,  אחרי period_end ולפני period_end + grace
//   cancelled  status=cancelled, לפני period_end (המשתמש ביטל חידוש; הגישה נשארת עד סוף התקופה)
//   expired    כל השאר
//
// מעברים (events):
//   startTrial  none -> trial                         (פעם אחת למכשיר ולחשבון)
//   grant       none|trial|active|grace|cancelled|expired -> active   (קוד הפעלה או תשלום)
//   cancel      trial|active -> cancelled ; grace -> expired
//   resume      cancelled (לפני period_end) -> trial או active, לפי kind
//   revoke      כל מצב -> expired                     (מנהל: החזר כספי, הונאה)
//
// המעברים trial->expired, active->grace->expired ו-cancelled->expired קורים מעצמם עם הזמן,
// בלי Cron ובלי כתיבה ל-D1. כך אין עבודה ברקע שצורכת מכסה.

import { HttpError, DAY } from "./util.js";

export const PLANS = ["individual", "family"];
export const STATES = ["none", "trial", "active", "grace", "cancelled", "expired"];
/** מצבים שבהם יש גישה לתכונות Future+. */
export const ENTITLED = new Set(["trial", "active", "grace", "cancelled"]);

export function policy(env) {
  const n = (name, fallback) => {
    const v = Number(env[name]);
    return env[name] !== undefined && env[name] !== "" && Number.isFinite(v) ? v : fallback;
  };
  return {
    trialDays: n("TRIAL_DAYS", 30),
    graceDays: n("GRACE_DAYS", 7),
    maxDevices: { individual: 1, family: n("FAMILY_MAX_DEVICES", 4) },
  };
}

export function effectiveState(sub, now, pol) {
  if (!sub) return "none";
  if (sub.status === "expired") return "expired";
  if (sub.status === "cancelled") return now < sub.period_end ? "cancelled" : "expired";
  if (sub.kind === "trial") return now < sub.period_end ? "trial" : "expired";
  if (now < sub.period_end) return "active";
  if (now < sub.period_end + pol.graceDays * DAY) return "grace";
  return "expired";
}

/** עד מתי יש גישה (כולל grace), או 0 אם אין. */
export function accessUntil(sub, now, pol) {
  const state = effectiveState(sub, now, pol);
  if (!ENTITLED.has(state)) return 0;
  if (sub.kind === "paid" && sub.status === "active") return sub.period_end + pol.graceDays * DAY;
  return sub.period_end;
}

export function startTrial(sub, now, pol) {
  if (sub) throw new HttpError(409, "trial_not_available");
  if (pol.trialDays <= 0) throw new HttpError(409, "trial_not_available");
  return { plan: "individual", status: "active", kind: "trial", period_end: now + pol.trialDays * DAY, cancelled_at: null };
}

/**
 * מוסיף days ימים בתשלום (קוד הפעלה או ספק תשלומים).
 * הימים מתווספים לסוף התקופה הנוכחית, כדי שמי שמחדש מוקדם לא מפסיד ימים, ומי שמחדש
 * ב-grace לא מקבל את ימי ה-grace בחינם.
 */
export function grant(sub, now, pol, { days, plan }) {
  if (!Number.isInteger(days) || days <= 0 || days > 3660) throw new HttpError(400, "bad_days");
  if (!PLANS.includes(plan)) throw new HttpError(400, "bad_plan");
  const state = effectiveState(sub, now, pol);
  const base = ENTITLED.has(state) ? Math.max(sub.period_end, state === "grace" ? 0 : now) : now;
  return { plan, status: "active", kind: "paid", period_end: base + days * DAY, cancelled_at: null };
}

export function cancel(sub, now, pol) {
  const state = effectiveState(sub, now, pol);
  if (state === "trial" || state === "active") return { ...sub, status: "cancelled", cancelled_at: now };
  if (state === "grace") return { ...sub, status: "expired", cancelled_at: now };
  throw new HttpError(409, "not_cancellable");
}

export function resume(sub, now, pol) {
  if (effectiveState(sub, now, pol) !== "cancelled") throw new HttpError(409, "not_resumable");
  return { ...sub, status: "active", cancelled_at: null };
}

export function revoke(sub, now) {
  if (!sub) throw new HttpError(404, "no_subscription");
  return { ...sub, status: "expired", period_end: Math.min(sub.period_end, now) };
}
