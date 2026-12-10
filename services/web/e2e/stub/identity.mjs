// identity-svc stub: guests, password accounts, /me, entitlements, the chart profile and its public share link, in memory.
// When STUB_INTERNAL_TOKEN is set, every service call must carry it in X-Internal-Token (else 401).
// Test control: GET /__last-reset-token → {token} (the link a real reset mail would carry).
import { randomBytes, randomUUID } from "node:crypto";

export const NAME = "identity-svc";
const GUEST_TTL_MS = 180 * 24 * 3600 * 1000;
const ACCOUNT_TTL_MS = 30 * 24 * 3600 * 1000;

/** token -> { kind: "guest", guest_id } | { kind: "account", account_id, username } */
const sessions = new Map();
/** subject id (guest_id or account_id) -> profile */
const profiles = new Map();
/** subject id -> { share_id, created_at } (the active public link) */
const shares = new Map();
/** "user:<username>" -> { account_id, credits, pass, ledger } */
const accounts = new Map();

export function reset() {
  sessions.clear();
  profiles.clear();
  shares.clear();
  accounts.clear();
  credentials.clear();
  displayNames.clear();
  resets.clear();
  lastResetToken = null;
}

const findAccount = (accountId) => [...accounts.values()].find((a) => a.account_id === accountId);

const PASS_DAYS = { PASS_MONTH: ["MONTH", 30, 2], PASS_YEAR: ["YEAR", 365, null] };

/** payment-svc's PaymentSucceeded, applied in process (the payment stub calls it): credits or a pass. */
export function grant(accountId, productCode) {
  const acc = findAccount(accountId);
  if (!acc) return;
  const now = new Date();
  const credits = /^CREDIT_(\d+)$/.exec(productCode);
  if (credits) {
    const n = Number(credits[1]);
    acc.credits += n;
    acc.ledger.push({ delta: n, source: "CREDIT", reason: "purchase", topic: null, created_at: now.toISOString() });
    return;
  }
  const [kind, days, questions] = PASS_DAYS[productCode] ?? [];
  if (kind) acc.pass = { kind, ends_at: new Date(now.getTime() + days * 86400_000).toISOString(), questions_left: questions };
}

/** A refunded credit pack takes its credits back; false when some were already used. */
export function reverse(accountId, productCode) {
  const acc = findAccount(accountId);
  const n = Number(/^CREDIT_(\d+)$/.exec(productCode)?.[1] ?? 0);
  if (!acc || acc.credits < n) return false;
  acc.credits -= n;
  acc.ledger.push({ delta: -n, source: "CREDIT", reason: "reversal", topic: null, created_at: new Date().toISOString() });
  return true;
}

const problem = (status, extra = {}) => ({ type: "urn:problem:stub", title: "stub", status, trace_id: "", ...extra });
const newToken = () => randomBytes(32).toString("base64url");
const subjectId = (who) => (who.kind === "guest" ? who.guest_id : who.account_id);
function bearer(req) {
  const h = req.headers.authorization ?? "";
  return h.startsWith("Bearer ") ? h.slice(7) : undefined;
}

function validProfile(b) {
  return (
    b &&
    typeof b.label === "string" &&
    b.label.length >= 1 &&
    b.label.length <= 40 &&
    (b.calendar === "VN" || b.calendar === "CN") &&
    b.birth &&
    /^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}(:\d{2})?$/.test(b.birth.birth ?? "") &&
    (b.birth.gender === "male" || b.birth.gender === "female")
  );
}

/** The guest's profile and share link follow the user into the account (when it has none), as identity-svc does at login. */
function moveGuest(guestId, accountId) {
  const p = profiles.get(guestId);
  if (p && !profiles.has(accountId)) profiles.set(accountId, p);
  profiles.delete(guestId);
  const s = shares.get(guestId);
  if (s && !shares.has(accountId)) shares.set(accountId, s);
  shares.delete(guestId);
}

/** username -> { password, account_id } (same signup bonus as identity-svc). */
const credentials = new Map();
const RECOVERY = "ABCDE-FGHJK-MNPQR-STVWX";
/** The code issued after a recovery (identity-svc rotates the code on every use). */
const RECOVERY_NEXT = "ZYXWV-TSRQP-NMKJH-GFEDC";
/** account_id -> Họ tên (PUT /me/display-name; GET /me returns it as display_name). */
const displayNames = new Map();
/** reset-link token -> username (POST /auth/password/reset-requests; test control GET /__last-reset-token). */
const resets = new Map();
let lastResetToken = null;
const codeKey = (c) => String(c ?? "").toUpperCase().replace(/[^0-9A-Z]/g, "");

function newAccount(key) {
  const account = {
    account_id: randomUUID(),
    credits: 1,
    pass: null,
    ledger: [{ delta: 1, source: "CREDIT", reason: "signup_bonus", topic: null, created_at: new Date().toISOString() }],
  };
  accounts.set(key, account);
  return account;
}

/** Sign-up (409 username_taken, 400 on rule breaks) or login (401 for any mismatch), like identity-svc. */
function passwordAuth(signup, req, res, body, send) {
  const username = typeof body?.username === "string" ? body.username.trim().toLowerCase() : "";
  const password = typeof body?.password === "string" ? body.password : "";
  let cred = credentials.get(username);
  if (signup) {
    if (!/^[a-z0-9](?:[a-z0-9._-]{1,28})[a-z0-9]$/.test(username)) {
      send(res, 400, problem(400, { errors: [{ field: "username", message: "invalid" }] }), "application/problem+json");
      return;
    }
    if (password.length < 10) {
      send(res, 400, problem(400, { errors: [{ field: "password", message: "invalid" }] }), "application/problem+json");
      return;
    }
    if (cred) {
      send(res, 409, problem(409, { reason: "username_taken" }), "application/problem+json");
      return;
    }
    const email = typeof body?.email === "string" && body.email.includes("@") ? body.email.trim().toLowerCase() : null;
    cred = { password, code: RECOVERY, email, account_id: newAccount(`user:${username}`).account_id };
    credentials.set(username, cred);
  } else if (!cred || cred.password !== password) {
    send(res, 401, problem(401), "application/problem+json");
    return;
  }
  const guestToken = bearer(req);
  const guest = sessions.get(guestToken ?? "");
  if (guest?.kind === "guest") {
    moveGuest(guest.guest_id, cred.account_id);
    sessions.delete(guestToken);
  }
  const token = newToken();
  sessions.set(token, { kind: "account", account_id: cred.account_id, username });
  send(res, signup ? 201 : 200, {
    session_token: token,
    account_id: cred.account_id,
    expires_at: new Date(Date.now() + ACCOUNT_TTL_MS).toISOString(),
    created: signup,
    ...(signup ? { recovery_code: RECOVERY, email_verification: "none" } : {}),
  });
}

/** "Quên mật khẩu" with the recovery code: a new password, a new session and a rotated code (401 for any mismatch). */
function passwordRecover(req, res, body, send) {
  const username = typeof body?.username === "string" ? body.username.trim().toLowerCase() : "";
  const cred = credentials.get(username);
  const password = typeof body?.new_password === "string" ? body.new_password : "";
  if (!cred || codeKey(cred.code) !== codeKey(body?.recovery_code)) {
    send(res, 401, problem(401), "application/problem+json");
    return;
  }
  if (password.length < 10) {
    send(res, 400, problem(400, { errors: [{ field: "new_password", message: "invalid" }] }), "application/problem+json");
    return;
  }
  cred.password = password;
  cred.code = RECOVERY_NEXT;
  const token = newToken();
  sessions.set(token, { kind: "account", account_id: cred.account_id, username });
  send(res, 200, {
    session_token: token,
    account_id: cred.account_id,
    expires_at: new Date(Date.now() + ACCOUNT_TTL_MS).toISOString(),
    created: false,
    recovery_code: cred.code,
  });
}

export function handle(req, res, body, send) {
  const route = `${req.method} ${(req.url ?? "").split("?")[0]}`;
  if (route === "GET /__last-reset-token") {
    send(res, 200, { token: lastResetToken });
    return true;
  }
  const want = process.env.STUB_INTERNAL_TOKEN;
  if (want && req.headers["x-internal-token"] !== want) {
    send(res, 401, problem(401), "application/problem+json");
    return true;
  }
  if (req.method === "GET" && route.startsWith("GET /shares/")) {
    // Service-to-service: the FULL birth, like identity-svc (the web must reduce it).
    const id = route.slice("GET /shares/".length);
    const owner = [...shares.entries()].find(([, s]) => s.share_id === id)?.[0];
    const p = owner ? profiles.get(owner) : undefined;
    if (p) send(res, 200, { birth: p.birth, calendar: p.calendar });
    else send(res, 404, problem(404), "application/problem+json");
    return true;
  }
  if (route === "POST /guests") {
    const token = newToken();
    const guest_id = randomUUID();
    sessions.set(token, { kind: "guest", guest_id });
    send(res, 201, { session_token: token, guest_id, expires_at: new Date(Date.now() + GUEST_TTL_MS).toISOString() });
    return true;
  }
  if (route === "POST /auth/password/signup" || route === "POST /auth/password/login") {
    passwordAuth(route.endsWith("signup"), req, res, body, send);
    return true;
  }
  if (route === "POST /auth/password/reset-requests") {
    // 202 whatever the login; a link only for an account with an email (identity-svc also wants it verified).
    const login = typeof body?.login === "string" ? body.login.trim().toLowerCase() : "";
    const found = [...credentials.entries()].find(([u, c]) => u === login || (c.email && c.email === login));
    if (found?.[1].email) {
      lastResetToken = newToken();
      resets.set(lastResetToken, found[0]);
    }
    send(res, 202, { status: "sent_if_allowed" });
    return true;
  }
  if (route === "POST /auth/password/resets") {
    const username = typeof body?.token === "string" ? resets.get(body.token) : undefined;
    const cred = username ? credentials.get(username) : undefined;
    if (!cred) {
      send(res, 401, problem(401), "application/problem+json");
      return true;
    }
    resets.delete(body.token);
    cred.password = String(body?.new_password ?? "");
    const token = newToken();
    sessions.set(token, { kind: "account", account_id: cred.account_id, username });
    send(res, 200, { session_token: token, account_id: cred.account_id, expires_at: new Date(Date.now() + ACCOUNT_TTL_MS).toISOString(), created: false });
    return true;
  }
  if (route === "POST /auth/password/recover") {
    passwordRecover(req, res, body, send);
    return true;
  }
  if (route.startsWith("GET /auth/google/") || route === "POST /auth/google/callback") {
    send(res, 503, problem(503), "application/problem+json"); // Google login not configured
    return true;
  }
  if (!route.includes(" /me") && route !== "DELETE /sessions/current") return false;

  const token = bearer(req);
  const who = token ? sessions.get(token) : undefined;
  if (!who) {
    send(res, 401, problem(401), "application/problem+json");
    return true;
  }
  const sid = subjectId(who);
  switch (route) {
    case "DELETE /sessions/current":
      sessions.delete(token);
      send(res, 204);
      return true;
    case "GET /me":
      send(res, 200, { ...who, display_name: who.kind === "account" ? displayNames.get(who.account_id) : undefined });
      return true;
    case "PUT /me/display-name": {
      if (who.kind !== "account") {
        send(res, 403, problem(403), "application/problem+json");
        return true;
      }
      const name = typeof body?.display_name === "string" ? body.display_name.trim() : "";
      if (name) displayNames.set(who.account_id, name);
      else displayNames.delete(who.account_id);
      send(res, 204);
      return true;
    }
    case "POST /me/password": {
      const cred = who.kind === "account" && who.username ? credentials.get(who.username) : undefined;
      if (!cred) {
        send(res, 409, problem(409, { reason: "no_credential" }), "application/problem+json");
        return true;
      }
      if (body?.current_password !== cred.password) {
        send(res, 400, problem(400, { errors: [{ field: "current_password", message: "incorrect" }] }), "application/problem+json");
        return true;
      }
      cred.password = String(body?.new_password ?? "");
      send(res, 204);
      return true;
    }
    case "GET /me/profile": {
      const p = profiles.get(sid);
      if (p) send(res, 200, p);
      else send(res, 404, problem(404), "application/problem+json");
      return true;
    }
    case "PUT /me/profile": {
      if (!validProfile(body)) {
        send(res, 400, problem(400, { errors: [{ field: "birth", message: "invalid" }] }), "application/problem+json");
        return true;
      }
      const old = profiles.get(sid);
      const birth = { zone: "Asia/Ho_Chi_Minh", ...body.birth };
      if (old?.locked && JSON.stringify(old.birth) !== JSON.stringify(birth)) {
        send(res, 409, problem(409, { reason: "profile_locked" }), "application/problem+json");
        return true;
      }
      const p = { id: old?.id ?? randomUUID(), label: body.label, birth, calendar: body.calendar, locked: old?.locked ?? false };
      profiles.set(sid, p);
      send(res, 200, p);
      return true;
    }
    case "DELETE /me/profile":
      profiles.delete(sid);
      shares.delete(sid);
      send(res, 204);
      return true;
    case "PUT /me/profile/share": {
      if (!profiles.has(sid)) {
        send(res, 409, problem(409, { reason: "no_profile" }), "application/problem+json");
        return true;
      }
      if (!shares.has(sid)) shares.set(sid, { share_id: randomBytes(16).toString("base64url"), created_at: new Date().toISOString() });
      send(res, 200, shares.get(sid));
      return true;
    }
    case "GET /me/profile/share":
      if (shares.has(sid)) send(res, 200, shares.get(sid));
      else send(res, 404, problem(404), "application/problem+json");
      return true;
    case "DELETE /me/profile/share":
      shares.delete(sid);
      send(res, 204);
      return true;
    case "GET /me/entitlements": {
      if (who.kind !== "account") {
        send(res, 403, problem(403), "application/problem+json");
        return true;
      }
      const acc = [...accounts.values()].find((a) => a.account_id === who.account_id);
      // like ADMIN_USERNAMES of identity-svc: a login name starting "admin." is an admin account
      const admin = typeof who.username === "string" && who.username.startsWith("admin.");
      send(res, 200, { credits: acc?.credits ?? 0, pass: acc?.pass ?? null, features: [], ...(admin ? { admin: true } : {}) });
      return true;
    }
    case "GET /me/login-methods": {
      if (who.kind !== "account") {
        send(res, 403, problem(403), "application/problem+json");
        return true;
      }
      const username = who.username;
      send(res, 200, {
        ...(username ? { username } : {}),
        has_password: Boolean(username),
        ...(who.email_masked ? { email_masked: who.email_masked } : {}),
        identities: [],
        has_recovery_code: Boolean(username),
      });
      return true;
    }
    case "GET /me/ledger": {
      const acc = who.kind === "account" ? findAccount(who.account_id) : undefined;
      if (!acc) send(res, 403, problem(403), "application/problem+json");
      else send(res, 200, [...acc.ledger].reverse()); // newest first
      return true;
    }
    default:
      return false;
  }
}

// --- Helpers for the reading-tuvi stub (in-process stand-ins for its identity-svc calls). ---

/** The subject behind a session token: { id, kind: "guest" | "account" }, or null. */
export function subjectOf(token) {
  const who = token ? sessions.get(token) : undefined;
  return who ? { id: subjectId(who), kind: who.kind } : null;
}

/** Whether the subject (guest or account id) has saved a chart. */
export function hasProfile(id) {
  return profiles.has(id);
}

/** reading-tuvi consuming one credit of the account behind `token`; false when it has none. */
export function consume(token) {
  const who = token ? sessions.get(token) : undefined;
  const acc = who?.kind === "account" ? findAccount(who.account_id) : undefined;
  if (!acc || acc.credits < 1) return false;
  acc.credits -= 1;
  acc.ledger.push({ delta: -1, source: "CREDIT", reason: "consume", topic: null, created_at: new Date().toISOString() });
  return true;
}
